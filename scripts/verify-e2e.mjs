#!/usr/bin/env node
/**
 * 翼递 WingGo · QA 独立端到端验收脚本（scripts/verify-e2e.mjs）
 * ---------------------------------------------------------------------------
 * 仅使用 docs/接口与数据契约.md 的公开 HTTP 契约 + MySQL 查询 + 独立 oracle（scripts/oracle_dispatch.py），
 * 不 import 后端源码。每条检查带 TC 编号，与 docs/05_测试大纲.md / docs/06_测试报告.md 对应。
 *
 * 用法（先确保后端 8081 运行；默认 API_BASE=http://127.0.0.1:8081/api/v1）：
 *   node scripts/verify-e2e.mjs --reset                 # 先重置 winggo 演示库（schema+seed）并清 Redis winggo:*
 *   node scripts/verify-e2e.mjs --reset --cleanup       # 结束后再重置演示库并清 Redis（恢复干净 seed）
 *   node scripts/verify-e2e.mjs --json scripts/logs/x.json
 * 环境变量：WINGGO_API_BASE / WINGGO_MYSQL / WINGGO_DB_HOST / WINGGO_DB_PORT / WINGGO_DB_USER /
 *           WINGGO_DB_PASSWORD / WINGGO_REDIS_HOST / WINGGO_REDIS_PORT / WINGGO_PYTHON
 *
 * 说明：本脚本会真实写演示库（新建/推进订单、审核、增删机队等），运行后请用 --cleanup 或重置脚本恢复 seed。
 * 输出真实执行的 PASS/FAIL、耗时、失败明细与 JSON 摘要；不伪造结果。
 */
import { execFileSync } from 'node:child_process';
import { existsSync, mkdirSync, writeFileSync } from 'node:fs';
import net from 'node:net';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = dirname(fileURLToPath(import.meta.url));
const ROOT = resolve(__dirname, '..');
const BASE = process.env.WINGGO_API_BASE || 'http://127.0.0.1:8081/api/v1';
const MYSQL = process.env.WINGGO_MYSQL || 'C:\\Program Files\\MySQL\\MySQL Server 8.0\\bin\\mysql.exe';
const DB_HOST = process.env.WINGGO_DB_HOST || '127.0.0.1';
const DB_PORT = process.env.WINGGO_DB_PORT || '3307';
const DB_USER = process.env.WINGGO_DB_USER || 'winggo';
const DB_PASSWORD = process.env.WINGGO_DB_PASSWORD || 'WingGoDb@2026';
const DB_NAME = process.env.WINGGO_DB_NAME || 'winggo';
const REDIS_HOST = process.env.WINGGO_REDIS_HOST || '127.0.0.1';
const REDIS_PORT = Number(process.env.WINGGO_REDIS_PORT || 6379);
const PYTHON = process.env.WINGGO_PYTHON || 'python';
const argv = process.argv.slice(2);
const args = new Set(argv);
const jsonArg = argv.find((a) => a.startsWith('--json='));
const JSON_OUT = jsonArg ? jsonArg.slice('--json='.length) : resolve(__dirname, 'logs', 'verify-e2e-result.json');

const startedAt = new Date();
const results = [];
let currentGroup = '';
let currentId = 0;

function group(name) {
  currentGroup = name;
  console.log(`\n── ${name} ─────────────────────────────────────────`);
}
function pass(tc, title, detail, ms) {
  results.push({ tc, group: currentGroup, title, pass: true, detail: detail || '', ms });
  console.log(`PASS [${tc}] ${title}${detail ? `  «${detail}»` : ''}  (${ms}ms)`);
}
function fail(tc, title, detail, ms) {
  results.push({ tc, group: currentGroup, title, pass: false, detail: detail || '', ms });
  console.log(`FAIL [${tc}] ${title}\n      ${detail}  (${ms}ms)`);
}
function assert(cond, msg) { if (!cond) throw new Error(msg); }
function eq(actual, expected, msg) {
  if (actual !== expected) throw new Error(`${msg || '值不相等'}：actual=${JSON.stringify(actual)} expected=${JSON.stringify(expected)}`);
}
function near(actual, expected, tol, msg) {
  if (typeof actual !== 'number' || Math.abs(actual - expected) > tol) throw new Error(`${msg || '数值超出容差'}：actual=${actual} expected=${expected}±${tol}`);
}
/** 运行一条带 TC 编号的检查；失败不中断后续检查。 */
async function check(tc, title, fn) {
  currentId += 1;
  const t0 = Date.now();
  try {
    const detail = await fn();
    pass(tc, title, typeof detail === 'string' ? detail : '', Date.now() - t0);
  } catch (e) {
    fail(tc, title, (e && e.message) || String(e), Date.now() - t0);
  }
}

// ── HTTP ──────────────────────────────────────────────────────────────────
async function request(method, path, { token, body, rawBody, headers = {}, timeout = 20000 } = {}) {
  const ctrl = new AbortController();
  const timer = setTimeout(() => ctrl.abort(), timeout);
  try {
    const res = await fetch(`${BASE}${path}`, {
      method,
      signal: ctrl.signal,
      headers: {
        ...(body !== undefined || rawBody !== undefined ? { 'Content-Type': 'application/json' } : {}),
        ...(token ? { Authorization: `Bearer ${token}` } : {}),
        ...headers,
      },
      body: rawBody !== undefined ? rawBody : body !== undefined ? JSON.stringify(body) : undefined,
    });
    const text = await res.text();
    let json = null;
    try { json = text ? JSON.parse(text) : null; } catch { /* 非 JSON 由调用方断言 */ }
    return { status: res.status, json, text };
  } finally {
    clearTimeout(timer);
  }
}
async function ok(method, path, opts = {}) {
  const { status, json, text } = await request(method, path, opts);
  assert(status >= 200 && status < 300, `${method} ${path} 预期 2xx，实际 HTTP ${status}：${(text || '').slice(0, 300)}`);
  assert(json && json.code === 0, `${method} ${path} 预期 code=0，实际 ${(text || '').slice(0, 300)}`);
  return json.data;
}
async function bad(method, path, expectedStatus, opts = {}) {
  const { status, json, text } = await request(method, path, opts);
  assert(status === expectedStatus, `${method} ${path} 预期 HTTP ${expectedStatus}，实际 HTTP ${status}：${(text || '').slice(0, 300)}`);
  assert(json && json.code !== 0 && typeof json.message === 'string' && json.message.length > 0, `失败响应缺少统一结构：${(text || '').slice(0, 240)}`);
  return json;
}
function expectCode(j, code, label) {
  eq(j.code, code, label || '业务错误码');
}

// ── MySQL ─────────────────────────────────────────────────────────────────
function mysqlArgs(extra) {
  return [`--host=${DB_HOST}`, `--port=${DB_PORT}`, `--user=${DB_USER}`, `--password=${DB_PASSWORD}`, '--default-character-set=utf8mb4', ...extra];
}
function resetDb() {
  if (!existsSync(MYSQL)) throw new Error(`未找到 mysql.exe：${MYSQL}（设置 WINGGO_MYSQL）`);
  for (const file of ['schema.sql', 'seed.sql']) {
    const sqlFile = resolve(ROOT, 'database', file).replaceAll('\\', '/');
    execFileSync(MYSQL, [...mysqlArgs(['-e', `source ${sqlFile}`])], { stdio: ['ignore', 'ignore', 'pipe'] });
  }
  console.log('[reset] winggo 演示库已由 database/schema.sql + database/seed.sql 重建');
}
function sql(query) {
  const out = execFileSync(MYSQL, [...mysqlArgs(['-N', '-B', '-D', DB_NAME, '-e', query])], { encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'] });
  return out.replace(/\r/g, '').trim().split('\n').filter((l) => l.length > 0).map((l) => l.split('\t'));
}

// ── Redis（TCP 直连 RESP2，避免 `wsl redis-cli` 影响 Windows→WSL 转发） ──────
class Incomplete extends Error {}
function parseResp(buf, pos = 0) {
  if (pos >= buf.length) throw new Incomplete();
  const type = String.fromCharCode(buf[pos]);
  const nl = buf.indexOf('\r\n', pos);
  if (nl < 0) throw new Incomplete();
  const line = buf.slice(pos + 1, nl).toString();
  if (type === '+') return { value: line, next: nl + 2 };
  if (type === '-') throw new Error(`Redis error: ${line}`);
  if (type === ':') return { value: Number(line), next: nl + 2 };
  if (type === '$') {
    const len = Number(line);
    if (len === -1) return { value: null, next: nl + 2 };
    if (buf.length < nl + 2 + len + 2) throw new Incomplete();
    return { value: buf.slice(nl + 2, nl + 2 + len).toString(), next: nl + 2 + len + 2 };
  }
  if (type === '*') {
    const n = Number(line);
    if (n === -1) return { value: null, next: nl + 2 };
    let p = nl + 2;
    const arr = [];
    for (let i = 0; i < n; i += 1) {
      const r = parseResp(buf, p);
      arr.push(r.value);
      p = r.next;
    }
    return { value: arr, next: p };
  }
  throw new Error(`未知 RESP 类型：${type}`);
}
function redisCmd(...cmdArgs) {
  return new Promise((resolvePromise, rejectPromise) => {
    const payload = `*${cmdArgs.length}\r\n${cmdArgs.map((a) => `$${Buffer.byteLength(String(a))}\r\n${a}\r\n`).join('')}`;
    const sock = net.createConnection({ host: REDIS_HOST, port: REDIS_PORT });
    let buf = Buffer.alloc(0);
    let settled = false;
    const finish = (err, val) => {
      if (settled) return;
      settled = true;
      sock.destroy();
      if (err) rejectPromise(err); else resolvePromise(val);
    };
    sock.setTimeout(3000, () => finish(new Error('Redis 连接超时')));
    sock.on('error', (e) => finish(e));
    sock.on('connect', () => sock.write(payload));
    sock.on('data', (chunk) => {
      buf = Buffer.concat([buf, chunk]);
      try {
        const r = parseResp(buf, 0);
        finish(null, r.value);
      } catch (e) {
        if (!(e instanceof Incomplete)) finish(e);
      }
    });
  });
}
async function clearRedis() {
  let cursor = '0';
  let deleted = 0;
  for (let guard = 0; guard < 1000; guard += 1) {
    const r = await redisCmd('SCAN', cursor, 'MATCH', 'winggo:*', 'COUNT', 500);
    cursor = String(r[0]);
    const keys = r[1] || [];
    if (keys.length) deleted += Number(await redisCmd('DEL', ...keys));
    if (cursor === '0') break;
  }
  const remain = Number(await redisCmd('SCAN', '0', 'MATCH', 'winggo:*', 'COUNT', 500).then((r) => (r[1] || []).length));
  return { deleted, remain };
}

// ── 独立 oracle：解析 scripts/oracle_dispatch.py 输出 ──────────────────────
function runOracle() {
  const out = execFileSync(PYTHON, [resolve(__dirname, 'oracle_dispatch.py')], {
    encoding: 'utf8',
    env: { ...process.env, PYTHONIOENCODING: 'utf-8', WINGGO_MYSQL: MYSQL, WINGGO_DB_HOST: DB_HOST, WINGGO_DB_PORT: DB_PORT, WINGGO_DB_USER: DB_USER, WINGGO_DB_PASSWORD: DB_PASSWORD, WINGGO_DB_NAME: DB_NAME },
    stdio: ['ignore', 'pipe', 'pipe'],
    maxBuffer: 2 * 1024 * 1024,
  });
  const byOrder = new Map();
  let cur = null;
  for (const line of out.replace(/\r/g, '').split('\n')) {
    const h = line.match(/^== READY 订单 (\d+) (\S+) \| 重量 (\d+)g ==$/);
    if (h) { cur = { orderId: Number(h[1]), orderNo: h[2], weight: Number(h[3]), candidates: [], recommended: [] }; byOrder.set(cur.orderNo, cur); continue; }
    if (!cur) continue;
    const c = line.match(/^\s+(\S+): (ELIGIBLE#(\d+)|INELIGIBLE) \| 到店 ([\d.]+) \| 需 ([\d.]+)% \| (.*)$/);
    if (c) { cur.candidates.push({ code: c[1], eligible: c[2] !== 'INELIGIBLE', rank: c[3] ? Number(c[3]) : null, dist: Number(c[4]), req: Number(c[5]), reasons: c[6].trim() }); continue; }
    const rec = line.match(/^\s+推荐：(.+)$/);
    if (rec) cur.recommended = rec[1].startsWith('无候选') ? [] : rec[1].split('→').map((s) => s.trim()).filter(Boolean);
  }
  return { raw: out, byOrder };
}

// ── 开始 ──────────────────────────────────────────────────────────────────
if (args.has('--reset') || args.has('--reset-only')) {
  resetDb();
  console.log(`[reset] 清理 Redis winggo:* → ${JSON.stringify(await clearRedis())}`);
} else {
  const h = await request('GET', '/health').catch(() => null);
  if (!h || h.status !== 200) { console.error(`后端不可达：${BASE}/health（请先启动 8081，或加 --reset 重建演示库）`); process.exit(2); }
}
// 本机 Redis 运行在 WSL，Windows→WSL 端口转发在 WSL 唤醒/重置库后可能需要 ~1 秒恢复；等待 health.redis=UP（最多 15 秒），
// 避免把“Redis 刚被唤醒的瞬态”误记为 E2E 结果；等待后仍 DOWN 则 TC-01 如实失败。
for (let i = 0; i < 15; i += 1) {
  const hh = await request('GET', '/health').catch(() => null);
  if (hh && hh.status === 200 && hh.json && hh.json.data && hh.json.data.redis === 'UP') break;
  await new Promise((r) => setTimeout(r, 1000));
}
if (args.has('--reset-only')) {
  const hh = await request('GET', '/health').catch(() => null);
  console.log(`[reset-only] 演示库已恢复干净 seed（schema.sql + seed.sql），Redis winggo:* 已清空；health redis=${hh?.json?.data?.redis || 'unknown'}`);
  await new Promise((r) => setTimeout(r, 500)); // 等待 Redis 清理 socket 的关闭回调完成，避免 Node 退出期 libuv 断言
  process.exit(0);
}

const tok = {};
const state = { baseDash: null, main: null, drone: null, otherTask: null, createdDishId: null };
let admin, merchant1, merchant2, customer1, customer2;

// ═══════════════════════ 0. 健康检查与初始看板（TC-00/TC-50） ═══════════════════════
group('0. 健康检查与初始种子基线');

await check('TC-01', '健康检查：HTTP 200，status=UP、database=UP、redis=UP（服务名/时间字段齐全）', async () => {
  const h = await ok('GET', '/health');
  eq(h.service, 'winggo-server', 'service'); eq(h.status, 'UP', 'status'); eq(h.database, 'UP', 'database');
  eq(h.redis, 'UP', 'redis（本机 WSL Redis 6379 应可达；DOWN 表示 Redis/端口转发异常，主链路虽降级可用但本用例要求缓存在线）');
  assert(typeof h.time === 'string' && h.time.length >= 10, 'time 缺失');
  return `redis=${h.redis} time=${h.time}`;
});

await check('TC-02', '演示账号登录（admin/merchant1/merchant2/customer1/customer2）；错误口令 20003；用户对象不含口令哈希', async () => {
  const accounts = [['admin', 'ADMIN'], ['merchant1', 'MERCHANT'], ['merchant2', 'MERCHANT'], ['customer1', 'CUSTOMER'], ['customer2', 'CUSTOMER']];
  for (const [account, role] of accounts) {
    const r = await ok('POST', '/auth/login', { body: { account, password: 'WingGo@2026' } });
    assert(r.token && r.token.split('.').length === 3, `${account} 应返回三段式 JWT`);
    assert(r.tokenType === 'Bearer' && r.expiresInSeconds > 0, `${account} tokenType/expiresInSeconds 异常`);
    eq(r.user.role, role, `${account} role`);
    assert(!('passwordHash' in r.user) && !('password_hash' in r.user), 'UserVO 不应含口令哈希');
    tok[account] = r.token;
  }
  admin = tok.admin; merchant1 = tok.merchant1; merchant2 = tok.merchant2; customer1 = tok.customer1; customer2 = tok.customer2;
  const w = await bad('POST', '/auth/login', 401, { body: { account: 'admin', password: 'wrong-password' } });
  expectCode(w, 20003, '错误口令');
  const n = await bad('POST', '/auth/login', 401, { body: { account: 'no_such_user_xyz', password: 'WingGo@2026' } });
  expectCode(n, 20003, '不存在账号');
  const me = await ok('GET', '/auth/me', { token: customer1 });
  eq(me.maskedPhone, '138****0001', 'maskedPhone'); assert(!me.phone || /^\d{11}$/.test(me.phone), 'phone 字段异常');
  const m = await ok('GET', '/auth/me', { token: merchant1 });
  assert(m.merchantId === 1 && m.merchantStatus === 'APPROVED', `merchant1 me 异常：${JSON.stringify(m)}`);
  return '5 账号角色与脱敏校验通过';
});

await check('TC-03', '未登录/无效 Token：401 统一结构（20000/20001）；受保护资源不可读', async () => {
  const a = await bad('GET', '/admin/orders', 401);
  expectCode(a, 20000, '未登录');
  assert(/未登录|令牌|登录|Token/i.test(a.message), `message 说明不清：${a.message}`);
  const b = await bad('GET', '/admin/orders', 401, { token: 'eyJhbGciOiJIUzI1NiJ9.invalid.signature' });
  assert([20001, 20002].includes(b.code), `无效 token 应 20001/20002，实际 ${b.code}`);
  const c = await bad('GET', '/orders', 401);
  assert([20000, 20001].includes(c.code), '消费者订单列表未登录应 401');
  const d = await bad('GET', '/addresses', 401);
  assert(d.code !== 0, '地址未登录应 401');
  return `codes=${a.code}/${b.code}/${c.code}/${d.code}`;
});

await check('TC-04', '角色隔离：消费者/商家访问管理端 403/30002；管理员访问商家端 403/30002；消费者访问商家端 403', async () => {
  const a = await bad('GET', '/admin/orders', 403, { token: customer1 }); expectCode(a, 30002, 'customer→admin');
  const b = await bad('GET', '/admin/orders', 403, { token: merchant1 }); expectCode(b, 30002, 'merchant→admin');
  const c = await bad('GET', '/merchant/dishes', 403, { token: admin }); expectCode(c, 30002, 'admin→merchant');
  const d = await bad('GET', '/merchant/orders', 403, { token: customer1 });
  assert(d.code === 30002 || d.code === 30000, `customer→merchant code=${d.code}`);
  const e = await bad('POST', '/admin/dispatch/orders/3/auto', 403, { token: customer2 });
  assert(e.code === 30002, `customer 派单应 30002，实际 ${e.code}`);
  return '5 组越权请求全部被 403 拒绝';
});

await check('TC-05', '数据隔离：customer2 读/确认 customer1 订单 403/30001；修改他人地址被拒；商家订单列表仅本店', async () => {
  const a = await bad('GET', '/orders/1', 403, { token: customer2 }); expectCode(a, 30001, '他人订单详情');
  const b = await bad('GET', '/orders/1/tracking', 403, { token: customer2 }); expectCode(b, 30001, '他人订单追踪');
  const c = await bad('POST', '/orders/1/confirm', 403, { token: customer2 }); expectCode(c, 30001, '他人确认收货');
  const d = await request('PUT', '/addresses/1', { token: customer2, body: { receiverName: '越权', phone: '13800000002', addressDetail: 'x', x: 1, y: 1 } });
  assert(!(d.status >= 200 && d.status < 300), `customer2 改 customer1 地址应被拒，实际 HTTP ${d.status}`);
  const own = await ok('GET', '/addresses', { token: customer1 });
  assert(own.find((x) => x.id === 1).receiverName === '林小满', '他人地址被修改');
  const mp = await ok('GET', '/merchant/orders?page=1&size=100', { token: merchant1 });
  assert(mp.items.every((x) => x.merchantId === 1), '商家1 订单列表混入别家订单');
  const co = await ok('GET', '/orders?page=1&size=100', { token: customer1 });
  assert(co.items.every((x) => x.customerId === 4), 'customer1 订单列表混入他人订单');
  return `HTTP ${d.status}；customer1=${co.total} 单`;
});

await check('TC-06', '待审核商家限制：merchant2 不可用经营接口 403/40001；可读 profile=PENDING；/auth/me 状态一致', async () => {
  const a = await bad('GET', '/merchant/dishes', 403, { token: merchant2 }); expectCode(a, 40001, '待审核商家菜品');
  const b = await bad('GET', '/merchant/orders', 403, { token: merchant2 }); expectCode(b, 40001, '待审核商家订单');
  const prof = await ok('GET', '/merchant/profile', { token: merchant2 });
  eq(prof.status, 'PENDING', 'profile.status');
  const me = await ok('GET', '/auth/me', { token: merchant2 });
  eq(me.merchantStatus, 'PENDING', 'me.merchantStatus');
  return `profile=${prof.shopName} PENDING`;
});

await check('TC-07', '注册校验与成功：弱口令/非法用户名 400；重复用户名 409/20005；新用户注册即 CUSTOMER 并可登录', async () => {
  const w = await request('POST', '/auth/register', { body: { username: 'qa_e2e_01', phone: '13800000077', password: '123' } });
  assert(w.status === 400, `弱口令应 400，实际 ${w.status}`);
  const du = await bad('POST', '/auth/register', 409, { body: { username: 'customer1', phone: '13800000078', password: 'QaPass1234' } });
  expectCode(du, 20005, '重复用户名');
  const r = await ok('POST', '/auth/register', { body: { username: 'qa_e2e_01', phone: '13800000077', password: 'QaPass1234', nickname: 'QA验收员' } });
  eq(r.user.role, 'CUSTOMER', '新用户角色'); eq(r.user.nickname, 'QA验收员', 'nickname');
  const lg = await ok('POST', '/auth/login', { body: { account: 'qa_e2e_01', password: 'QaPass1234' } });
  const me = await ok('GET', '/auth/me', { token: lg.token });
  eq(me.username, 'qa_e2e_01', '新用户 me'); eq(me.maskedPhone, '138****0077', 'maskedPhone');
  return '注册/登录闭环通过（新增用户 id=' + r.user.id + '）';
});

await check('TC-08', '统一异常结构：未知路由 404/10002、非法 JSON 400/10006、空 body 登录 400', async () => {
  const a = await bad('GET', '/no-such-endpoint-qa', 404); expectCode(a, 10002, '未知路由');
  const b = await bad('POST', '/auth/login', 400, { rawBody: '{"account": "admin", ' }); expectCode(b, 10006, '非法 JSON');
  const c = await bad('POST', '/auth/login', 400, { body: {} });
  assert([10001, 10000].includes(c.code), `空登录体 code=${c.code}`);
  return `codes=${a.code}/${b.code}/${c.code}`;
});

await check('TC-50', '初始看板与干净 seed 精确一致：17 单 / 今日 9 / 完成 6 / 完成率 35.3% / 交易额 437.00 / 平均 13.9 分；机队 7/待命 5/均电 65.3/低电 1', async () => {
  const d = await ok('GET', '/admin/dashboard/overview', { token: admin });
  state.baseDash = d;
  const o = d.overview;
  eq(o.totalOrders, 17, 'totalOrders'); eq(o.todayOrders, 9, 'todayOrders'); eq(o.completedOrders, 6, 'completedOrders');
  eq(o.cancelledOrders, 2, 'cancelledOrders'); eq(o.exceptionOrders, 1, 'exceptionOrders');
  eq(o.completionRate, 35.3, 'completionRate'); near(Number(o.todaySimulatedTurnover), 437, 0.001, 'todaySimulatedTurnover');
  eq(o.averageDeliveryMinutes, 13.9, 'averageDeliveryMinutes');
  const f = d.fleetSummary;
  eq(f.totalDrones, 7, 'totalDrones'); eq(f.standbyCount, 5, 'standbyCount'); eq(f.averageBattery, 65.3, 'averageBattery'); eq(f.lowBatteryCount, 1, 'lowBatteryCount');
  eq(d.orderTrend.length, 7, 'orderTrend 长度'); eq(d.statusDistribution.length, 9, 'statusDistribution 长度');
  eq(d.statusDistribution.reduce((s, x) => s + x.count, 0), 17, 'statusDistribution 之和');
  eq(d.topMerchants[0].shopName, '云栈轻食·东区店', 'topMerchants[0]');
  eq(d.topDishes.length, 5, 'topDishes 长度');
  return `17/9/6/2/1, 35.3%, ¥437.00, 13.9min; ${d.generatedAt}`;
});

// ═══════════════════════ 1. 公开菜单与地址 ═══════════════════════
group('1. 公开菜单与地址（FR-01 / FR-08）');

await check('TC-09', '公开菜单：仅 APPROVED 商家与可售菜品（1 家 / 3 分类 / 7 菜）；待审核商家 404；待审核菜品 404/40008', async () => {
  const ms = await ok('GET', '/public/merchants');
  eq(ms.length, 1, '公开商家数'); eq(ms[0].shopName, '云栈轻食·东区店', 'shopName');
  assert(ms[0].reviewCount === 3 && ms[0].rating >= 4, `rating/reviewCount 聚合异常：${JSON.stringify(ms[0])}`);
  const menu = await ok('GET', '/public/merchants/1/menu');
  eq(menu.categories.length, 3, '分类数'); eq(menu.dishes.length, 7, '可售菜品数');
  assert(menu.dishes.every((d) => d.auditStatus === 'APPROVED' && d.status === 'ON_SALE'), '公开菜单含不可售菜品');
  assert(!menu.dishes.some((d) => d.id === 8 || d.id === 9), '待审核/驳回菜品出现在公开菜单');
  const pm = await bad('GET', '/public/merchants/2', 404); expectCode(pm, 40000, '待审核商家');
  await bad('GET', '/public/merchants/2/menu', 404);
  const pd = await bad('GET', '/public/dishes/8', 404); expectCode(pd, 40008, '待审核菜品');
  const p9 = await bad('GET', '/public/dishes/9', 404); expectCode(p9, 40008, '驳回菜品');
  const d1 = await ok('GET', '/public/dishes/1'); eq(d1.name, '香煎鸡胸能量碗', 'dish1.name');
  return '1 商家 / 3 分类 / 7 菜；不可售统一 404';
});

await check('TC-10', '地址：默认优先且归属隔离（customer1=3 条 default=id1；customer2=2 条 default=id3）；新增→设默认→改→删后恢复默认 id1', async () => {
  const a1 = await ok('GET', '/addresses', { token: customer1 });
  eq(a1.length, 3, 'customer1 地址数'); eq(a1[0].id, 1, '默认地址应排第一'); eq(a1[0].isDefault, 1, 'isDefault 1/0');
  const a2 = await ok('GET', '/addresses', { token: customer2 });
  eq(a2.length, 2, 'customer2 地址数'); eq(a2[0].id, 3, 'customer2 默认地址');
  const created = await ok('POST', '/addresses', { token: customer1, body: { receiverName: 'QA验收', phone: '13800000001', addressDetail: 'QA 临时收货点 9 号', x: 450, y: 550, isDefault: true } });
  assert(created.id > 0, '新增地址 id 缺失'); eq(created.isDefault, 1, '新增即默认');
  const list4 = await ok('GET', '/addresses', { token: customer1 });
  eq(list4.length, 4, '新增后地址数'); eq(list4[0].id, created.id, '新默认应排第一');
  const edited = await ok('PUT', `/addresses/${created.id}`, { token: customer1, body: { receiverName: 'QA验收-改', phone: '13800000001', addressDetail: 'QA 临时收货点 10 号', x: 460, y: 560 } });
  eq(edited.receiverName, 'QA验收-改', '编辑生效');
  const back = await ok('PUT', '/addresses/1/default', { token: customer1 });
  eq(back.isDefault, 1, '设默认'); eq((await ok('GET', '/addresses', { token: customer1 }))[0].id, 1, '默认恢复 id1');
  await ok('DELETE', `/addresses/${created.id}`, { token: customer1 });
  const list3 = await ok('GET', '/addresses', { token: customer1 });
  eq(list3.length, 3, '删除后地址数'); eq(list3[0].id, 1, '删除后默认 id1');
  const badCoord = await request('POST', '/addresses', { token: customer1, body: { receiverName: 'x', phone: '13800000001', addressDetail: 'x', x: 9999, y: 1 } });
  assert(badCoord.status === 400, `坐标越界应 400，实际 ${badCoord.status}`);
  return '3→4→3，默认切换与越界校验通过';
});

// ═══════════════════════ 2. 下单：服务端重算、幂等、校验 ═══════════════════════
group('2. 下单：重算/幂等/校验（FR-01）');

await check('TC-12', '创建主链路订单（黑椒牛肉卷饼×1）：服务端金额 22.50、重量 520g、WAIT_ACCEPT、模拟支付、快照与时间线齐全', async () => {
  const o = await ok('POST', '/orders', {
    token: customer1,
    body: { items: [{ dishId: 3, quantity: 1 }], addressId: 1, remark: 'QA 验收主链路：请尽快送达', requestId: 'qa-verify-main-001' },
  });
  state.main = o;
  assert(/^WG\d{8}\d{4}$/.test(o.orderNo), `订单号格式异常：${o.orderNo}`);
  eq(o.status, 'WAIT_ACCEPT', '初始状态'); eq(Number(o.productAmount), 22.5, 'productAmount'); eq(Number(o.totalAmount), 22.5, 'totalAmount');
  eq(Number(o.deliveryFee), 0, 'deliveryFee'); eq(o.totalWeightGrams, 520, 'totalWeightGrams');
  eq(o.customerId, 4, 'customerId'); eq(o.merchantId, 1, 'merchantId');
  eq(o.items.length, 1, 'items 数'); eq(o.items[0].dishName, '黑椒牛肉卷饼', 'dishName 快照'); near(Number(o.items[0].unitPrice), 22.5, 0.001, 'unitPrice 快照');
  eq(Number(o.items[0].subtotal), 22.5, 'subtotal');
  eq(o.pickupX, 260, 'pickupX'); eq(o.pickupY, 430, 'pickupY'); eq(o.receiverX, 700, 'receiverX'); eq(o.receiverY, 610, 'receiverY');
  eq(o.receiverName, '林小满', '收货人快照'); eq(o.payStatus, 'SIMULATED_PAID', 'payStatus'); assert(o.paymentNo && o.paidAt, '模拟支付编号/时间缺失');
  assert(o.review === null, '新订单 review 应为 null'); assert(Array.isArray(o.timeline) && o.timeline.length >= 1, 'timeline 缺失');
  eq(o.timeline[0].status, 'WAIT_ACCEPT', 'timeline[0].status'); eq(o.timeline[0].event, 'ORDER_CREATED', 'timeline[0].event');
  assert(o.task === null && o.drone === null, '新订单不应有任务/无人机');
  assert(o.availableActions.dispatch === false && o.availableActions.review === false, '新订单 availableActions 异常');
  return `#${o.id} ${o.orderNo} ¥${o.totalAmount} / ${o.totalWeightGrams}g`;
});

await check('TC-13', '金额服务端重算：客户端夹带 totalAmount=0.01 / productAmount=0.01 / deliveryFee=99 被忽略，仍按 DB 菜品价计算', async () => {
  // 使用同一 requestId 不会创建新单；因此先换 requestId 生成一笔“客户端改价”订单，验完立即取消（保持订单数可控）。
  const o = await ok('POST', '/orders', {
    token: customer1,
    body: { items: [{ dishId: 5, quantity: 2 }], addressId: 1, remark: 'QA 客户端改价探测', requestId: 'qa-verify-price-001', totalAmount: 0.01, productAmount: 0.01, deliveryFee: 99, unitPrice: 0.01 },
  });
  state.priceOrder = o;
  eq(Number(o.productAmount), 24, 'productAmount 应按 12.00×2=24.00'); eq(Number(o.totalAmount), 24, 'totalAmount'); eq(Number(o.deliveryFee), 0, 'deliveryFee 固定 0');
  eq(o.totalWeightGrams, 700, '重量 350×2');
  assert(o.items[0].unitPrice !== 0.01, '客户端 unitPrice 不得生效');
  await ok('POST', `/orders/${o.id}/cancel`, { token: customer1, body: { reason: 'QA 改价探测后取消' } });
  return `#${o.id} 实付 24.00（忽略客户端 0.01）；已取消`;
});

await check('TC-14', '下单参数校验：空明细 400、数量 0/100 被拒、不可售菜品 409、他人地址 400、缺地址 400、超长备注 400', async () => {
  const empty = await bad('POST', '/orders', 400, { token: customer1, body: { items: [], addressId: 1 } });
  assert([50002, 10001].includes(empty.code), `空明细 code=${empty.code}`);
  const q0 = await request('POST', '/orders', { token: customer1, body: { items: [{ dishId: 3, quantity: 0 }], addressId: 1 } });
  assert(q0.status === 400, `数量 0 应 400，实际 ${q0.status}`);
  const q100 = await request('POST', '/orders', { token: customer1, body: { items: [{ dishId: 3, quantity: 100 }], addressId: 1 } });
  assert(q100.status === 400, `数量 100 应 400，实际 ${q100.status}`);
  const off = await bad('POST', '/orders', 409, { token: customer1, body: { items: [{ dishId: 8, quantity: 1 }], addressId: 1 } });
  assert([50003, 50001].includes(off.code), `不可售菜品 code=${off.code}`);
  const otherAddr = await bad('POST', '/orders', 400, { token: customer1, body: { items: [{ dishId: 3, quantity: 1 }], addressId: 3 } });
  expectCode(otherAddr, 50005, '他人地址');
  const noAddr = await request('POST', '/orders', { token: customer1, body: { items: [{ dishId: 3, quantity: 1 }] } });
  assert(noAddr.status === 400, `缺地址应 400，实际 ${noAddr.status}`);
  const remarkTooLong = await request('POST', '/orders', { token: customer1, body: { items: [{ dishId: 3, quantity: 1 }], addressId: 1, remark: '长'.repeat(201) } });
  assert(remarkTooLong.status === 400, `超长备注应 400，实际 ${remarkTooLong.status}`);
  return `400/400/400/409/400/400/400`;
});

await check('TC-15', 'requestId 幂等：相同 requestId 重复提交返回同一订单，不重复建单（订单总数不变）', async () => {
  const before = sql('SELECT COUNT(*) FROM orders')[0][0];
  const dup = await ok('POST', '/orders', { token: customer1, body: { items: [{ dishId: 3, quantity: 1 }], addressId: 1, remark: '重复提交', requestId: 'qa-verify-main-001' } });
  eq(dup.id, state.main.id, '幂等应返回原订单'); eq(dup.orderNo, state.main.orderNo, 'orderNo');
  const after = sql('SELECT COUNT(*) FROM orders')[0][0];
  eq(after, before, '重复请求不应新增订单');
  return `重复提交返回 #${dup.id}，订单数保持 ${after}`;
});

group('3. 商家接单/拒单/出餐（FR-02）');

await check('TC-17', '商家接单→出餐：WAIT_ACCEPT→ACCEPTED→READY；重复接单/越序出餐 409/50001；订单 2（ACCEPTED）可正常出餐', async () => {
  const mainId = state.main.id;
  let o = await ok('POST', `/merchant/orders/${mainId}/accept`, { token: merchant1 });
  eq(o.status, 'ACCEPTED', '接单后状态'); assert(o.acceptedAt, 'acceptedAt 缺失');
  const dup = await bad('POST', `/merchant/orders/${mainId}/accept`, 409, { token: merchant1 }); expectCode(dup, 50001, '重复接单');
  const earlyReady = await bad('POST', '/merchant/orders/1/ready', 409, { token: merchant1 }); expectCode(earlyReady, 50001, '未接单越序出餐');
  o = await ok('POST', `/merchant/orders/${mainId}/ready`, { token: merchant1 });
  eq(o.status, 'READY', '出餐后状态'); assert(o.readyAt, 'readyAt 缺失');
  const dupReady = await bad('POST', `/merchant/orders/${mainId}/ready`, 409, { token: merchant1 }); expectCode(dupReady, 50001, '重复出餐');
  const acc2 = await bad('POST', '/merchant/orders/2/accept', 409, { token: merchant1 }); expectCode(acc2, 50001, '已接单再接受');
  const r2 = await ok('POST', '/merchant/orders/2/ready', { token: merchant1 });
  eq(r2.status, 'READY', 'order2 出餐');
  return `main #${mainId} READY；order2 READY；重复操作 50001`;
});

await check('TC-18', '商家拒单：必填原因（缺失 400/40004）；填写后 WAIT_ACCEPT→CANCELLED，写 cancelReason/refundNo/cancelledAt；重复拒单 50001', async () => {
  const noReason = await bad('POST', '/merchant/orders/1/reject', 400, { token: merchant1, body: {} });
  assert([40004, 10001].includes(noReason.code), `缺拒单原因 code=${noReason.code}`);
  const r = await ok('POST', '/merchant/orders/1/reject', { token: merchant1, body: { reason: 'QA 验收：食材售罄，抱歉' } });
  eq(r.status, 'CANCELLED', '拒单后状态'); eq(r.cancelReason, 'QA 验收：食材售罄，抱歉', 'cancelReason');
  assert(r.cancelledAt && r.refundNo, 'cancelledAt/refundNo 缺失'); eq(r.refundNo.startsWith('REFUND-'), true, 'refundNo 前缀');
  const dup = await bad('POST', '/merchant/orders/1/reject', 409, { token: merchant1, body: { reason: '再次拒单' } }); expectCode(dup, 50001, '重复拒单');
  const c = await ok('GET', '/orders/1', { token: customer1 });
  eq(c.status, 'CANCELLED', '消费者侧状态'); eq(c.refundNo, r.refundNo, '退款编号一致');
  return `order1 CANCELLED ${r.refundNo}`;
});

await check('TC-19', '商家工作台列表/统计：/merchant/orders 仅本店、分页结构完整、关键词过滤命中、stats.total 与列表 total 一致', async () => {
  const mp = await ok('GET', '/merchant/orders?page=1&size=50', { token: merchant1 });
  assert(Array.isArray(mp.items) && mp.page === 1 && mp.size === 50 && typeof mp.pages === 'number' && typeof mp.total === 'number', '分页结构异常');
  assert(mp.items.every((x) => x.merchantId === 1), '混入别家订单');
  const stats = await ok('GET', '/merchant/orders/stats', { token: merchant1 });
  eq(stats.total, mp.total, 'stats.total 与列表 total');
  for (const k of ['WAIT_ACCEPT', 'ACCEPTED', 'READY', 'ASSIGNED', 'DELIVERING', 'DELIVERED', 'COMPLETED', 'CANCELLED', 'EXCEPTION']) {
    assert(typeof stats[k] === 'number', `stats 缺 ${k}`);
  }
  const kw = await ok('GET', `/merchant/orders?page=1&size=10&keyword=${encodeURIComponent(state.main.orderNo)}`, { token: merchant1 });
  eq(kw.total, 1, '关键词过滤 total'); eq(kw.items[0].id, state.main.id, '关键词命中订单');
  const f = await ok('GET', '/merchant/orders?page=1&size=100&status=CANCELLED', { token: merchant1 });
  assert(f.items.every((x) => x.status === 'CANCELLED'), '状态过滤异常');
  return `本店 ${mp.total} 单；READY=${stats.READY} CANCELLED=${stats.CANCELLED}`;
});

// ═══════════════════════ 4. 派单：候选解释/自动/幂等/人工/无候选/取消释放 ═══════════════════════
group('4. 派单：候选解释、自动/人工、无候选、取消释放（FR-03）');

await check('TC-21', '非 READY 订单候选请求被拒：DELIVERED 订单 8 → 409/60001（订单不变）', async () => {
  const j = await bad('GET', '/admin/dispatch/orders/8/candidates', 409, { token: admin });
  expectCode(j, 60001, '非 READY 候选');
  const o = await ok('GET', '/orders/8', { token: admin }); eq(o.status, 'DELIVERED', '订单8状态不应变');
  return '409/60001';
});

let oracle = null;
await check('TC-22', '主订单候选与独立 oracle 对齐：eligible=3（DRN-001 → DRN-004 → DRN-002）；7 架逐机 distance/requiredEnergy/资格一致；原因可读', async () => {
  const cl = await ok('GET', `/admin/dispatch/orders/${state.main.id}/candidates`, { token: admin });
  eq(cl.eligibleCount, 3, 'eligibleCount'); eq(cl.candidates.length, 7, '候选总数');
  eq(cl.orderWeightGrams, 520, 'orderWeightGrams');
  const ranked = cl.candidates.filter((c) => c.eligible).sort((a, b) => a.rank - b.rank);
  eq(ranked.map((c) => c.droneCode).join(','), 'DRN-001,DRN-004,DRN-002', '候选排序');
  near(ranked[0].distanceToPickup, 148.66, 0.001, 'DRN-001 到店距离'); near(ranked[0].requiredEnergy, 42.7, 0.001, 'DRN-001 需电');
  near(ranked[1].distanceToPickup, 595.4, 0.001, 'DRN-004 到店距离'); near(ranked[1].requiredEnergy, 45.8, 0.001, 'DRN-004 需电');
  near(ranked[2].distanceToPickup, 595.4, 0.001, 'DRN-002 到店距离'); near(ranked[2].requiredEnergy, 45.8, 0.001, 'DRN-002 需电');
  eq(cl.thresholds.energyPer100Units, 2.5, 'energyPer100Units'); eq(cl.thresholds.safetyMarginPercent, 8, 'safetyMarginPercent');
  eq(cl.thresholds.takeoffEnergyPercent, 2, 'takeoffEnergyPercent'); eq(cl.thresholds.landingEnergyPercent, 1.5, 'landingEnergyPercent');
  const by = Object.fromEntries(cl.candidates.map((c) => [c.droneCode, c]));
  assert(by['DRN-003'].reasons.some((r) => r.includes('电量不足')), 'DRN-003 应电量不足');
  assert(by['DRN-005'].reasons.some((r) => r.includes('状态非待命')), 'DRN-005 应状态非待命');
  assert(by['DRN-007'].reasons.some((r) => r.includes('机巢已停用')), 'DRN-007 应机巢已停用');
  for (const c of cl.candidates.filter((x) => !x.eligible)) assert(c.reasons.length >= 1, `${c.droneCode} 无原因`);
  // 独立 oracle（读 MySQL 重新计算，不依赖后端实现）
  oracle = runOracle();
  const sec = oracle.byOrder.get(state.main.orderNo);
  assert(sec, `oracle 输出中未找到订单 ${state.main.orderNo}（当前 READY：${[...oracle.byOrder.keys()].join(',')}）`);
  eq(sec.weight, 520, 'oracle 重量');
  eq(sec.candidates.length, 7, 'oracle 候选数');
  for (const oc of sec.candidates) {
    const ac = by[oc.code];
    assert(ac, `API 缺 ${oc.code}`);
    eq(ac.eligible, oc.eligible, `${oc.code} eligible 与 oracle`);
    near(ac.distanceToPickup, oc.dist, 0.001, `${oc.code} 到店距离 vs oracle`);
    near(ac.requiredEnergy, oc.req, 0.001, `${oc.code} 需电 vs oracle`);
    eq(ac.rank, oc.rank, `${oc.code} rank vs oracle`);
  }
  eq(sec.recommended.join(','), 'DRN-001,DRN-004,DRN-002', 'oracle 推荐顺序');
  eq(ranked.map((c) => c.droneCode).join(','), sec.recommended.join(','), 'API 排序 vs oracle 推荐');
  return `3/7 eligible: ${sec.recommended.join(' → ')}；oracle 逐机一致`;
});

await check('TC-23', '自动派单成功：订单 ASSIGNED、DRN-001 LOADING、任务 LOADING、无人机绑定任务/载重；返回 idempotent=false', async () => {
  const r = await ok('POST', `/admin/dispatch/orders/${state.main.id}/auto`, { token: admin, body: {} });
  eq(r.success, true, 'success'); eq(r.idempotent, false, 'idempotent'); eq(r.droneCode, 'DRN-001', 'droneCode');
  assert(r.taskId > 0 && r.taskNo, 'taskId/taskNo 缺失'); state.mainTaskId = r.taskId; state.mainDroneId = r.droneId;
  const o = await ok('GET', `/orders/${state.main.id}`, { token: admin });
  eq(o.status, 'ASSIGNED', '订单状态'); eq(o.droneId, 1, 'droneId'); eq(o.droneStatus, 'LOADING', 'droneStatus');
  eq(o.taskId, r.taskId, 'taskId'); eq(o.taskStatus, 'LOADING', 'taskStatus'); assert(o.assignedAt, 'assignedAt 缺失');
  const d = await ok('GET', '/admin/drones/1', { token: admin });
  eq(d.status, 'LOADING', '无人机状态'); eq(d.currentTaskId, r.taskId, 'currentTaskId'); eq(d.currentOrderId, state.main.id, 'currentOrderId');
  eq(d.currentLoadGrams, 520, 'currentLoadGrams'); assert(d.currentOrderNo === state.main.orderNo, 'currentOrderNo');
  return `task #${r.taskId} ${r.taskNo} → DRN-001 / 载重 520g`;
});

await check('TC-24', '重复自动派单幂等：返回同一 taskId（idempotent=true），不重复占机；已派订单候选请求 409；不新增任务', async () => {
  const taskCountBefore = sql('SELECT COUNT(*) FROM delivery_task')[0][0];
  const r = await ok('POST', `/admin/dispatch/orders/${state.main.id}/auto`, { token: admin, body: {} });
  eq(r.success, true, 'success'); eq(r.idempotent, true, 'idempotent'); eq(r.taskId, state.mainTaskId, 'taskId 应相同'); eq(r.droneCode, 'DRN-001', 'droneCode');
  const c = await bad('GET', `/admin/dispatch/orders/${state.main.id}/candidates`, 409, { token: admin });
  assert([60001, 50001].includes(c.code), `已派订单候选 code=${c.code}`);
  const taskCountAfter = sql('SELECT COUNT(*) FROM delivery_task')[0][0];
  eq(taskCountAfter, taskCountBefore, '重复派单不应新增 delivery_task');
  const d = await ok('GET', '/admin/drones/1', { token: admin });
  eq(d.currentLoadGrams, 520, '重复派单不应重复累加载重'); eq(d.status, 'LOADING', '无人机状态');
  return `同 task #${r.taskId}；task 数保持 ${taskCountAfter}`;
});

await check('TC-25', '人工选机：DRN-001 已被主单占用（LOADING）时订单 4（830g）仅 DRN-002 合格、DRN-001 给出状态原因；人工 assign DRN-002 → ASSIGNED/LOADING；重复 assign 幂等；载重/任务绑定正确', async () => {
  const cl = await ok('GET', '/admin/dispatch/orders/4/candidates', { token: admin });
  const elig = cl.candidates.filter((c) => c.eligible).sort((a, b) => a.rank - b.rank);
  eq(cl.eligibleCount, 1, '订单4 eligibleCount（DRN-001 已 LOADING）');
  eq(elig.map((c) => c.droneCode).join(','), 'DRN-002', '订单4 候选');
  near(elig[0].distanceToPickup, 595.4, 0.001, '订单4 DRN-002 距离'); near(elig[0].requiredEnergy, 51.6, 0.001, '订单4 DRN-002 需电');
  const byCode = Object.fromEntries(cl.candidates.map((c) => [c.droneCode, c]));
  eq(byCode['DRN-001'].eligible, false, 'DRN-001 已被主单占用'); assert(byCode['DRN-001'].reasons.some((r) => r.includes('状态非待命')), 'DRN-001 应给出状态非待命原因');
  const pick = elig[0];
  const r = await ok('POST', '/admin/dispatch/orders/4/assign', { token: admin, body: { droneId: pick.droneId } });
  eq(r.success, true, 'success'); eq(r.idempotent, false, 'idempotent'); eq(r.droneCode, 'DRN-002', '人工选中 DRN-002');
  state.otherTaskId = r.taskId; state.otherDroneId = pick.droneId;
  const o = await ok('GET', '/orders/4', { token: admin });
  eq(o.status, 'ASSIGNED', '订单4 状态'); eq(o.droneId, 2, 'droneId'); eq(o.droneStatus, 'LOADING', 'droneStatus');
  const d = await ok('GET', '/admin/drones/2', { token: admin });
  eq(d.status, 'LOADING', 'DRN-002 状态'); eq(d.currentTaskId, r.taskId, 'currentTaskId'); eq(d.currentLoadGrams, 830, 'currentLoadGrams'); eq(d.currentOrderId, 4, 'currentOrderId');
  const again = await ok('POST', '/admin/dispatch/orders/4/assign', { token: admin, body: { droneId: 1 } });
  eq(again.idempotent, true, '重复 assign 应幂等'); eq(again.taskId, r.taskId, '同 taskId'); eq(again.droneCode, 'DRN-002', '仍为已派机');
  return `人工 assign DRN-002 → task #${r.taskId}；重复 assign 幂等`;
});

await check('TC-26', '无候选与人工选机拒绝：订单 5（1800g）auto → 409/60000（7 机逐机原因，eligibleCount=0）；assign 不合格 DRN-002 → 60004；assign 不存在 999 → 404/60006；订单/机队不变', async () => {
  const before = (await ok('GET', '/admin/dispatch/pending', { token: admin })).map((x) => x.id);
  const j = await bad('POST', '/admin/dispatch/orders/5/auto', 409, { token: admin, body: {} });
  expectCode(j, 60000, '无候选');
  assert(j.data && j.data.success === false, 'DispatchFailureVO.success 应为 false');
  eq(j.data.eligibleCount, 0, 'eligibleCount'); eq(j.data.candidates.length, 7, '无候选也应解释 7 架');
  assert(j.data.candidates.every((c) => c.eligible === false && c.reasons.length >= 1), '存在无原因的不合格候选');
  assert(j.data.candidates.some((c) => c.droneCode === 'DRN-002' && c.reasons.some((r) => r.includes('电量不足'))), 'DRN-002 应电量不足');
  assert(j.data.candidates.some((c) => c.droneCode === 'DRN-001' && c.reasons.some((r) => r.includes('载重不足'))), 'DRN-001 应载重不足');
  const o = await ok('GET', '/orders/5', { token: admin });
  eq(o.status, 'READY', '订单5 应保持 READY'); assert(o.taskId === null, '订单5 不应有 task');
  const a = await bad('POST', '/admin/dispatch/orders/5/assign', 409, { token: admin, body: { droneId: 2 } }); expectCode(a, 60004, '人工选不合格机');
  assert(a.data && a.data.eligible === false, '60004 data 应带候选判定');
  const nf = await bad('POST', '/admin/dispatch/orders/5/assign', 404, { token: admin, body: { droneId: 999 } }); expectCode(nf, 60006, '人工选不存在机');
  const d2 = await ok('GET', '/admin/drones/2', { token: admin });
  eq(d2.status, 'LOADING', 'DRN-002 应仍 LOADING（归订单4）');
  const after = (await ok('GET', '/admin/dispatch/pending', { token: admin })).map((x) => x.id);
  eq(after.join(','), before.join(','), '待派队列不应变化');
  return '60000/60004/60006 均符合，订单 5 READY 未占机';
});

await check('TC-27', '取消释放：订单 4（ASSIGNED/LOADING）由 customer2 取消 → CANCELLED + 模拟退款；任务 CANCELLED；DRN-002 释放回 STANDBY（载重 0/任务清空）', async () => {
  const oc = await ok('POST', '/orders/4/cancel', { token: customer2, body: { reason: 'QA 验收：临时有事，起飞前取消' } });
  eq(oc.status, 'CANCELLED', '订单4 状态'); eq(oc.cancelReason, 'QA 验收：临时有事，起飞前取消', 'cancelReason');
  assert(oc.cancelledAt && oc.refundNo, 'cancelledAt/refundNo 缺失'); assert(oc.refundNo.startsWith('REFUND-'), 'refundNo 前缀');
  const d = await ok('GET', '/admin/drones/2', { token: admin });
  eq(d.status, 'STANDBY', 'DRN-002 应释放回 STANDBY'); assert(d.currentTaskId === null, 'currentTaskId 应清空'); eq(d.currentLoadGrams, 0, '载重清零');
  const t = await ok('GET', '/orders/4/tracking', { token: customer2 });
  eq(t.orderStatus, 'CANCELLED', '追踪 orderStatus'); eq(t.task.status, 'CANCELLED', '追踪 task.status'); eq(t.allowedEvents.length, 0, '取消后 allowedEvents 应为空');
  const taskRow = sql(`SELECT status FROM delivery_task WHERE id=${state.otherTaskId}`)[0][0];
  eq(taskRow, 'CANCELLED', 'DB task 状态');
  return `CANCELLED ${oc.refundNo}；DRN-002 STANDBY`;
});

await check('TC-28', '起飞后禁止取消：种子订单 7（DELIVERING）消费者/管理员取消均 409/50006，状态与轨迹不变', async () => {
  const o0 = await ok('GET', '/orders/7', { token: admin });
  const c1 = await bad('POST', '/orders/7/cancel', 409, { token: customer2, body: { reason: 'QA：配送中取消' } }); expectCode(c1, 50006, '消费者起飞后取消');
  const c2 = await bad('POST', '/orders/7/cancel', 409, { token: admin, body: { reason: 'QA：管理员配送中取消' } }); expectCode(c2, 50006, '管理员起飞后取消');
  const o1 = await ok('GET', '/orders/7', { token: admin });
  eq(o1.status, 'DELIVERING', '订单7 应保持 DELIVERING'); eq(o1.status, o0.status, '状态不变');
  const t = await ok('GET', '/orders/7/tracking', { token: admin });
  eq(t.orderStatus, 'DELIVERING', 'tracking 仍 DELIVERING'); eq(t.traveled.length, 9, 'seed order7 traveled=9'); eq(t.drone.status, 'DELIVERING', 'DRN-006 DELIVERING');
  return '409/50006 两次；订单 7 未变';
});

// ═══════════════════════ 5. 主链路全推进：追踪/电量/确认/评价/返航/充电 ═══════════════════════
group('5. 全链路推进、追踪轨迹、确认收货与评价（FR-04 / FR-05）');

await check('TC-29', '派单后追踪：16 点路线、已走 5 点/31%、当前位置取餐点、allowedEvents=[START_DELIVERY]、时间线含 ORDER_DISPATCHED、模拟声明与 ETA 齐全', async () => {
  const t = await ok('GET', `/orders/${state.main.id}/tracking`, { token: customer1 });
  eq(t.route.length, 16, 'route 长度'); eq(t.traveled.length, 5, 'traveled 长度'); eq(t.progressPercent, 31, 'progressPercent');
  eq(t.currentPosition.x, 260, 'currentPosition.x'); eq(t.currentPosition.y, 430, 'currentPosition.y');
  eq(t.orderStatus, 'ASSIGNED', 'orderStatus'); eq(t.drone.code, 'DRN-001', 'drone.code'); eq(t.drone.status, 'LOADING', 'drone.status'); eq(t.task.status, 'LOADING', 'task.status');
  eq(t.allowedEvents.length, 1, 'allowedEvents 长度'); eq(t.allowedEvents[0], 'START_DELIVERY', 'allowedEvents[0]');
  assert(t.timeline.some((e) => e.event === 'ORDER_DISPATCHED'), 'timeline 缺 ORDER_DISPATCHED');
  assert(/模拟/.test(t.simulationNotice || ''), 'simulationNotice 应说明模拟');
  assert(typeof t.estimatedMinutesRemaining === 'number' && t.estimatedMinutesRemaining > 0, 'estimatedMinutesRemaining 缺失');
  assert(typeof t.phaseLabel === 'string' && t.phaseLabel.length > 0, 'phaseLabel 缺失');
  const kinds = new Set(t.route.map((p) => p.kind)); assert(kinds.has('NEST') && kinds.has('PICKUP') && kinds.has('DELIVERY'), 'route kind 不完整');
  return `5/16 · 31% · 12min · ${t.phaseLabel}`;
});

await check('TC-30', '非法推进：LOADING 直接 BEGIN_LANDING → 409/80001；非法 event → 400；状态/轨迹/电量不变（不重复扣电）', async () => {
  const t0 = await ok('GET', `/orders/${state.main.id}/tracking`, { token: customer1 });
  const j = await bad('POST', `/admin/orders/${state.main.id}/delivery/advance`, 409, { token: admin, body: { event: 'BEGIN_LANDING' } });
  expectCode(j, 80001, '跳级推进');
  const inv = await request('POST', `/admin/orders/${state.main.id}/delivery/advance`, { token: admin, body: { event: 'NOT_A_REAL_EVENT' } });
  assert(inv.status === 400, `非法 event 应 400，实际 ${inv.status}`);
  const o = await ok('GET', `/orders/${state.main.id}`, { token: admin }); eq(o.status, 'ASSIGNED', '订单应仍 ASSIGNED');
  const t1 = await ok('GET', `/orders/${state.main.id}/tracking`, { token: customer1 });
  eq(t1.traveled.length, t0.traveled.length, '轨迹不应增加'); eq(t1.drone.batteryPercent, t0.drone.batteryPercent, '电量不应变化');
  return '409/80001；400；状态/轨迹/电量均不变';
});

await check('TC-31', 'START_DELIVERY：三线 DELIVERING；轨迹 9/16=56%；扣电至约 74.45%；当前位置推进；时间线含 DELIVERY_STARTED', async () => {
  await ok('POST', `/admin/orders/${state.main.id}/delivery/advance`, { token: admin, body: { event: 'START_DELIVERY' } });
  const t = await ok('GET', `/orders/${state.main.id}/tracking`, { token: customer1 });
  eq(t.orderStatus, 'DELIVERING', 'orderStatus'); eq(t.drone.status, 'DELIVERING', 'drone.status'); eq(t.task.status, 'DELIVERING', 'task.status');
  eq(t.traveled.length, 9, 'traveled 长度'); eq(t.progressPercent, 56, 'progressPercent');
  near(t.drone.batteryPercent, 74.45, 0.06, '电量约 74.45%');
  assert(t.currentPosition.x !== 260 || t.currentPosition.y !== 430, '当前位置应离开取餐点');
  eq(t.allowedEvents.length, 1, 'allowedEvents'); eq(t.allowedEvents[0], 'BEGIN_LANDING', '下一事件');
  assert(t.timeline.some((e) => e.event === 'DELIVERY_STARTED'), 'timeline 缺 DELIVERY_STARTED');
  return `9/16 · 56% · 电量 ${t.drone.batteryPercent}%`;
});

await check('TC-32', 'BEGIN_LANDING：无人机/任务 LANDING，订单仍 DELIVERING；轨迹 11/16=69%；当前位置=收货点；电量约 72.95%', async () => {
  await ok('POST', `/admin/orders/${state.main.id}/delivery/advance`, { token: admin, body: { event: 'BEGIN_LANDING' } });
  const t = await ok('GET', `/orders/${state.main.id}/tracking`, { token: customer1 });
  eq(t.orderStatus, 'DELIVERING', 'orderStatus'); eq(t.drone.status, 'LANDING', 'drone.status'); eq(t.task.status, 'LANDING', 'task.status');
  eq(t.traveled.length, 11, 'traveled 长度'); eq(t.progressPercent, 69, 'progressPercent');
  near(t.drone.batteryPercent, 72.95, 0.06, '电量约 72.95%');
  eq(t.currentPosition.x, 700, 'currentPosition.x'); eq(t.currentPosition.y, 610, 'currentPosition.y');
  eq(t.allowedEvents[0], 'CONFIRM_DELIVERED', '下一事件');
  return `11/16 · 69% · 电量 ${t.drone.batteryPercent}%`;
});

await check('TC-33', 'CONFIRM_DELIVERED：订单 DELIVERED，无人机/任务 RETURNING，轨迹仍 11 点；未完成不可评价 409/90001；他人不可确认 403/30001', async () => {
  await ok('POST', `/admin/orders/${state.main.id}/delivery/advance`, { token: admin, body: { event: 'CONFIRM_DELIVERED' } });
  const t = await ok('GET', `/orders/${state.main.id}/tracking`, { token: customer1 });
  eq(t.orderStatus, 'DELIVERED', 'orderStatus'); eq(t.drone.status, 'RETURNING', 'drone.status'); eq(t.task.status, 'RETURNING', 'task.status');
  eq(t.traveled.length, 11, 'traveled 长度（CONFIRM_DELIVERED 不追加点）');
  near(t.drone.batteryPercent, 72.95, 0.06, '电量不应再变');
  eq(t.allowedEvents[0], 'CONFIRM_RETURNED', '下一事件');
  assert(t.estimatedMinutesRemaining === 4, `RETURNING ETA 应 4 分钟，实际 ${t.estimatedMinutesRemaining}`);
  const rv = await bad('POST', `/orders/${state.main.id}/review`, 409, { token: customer1, body: { rating: 5, content: '提前评价' } });
  assert([90001, 50001].includes(rv.code), `未完成评价 code=${rv.code}`);
  const other = await bad('POST', `/orders/${state.main.id}/confirm`, 403, { token: customer2 }); expectCode(other, 30001, '他人确认收货');
  return `DELIVERED / RETURNING；未评价 409/${rv.code}`;
});

await check('TC-34', '确认收货：customer1 DELIVERED→COMPLETED（completedAt 写入，availableActions.review=true）；重复确认 409/50010', async () => {
  const o = await ok('POST', `/orders/${state.main.id}/confirm`, { token: customer1 });
  eq(o.status, 'COMPLETED', '状态'); assert(o.completedAt, 'completedAt 缺失'); eq(o.reviewed, false, '未评价');
  assert(o.availableActions.review === true, 'availableActions.review 应为 true');
  const dup = await bad('POST', `/orders/${state.main.id}/confirm`, 409, { token: customer1 }); expectCode(dup, 50010, '重复确认');
  const o2 = await ok('GET', `/orders/${state.main.id}`, { token: customer1 }); eq(o2.status, 'COMPLETED', '最终状态');
  return `COMPLETED at ${o.completedAt}`;
});

await check('TC-35', '评价：评分 0/6 → 400/90002；超长内容 400；5 星+标签成功（tags 数组）；重复 409/90000；订单 reviewed=true；商家摘要 4 条均分 4.5；公开商家评分同步', async () => {
  const r0 = await bad('POST', `/orders/${state.main.id}/review`, 400, { token: customer1, body: { rating: 0 } });
  assert([90002, 10001].includes(r0.code), `评分 0 code=${r0.code}`);
  const r6 = await bad('POST', `/orders/${state.main.id}/review`, 400, { token: customer1, body: { rating: 6 } });
  assert([90002, 10001].includes(r6.code), `评分 6 code=${r6.code}`);
  const longContent = await request('POST', `/orders/${state.main.id}/review`, { token: customer1, body: { rating: 5, content: '字'.repeat(501) } });
  assert(longContent.status === 400, `超长评价应 400，实际 ${longContent.status}`);
  const rv = await ok('POST', `/orders/${state.main.id}/review`, { token: customer1, body: { rating: 5, content: 'QA 验收：配送很稳，餐品完好。', tags: ['准时送达', '包装完好'] } });
  eq(rv.rating, 5, 'rating'); eq(rv.orderId, state.main.id, 'orderId'); assert(Array.isArray(rv.tags) && rv.tags.includes('准时送达') && rv.tags.includes('包装完好'), 'tags 应为数组');
  const dup = await bad('POST', `/orders/${state.main.id}/review`, 409, { token: customer1, body: { rating: 4 } }); expectCode(dup, 90000, '重复评价');
  const o = await ok('GET', `/orders/${state.main.id}`, { token: customer1 });
  eq(o.reviewed, true, 'reviewed'); assert(o.review && o.review.rating === 5 && o.review.id === rv.id, '订单详情应带 review');
  const sum = await ok('GET', '/merchant/reviews/summary', { token: merchant1 });
  eq(sum.reviewCount, 4, 'reviewCount'); near(sum.averageRating, 4.5, 0.06, 'averageRating 约 4.5');
  assert(Array.isArray(sum.ratingDistribution) && sum.ratingDistribution.length === 5, 'ratingDistribution 应有 5 档');
  const pub = await ok('GET', '/public/merchants');
  eq(pub[0].reviewCount, 4, '公开商家 reviewCount'); near(pub[0].rating, 4.5, 0.06, '公开商家 rating');
  return `Review #${rv.id} 5★；摘要 4 条均分 ${sum.averageRating}`;
});

await check('TC-36', 'CONFIRM_RETURNED：无人机/任务 CHARGING，轨迹 16/16=100%，电量约 57.35%，当前位置回机巢；订单保持 COMPLETED；allowedEvents=[COMPLETE_CHARGING]', async () => {
  await ok('POST', `/admin/orders/${state.main.id}/delivery/advance`, { token: admin, body: { event: 'CONFIRM_RETURNED' } });
  const t = await ok('GET', `/orders/${state.main.id}/tracking`, { token: customer1 });
  eq(t.orderStatus, 'COMPLETED', 'orderStatus'); eq(t.drone.status, 'CHARGING', 'drone.status'); eq(t.task.status, 'CHARGING', 'task.status');
  eq(t.traveled.length, 16, 'traveled 长度'); eq(t.progressPercent, 100, 'progressPercent');
  near(t.drone.batteryPercent, 57.35, 0.06, '电量约 57.35%');
  eq(t.currentPosition.x, 120, 'currentPosition.x'); eq(t.currentPosition.y, 380, 'currentPosition.y');
  eq(t.allowedEvents.length, 1, 'allowedEvents 长度'); eq(t.allowedEvents[0], 'COMPLETE_CHARGING', '下一事件');
  assert(t.timeline.some((e) => e.event === 'ORDER_CONFIRMED'), 'timeline 缺 ORDER_CONFIRMED');
  return `16/16 · 100% · 电量 ${t.drone.batteryPercent}%`;
});

await check('TC-37', 'COMPLETE_CHARGING：无人机 STANDBY/电量 100/载重 0/任务清空；任务 COMPLETED；轨迹仍 16 点；终态再推进 409；时间线完整', async () => {
  await ok('POST', `/admin/orders/${state.main.id}/delivery/advance`, { token: admin, body: { event: 'COMPLETE_CHARGING' } });
  const t = await ok('GET', `/orders/${state.main.id}/tracking`, { token: customer1 });
  eq(t.drone.status, 'STANDBY', 'drone.status'); eq(t.drone.batteryPercent, 100, 'drone.batteryPercent'); eq(t.task.status, 'COMPLETED', 'task.status');
  eq(t.traveled.length, 16, 'traveled 长度'); eq(t.allowedEvents.length, 0, '终态 allowedEvents 应为空');
  assert(t.estimatedMinutesRemaining === 0 || t.estimatedMinutesRemaining === null, `终态 ETA 应为 0/null，实际 ${t.estimatedMinutesRemaining}`);
  const d = await ok('GET', '/admin/drones/1', { token: admin });
  eq(d.status, 'STANDBY', '无人机'); eq(d.batteryPercent, 100, '电量'); eq(d.currentLoadGrams, 0, '载重'); assert(d.currentTaskId === null && d.currentOrderId === null, '任务应清空');
  const j = await bad('POST', `/admin/orders/${state.main.id}/delivery/advance`, 409, { token: admin, body: { event: 'COMPLETE_CHARGING' } });
  assert([80001, 80002, 80003].includes(j.code), `终态再推进 code=${j.code}`);
  const events = t.timeline.map((e) => e.event);
  for (const ev of ['ORDER_CREATED', 'ORDER_ACCEPTED', 'ORDER_READY', 'ORDER_DISPATCHED', 'DELIVERY_STARTED', 'ORDER_DELIVERED', 'ORDER_CONFIRMED']) {
    assert(events.includes(ev), `时间线缺 ${ev}：${events.join(',')}`);
  }
  return `STANDBY 100%；task COMPLETED；timeline ${events.length} 条`;
});

await check('TC-38', '追踪接口权限：未登录 401；customer2 403/30001；merchant1（本店）与 admin 可见；无任务历史订单追踪 route=[]', async () => {
  const a = await bad('GET', `/orders/${state.main.id}/tracking`, 401);
  assert([20000, 20001].includes(a.code), '未登录 tracking 应 401/20000');
  const b = await bad('GET', `/orders/${state.main.id}/tracking`, 403, { token: customer2 }); expectCode(b, 30001, '他人追踪');
  const m = await ok('GET', `/orders/${state.main.id}/tracking`, { token: merchant1 }); eq(m.orderNo, state.main.orderNo, '商家可追踪本店订单');
  const ad = await ok('GET', `/orders/${state.main.id}/tracking`, { token: admin }); eq(ad.orderId, state.main.id, 'admin 可追踪');
  const t1 = await ok('GET', '/orders/1/tracking', { token: customer1 });
  eq(t1.orderStatus, 'CANCELLED', 'order1 已取消'); assert(Array.isArray(t1.route) && t1.route.length === 0, '无任务订单 route 应为 []');
  return `401/403/200/200；order1 无任务 route=0`;
});

// ═══════════════════════ 6. 异常：登记/恢复/关闭 ═══════════════════════
group('6. 异常登记、恢复与关闭（FR-10）');

await check('TC-39', '种子异常单 11（READY 阶段 OPEN、可恢复）：REOPEN→READY 清空异常字段；重复恢复 409/50008 或 50009；随后消费者可取消→CANCELLED', async () => {
  const o0 = await ok('GET', '/orders/11', { token: admin });
  eq(o0.status, 'EXCEPTION', '初始状态'); eq(o0.exceptionRecoverable, true, 'recoverable');
  assert(o0.availableActions.resolveException.includes('REOPEN') && o0.availableActions.resolveException.includes('CLOSE'), 'resolveException 应含 REOPEN/CLOSE');
  const o1 = await ok('POST', '/admin/orders/11/exception/resolve', { token: admin, body: { decision: 'REOPEN', remark: 'QA：检查后恢复待派' } });
  eq(o1.status, 'READY', '恢复后状态'); assert(o1.exceptionReason === null || o1.exceptionReason === '', 'exceptionReason 应清空');
  assert(o1.exceptionRecoverable === false || o1.exceptionRecoverable === null, 'exceptionRecoverable 应清空');
  const again = await bad('POST', '/admin/orders/11/exception/resolve', 409, { token: admin, body: { decision: 'CLOSE' } });
  assert([50008, 50009].includes(again.code), `无开放异常再处理 code=${again.code}`);
  const c = await ok('POST', '/orders/11/cancel', { token: customer1, body: { reason: 'QA：恢复后不再需要' } });
  eq(c.status, 'CANCELLED', '取消状态');
  return `EXCEPTION→READY→CANCELLED；再处理 409/${again.code}`;
});

await check('TC-40', 'LOADING 阶段异常：订单 3 自动派单→登记异常→EXCEPTION、可恢复、DRN-001 立刻回 STANDBY、任务 EXCEPTION；REOPEN→READY 后可再次派单（新任务）并 START_DELIVERY', async () => {
  const r = await ok('POST', '/admin/dispatch/orders/3/auto', { token: admin, body: {} });
  eq(r.droneCode, 'DRN-001', '订单3 应派 DRN-001'); state.exTask1 = r.taskId;
  const noReason = await request('POST', '/admin/orders/3/exception', { token: admin, body: {} });
  assert(noReason.status === 400, `异常缺原因应 400，实际 ${noReason.status}`);
  const o = await ok('POST', '/admin/orders/3/exception', { token: admin, body: { reason: 'QA：起飞前设备告警' } });
  eq(o.status, 'EXCEPTION', '异常状态'); eq(o.exceptionRecoverable, true, 'LOADING 异常应可恢复'); eq(o.droneStatus, 'STANDBY', '异常后无人机立即 STANDBY');
  assert(o.availableActions.resolveException.includes('REOPEN'), '可恢复异常应提供 REOPEN');
  const d = await ok('GET', '/admin/drones/1', { token: admin });
  eq(d.status, 'STANDBY', 'DRN-001 释放'); assert(d.currentTaskId === null, 'currentTaskId 清空'); eq(d.currentLoadGrams, 0, '载重清零');
  const taskStatus = sql(`SELECT status FROM delivery_task WHERE id=${state.exTask1}`)[0][0]; eq(taskStatus, 'EXCEPTION', '原任务 EXCEPTION');
  const t = await ok('GET', '/orders/3/tracking', { token: admin });
  eq(t.allowedEvents.length, 0, '异常态 allowedEvents 应为空'); assert(t.timeline.some((e) => e.event === 'ORDER_EXCEPTION'), 'timeline 缺 ORDER_EXCEPTION');
  const o2 = await ok('POST', '/admin/orders/3/exception/resolve', { token: admin, body: { decision: 'REOPEN', remark: 'QA：检查后恢复' } });
  eq(o2.status, 'READY', '恢复后 READY');
  const r2 = await ok('POST', '/admin/dispatch/orders/3/auto', { token: admin, body: {} });
  eq(r2.droneCode, 'DRN-001', '重派 DRN-001'); assert(r2.taskId !== state.exTask1, '重派应生成新任务'); state.exTask2 = r2.taskId;
  await ok('POST', '/admin/orders/3/delivery/advance', { token: admin, body: { event: 'START_DELIVERY' } });
  return `task #${state.exTask1} EXCEPTION → 新任务 #${r2.taskId} 已起飞`;
});

await check('TC-41', '配送中异常：订单/任务 EXCEPTION、无人机 RETURNING、不可恢复；REOPEN 409/50009；CLOSE→CANCELLED + refundNo；无人机回 STANDBY 释放；时间线留痕', async () => {
  const o = await ok('POST', '/admin/orders/3/exception', { token: admin, body: { reason: 'QA：航路天气模拟异常' } });
  eq(o.status, 'EXCEPTION', '异常状态'); eq(o.exceptionRecoverable, false, '空中异常应不可恢复'); eq(o.droneStatus, 'RETURNING', '无人机应 RETURNING');
  const d = await ok('GET', '/admin/drones/1', { token: admin });
  eq(d.status, 'RETURNING', 'DRN-001 RETURNING'); eq(d.currentTaskId, state.exTask2, '仍绑定异常任务');
  const badReopen = await bad('POST', '/admin/orders/3/exception/resolve', 409, { token: admin, body: { decision: 'REOPEN' } });
  expectCode(badReopen, 50009, '不可恢复异常 REOPEN');
  const closed = await ok('POST', '/admin/orders/3/exception/resolve', { token: admin, body: { decision: 'CLOSE', remark: 'QA：关闭异常并模拟退款' } });
  eq(closed.status, 'CANCELLED', '关闭后订单 CANCELLED'); assert(closed.refundNo && closed.refundNo.startsWith('REFUND-'), '关闭应有模拟 refundNo');
  const d2 = await ok('GET', '/admin/drones/1', { token: admin });
  eq(d2.status, 'STANDBY', '关闭后 DRN-001 STANDBY'); assert(d2.currentTaskId === null, 'currentTaskId 清空'); eq(d2.currentLoadGrams, 0, '载重清零');
  const t = await ok('GET', '/orders/3/tracking', { token: admin });
  eq(t.orderStatus, 'CANCELLED', 'tracking 订单状态'); eq(t.task.status, 'CANCELLED', 'tracking 任务状态');
  assert(t.timeline.some((e) => e.event === 'ORDER_EXCEPTION'), '时间线应保留 ORDER_EXCEPTION');
  assert(t.timeline.some((e) => e.event === 'EXCEPTION_CLOSED' || e.event === 'ORDER_CANCELLED'), '时间线缺关闭/取消事件');
  const ex = sql('SELECT status, resolution FROM delivery_exception WHERE order_id=3 ORDER BY id DESC LIMIT 1')[0];
  eq(ex[0], 'CLOSED', '异常记录状态');
  const closedAgain = await bad('POST', '/admin/orders/3/exception/resolve', 409, { token: admin, body: { decision: 'CLOSE' } });
  assert([50008, 50009].includes(closedAgain.code), `已关闭异常再处理 code=${closedAgain.code}`);
  return `REOPEN 50009 → CLOSE CANCELLED ${closed.refundNo}；DRN-001 STANDBY`;
});

await check('TC-42', '异常入口非法状态：已取消订单 4 再登记异常 → 409/50007；缺原因 400；订单状态不变', async () => {
  const a = await bad('POST', '/admin/orders/4/exception', 409, { token: admin, body: { reason: 'QA：已取消单' } });
  expectCode(a, 50007, '已取消订单异常');
  const b = await request('POST', '/admin/orders/3/exception', { token: admin, body: {} });
  assert(b.status === 400 || b.status === 409, `缺原因应 400/409，实际 ${b.status}`);
  const o = await ok('GET', '/orders/4', { token: admin }); eq(o.status, 'CANCELLED', '状态不变');
  return '409/50007';
});

// ═══════════════════════ 7. 入驻审核、菜品审核与生命周期、分类 ═══════════════════════
group('7. 商家入驻审核、菜品审核与生命周期、分类（FR-09）');

await check('TC-43', '商家入驻审核：merchant2 驳回缺理由 400/40004；审批通过→APPROVED，/auth/me 状态同步；merchant2 可进入经营接口（5 道菜）', async () => {
  const noRemark = await bad('POST', '/admin/merchants/2/audit', 400, { token: admin, body: { approved: false } });
  assert([40004, 10001].includes(noRemark.code), `驳回缺理由 code=${noRemark.code}`);
  const m = await ok('POST', '/admin/merchants/2/audit', { token: admin, body: { approved: true, remark: 'QA：资料齐全，同意入驻' } });
  eq(m.status, 'APPROVED', 'audit 状态');
  const me = await ok('GET', '/auth/me', { token: merchant2 });
  eq(me.merchantStatus, 'APPROVED', 'me.merchantStatus'); eq(me.role, 'MERCHANT', 'role');
  const list = await ok('GET', '/merchant/dishes?page=1&size=20', { token: merchant2 });
  eq(list.total, 5, 'merchant2 菜品数');
  const adminList = await ok('GET', '/admin/merchants?page=1&size=10&status=PENDING', { token: admin });
  eq(adminList.total, 0, '审核后 PENDING 商家应为 0');
  return `merchant2 APPROVED；菜品 5 道`;
});

await check('TC-44', '菜品审核：驳回缺理由 400/40011；驳回 dish11→REJECTED/OFF_SALE；通过 dish10→上架→公开可见；编辑后强制 PENDING/OFF_SALE 并不再公开', async () => {
  const noRemark = await bad('POST', '/admin/dishes/11/audit', 400, { token: admin, body: { approved: false } });
  assert([40011, 10001].includes(noRemark.code), `驳回缺理由 code=${noRemark.code}`);
  const rej = await ok('POST', '/admin/dishes/11/audit', { token: admin, body: { approved: false, remark: 'QA：图片不清晰' } });
  eq(rej.auditStatus, 'REJECTED', 'dish11 auditStatus'); eq(rej.status, 'OFF_SALE', 'dish11 status');
  const ap = await ok('POST', '/admin/dishes/10/audit', { token: admin, body: { approved: true } });
  eq(ap.auditStatus, 'APPROVED', 'dish10 审核通过');
  const on = await ok('PATCH', '/merchant/dishes/10/status', { token: merchant2, body: { status: 'ON_SALE' } });
  eq(on.status, 'ON_SALE', 'dish10 上架');
  const menu2 = await ok('GET', '/public/merchants/2/menu');
  assert(menu2.dishes.some((d) => d.id === 10), 'dish10 审核上架后应公开可见');
  const edit = await ok('PUT', '/merchant/dishes/10', { token: merchant2, body: { name: '招牌卤鸡腿（升级版）', categoryId: 4, description: 'QA：编辑后重审', price: 16.5, weightGrams: 520, imageUrl: '/images/dish-10.svg' } });
  eq(edit.auditStatus, 'PENDING', '编辑后 PENDING'); eq(edit.status, 'OFF_SALE', '编辑后 OFF_SALE'); near(Number(edit.price), 16.5, 0.001, '编辑后价格');
  const menu3 = await ok('GET', '/public/merchants/2/menu');
  assert(!menu3.dishes.some((d) => d.id === 10), '编辑重审后不应继续公开');
  return 'dish11 REJECTED；dish10 APPROVED→ON_SALE→编辑重置 PENDING';
});

await check('TC-45', '新增菜品生命周期：新增默认 PENDING/OFF_SALE→未审核上架 409/40013→审核通过→上架→公开可见→软删除后公开 404/40008', async () => {
  const d = await ok('POST', '/merchant/dishes', { token: merchant1, body: { name: 'QA 试吃能量碗', categoryId: 1, description: 'QA 临时菜品', price: 9.9, weightGrams: 450, imageUrl: '/images/dish-01.svg' } });
  state.createdDishId = d.id;
  eq(d.auditStatus, 'PENDING', '新增 auditStatus'); eq(d.status, 'OFF_SALE', '新增 status');
  const early = await bad('PATCH', `/merchant/dishes/${d.id}/status`, 409, { token: merchant1, body: { status: 'ON_SALE' } });
  expectCode(early, 40013, '未审核上架');
  await ok('POST', `/admin/dishes/${d.id}/audit`, { token: admin, body: { approved: true } });
  const on = await ok('PATCH', `/merchant/dishes/${d.id}/status`, { token: merchant1, body: { status: 'ON_SALE' } });
  eq(on.status, 'ON_SALE', '上架');
  const menu = await ok('GET', '/public/merchants/1/menu');
  assert(menu.dishes.some((x) => x.id === d.id), '新增上架菜品未出现在公开菜单');
  await ok('DELETE', `/merchant/dishes/${d.id}`, { token: merchant1 });
  const gone = await bad('GET', `/public/dishes/${d.id}`, 404); expectCode(gone, 40008, '删除后公开查询');
  const menuAfter = await ok('GET', '/public/merchants/1/menu');
  eq(menuAfter.dishes.length, 7, '删除后公开菜数恢复 7');
  return `dish #${d.id} 全生命周期通过，删除后公开菜恢复 7`;
});

await check('TC-46', '分类管理：创建分类→重名 409/40006→更新→删除空分类成功；删除有菜分类 409/40007；越权/未审核商家不可管理', async () => {
  const c = await ok('POST', '/merchant/categories', { token: merchant1, body: { name: 'QA 临时分类', sortOrder: 99 } });
  assert(c.id > 0, '分类 id 缺失');
  const dup = await bad('POST', '/merchant/categories', 409, { token: merchant1, body: { name: 'QA 临时分类' } }); expectCode(dup, 40006, '分类重名');
  const up = await ok('PUT', `/merchant/categories/${c.id}`, { token: merchant1, body: { name: 'QA 临时分类-改', sortOrder: 98 } });
  eq(up.name, 'QA 临时分类-改', '分类改名');
  const inUse = await bad('DELETE', '/merchant/categories/1', 409, { token: merchant1 }); expectCode(inUse, 40007, '有菜分类删除');
  await ok('DELETE', `/merchant/categories/${c.id}`, { token: merchant1 });
  const cs = await ok('GET', '/merchant/categories', { token: merchant1 });
  assert(!cs.some((x) => x.id === c.id), '删除后分类仍存在');
  const cross = await request('PUT', `/merchant/categories/${c.id}`, { token: merchant2, body: { name: '越权' } });
  assert(cross.status === 404 || cross.status === 403, `跨店分类操作应 403/404，实际 ${cross.status}`);
  return `分类 #${c.id} 增改删通过；重名 40006、有菜 40007`;
});

// ═══════════════════════ 8. 机队与机巢 ═══════════════════════
group('8. 机队与机巢管理（FR-06）');

await check('TC-47', '机巢/无人机 CRUD 与保护：建巢→重号 70001/重名 70002→建机（STANDBY 88）→容量满 70005→重码 70011→改档案不改运行态→有机关联删巢 409/70003→删机→删巢', async () => {
  const nest = await ok('POST', '/admin/nests', { token: admin, body: { code: 'NEST-QA-01', name: 'QA 测试机巢', locationName: 'QA 测试楼顶', x: 500, y: 500, capacity: 1, remark: 'QA 临时验证' } });
  const dupCode = await bad('POST', '/admin/nests', 409, { token: admin, body: { code: 'NEST-QA-01', name: '重号机巢', locationName: 'x', x: 1, y: 1, capacity: 1 } }); expectCode(dupCode, 70001, '机巢重号');
  const dupName = await bad('POST', '/admin/nests', 409, { token: admin, body: { code: 'NEST-QA-02', name: 'QA 测试机巢', locationName: 'x', x: 1, y: 1, capacity: 1 } }); expectCode(dupName, 70002, '机巢重名');
  const dr = await ok('POST', '/admin/drones', { token: admin, body: { code: 'DRN-QA-01', model: 'QA 测试机 T1', nestId: nest.id, maxPayloadGrams: 1200, ratedEnduranceMinutes: 25, initialBatteryPercent: 88, remark: 'QA' } });
  eq(dr.status, 'STANDBY', '新机状态'); eq(dr.batteryPercent, 88, '初始电量'); eq(dr.currentLoadGrams, 0, '载重'); assert(dr.currentTaskId === null, 'currentTaskId');
  const full = await bad('POST', '/admin/drones', 409, { token: admin, body: { code: 'DRN-QA-02', model: 'QA 机 T2', nestId: nest.id, maxPayloadGrams: 1200, initialBatteryPercent: 80 } }); expectCode(full, 70005, '机巢容量满');
  const dupDr = await bad('POST', '/admin/drones', 409, { token: admin, body: { code: 'DRN-QA-01', model: '重复编号', nestId: 1, maxPayloadGrams: 1200, initialBatteryPercent: 80 } }); expectCode(dupDr, 70011, '无人机重码');
  const up = await ok('PUT', `/admin/drones/${dr.id}`, { token: admin, body: { model: 'QA 测试机 T1-改', nestId: nest.id, maxPayloadGrams: 1300, ratedEnduranceMinutes: 30, remark: '只改档案', status: 'DELIVERING', batteryPercent: 1, currentTaskId: 1, currentLoadGrams: 999 } });
  eq(up.model, 'QA 测试机 T1-改', '档案修改'); eq(up.maxPayloadGrams, 1300, '载重档案'); eq(up.status, 'STANDBY', '运行态 status 不得被改'); eq(up.batteryPercent, 88, '电量不得被改'); assert(up.currentTaskId === null, 'currentTaskId 不得被改'); eq(up.currentLoadGrams, 0, '载重不得被改');
  const delNestBlocked = await bad('DELETE', `/admin/nests/${nest.id}`, 409, { token: admin }); expectCode(delNestBlocked, 70003, '有机关联删巢');
  await ok('DELETE', `/admin/drones/${dr.id}`, { token: admin });
  await ok('DELETE', `/admin/nests/${nest.id}`, { token: admin });
  const nestList = await ok('GET', '/admin/nests?page=1&size=20', { token: admin }); eq(nestList.total, 3, '清理后机巢数');
  const droneList = await ok('GET', '/admin/drones?page=1&size=20', { token: admin }); eq(droneList.total, 7, '清理后无人机数');
  return 'CRUD 与 70001/70002/70005/70011/70003 全部通过';
});

await check('TC-48', '运行态保护：非 STANDBY 无人机改 nestId → 409/70015；历史任务引用删除 409/70012；停用机巢 3 仍被引用不可删 409/70003；种子 DRN-006 未变', async () => {
  const before = await ok('GET', '/admin/drones/6', { token: admin });
  eq(before.status, 'DELIVERING', 'DRN-006 状态'); eq(before.nestId, 2, 'DRN-006 nestId');
  const j = await bad('PUT', '/admin/drones/6', 409, { token: admin, body: { model: before.model, nestId: 1, maxPayloadGrams: before.maxPayloadGrams, ratedEnduranceMinutes: before.ratedEnduranceMinutes, remark: before.remark } });
  expectCode(j, 70015, '运行中改 nestId');
  const after = await ok('GET', '/admin/drones/6', { token: admin });
  eq(after.nestId, 2, 'nestId 不应变化'); eq(after.status, 'DELIVERING', '状态不应变化');
  const inUse = await bad('DELETE', '/admin/drones/1', 409, { token: admin });
  assert([70012, 70015].includes(inUse.code), `有历史任务无人机删除 code=${inUse.code}`);
  const n3 = await bad('DELETE', '/admin/nests/3', 409, { token: admin });
  assert([70003, 70005, 70006].includes(n3.code), `停用机巢删除 code=${n3.code}`);
  return '70015 / 70012 / 70003';
});

// ═══════════════════════ 9. 看板/列表/最终一致性 ═══════════════════════
group('9. 看板动态、订单筛选与最终一致性（FR-07）');

await check('TC-51', '看板动态且与 MySQL 直接聚合一致（总单/完成/取消/异常/状态分布/机队/均电/低电），缓存失效即时反映', async () => {
  const d = await ok('GET', '/admin/dashboard/overview', { token: admin });
  const db = sql(`SELECT COUNT(*), SUM(status='COMPLETED'), SUM(status='CANCELLED'), SUM(status='EXCEPTION'), SUM(status='READY'), SUM(status='DELIVERING'), SUM(status='DELIVERED') FROM orders`)[0].map(Number);
  const dbFleet = sql(`SELECT COUNT(*), SUM(status='STANDBY'), ROUND(AVG(battery_percent),1), SUM(battery_percent<30) FROM drone`)[0].map(Number);
  const o = d.overview;
  eq(o.totalOrders, db[0], 'totalOrders vs DB'); eq(o.completedOrders, db[1], 'completedOrders vs DB'); eq(o.cancelledOrders, db[2], 'cancelledOrders vs DB'); eq(o.exceptionOrders, db[3], 'exceptionOrders vs DB');
  // seed 17 + 主链路 1（#18）+ 改价探测 1（#19，已取消）= 19；取消 = seed 2 + 拒单 1 + 起飞前取消 1 + 异常关闭 1 + 改价探测 1 + 恢复后取消(11) 1 = 7
  eq(o.totalOrders, 19, 'totalOrders 应为 seed 17 + 主链路 1 + 改价探测 1');
  eq(o.completedOrders, 7, 'completedOrders'); eq(o.cancelledOrders, 7, 'cancelledOrders'); eq(o.exceptionOrders, 0, 'exceptionOrders');
  eq(d.statusDistribution.reduce((s, x) => s + x.count, 0), o.totalOrders, '状态分布之和');
  const ready = d.statusDistribution.find((x) => x.status === 'READY'); eq(ready ? ready.count : 0, db[4], 'READY 分布');
  const deliv = d.statusDistribution.find((x) => x.status === 'DELIVERING'); eq(deliv ? deliv.count : 0, db[5], 'DELIVERING 分布');
  eq(d.fleetSummary.totalDrones, dbFleet[0], 'totalDrones vs DB'); eq(d.fleetSummary.standbyCount, dbFleet[1], 'standbyCount vs DB');
  near(d.fleetSummary.averageBattery, dbFleet[2], 0.11, 'averageBattery vs DB'); eq(d.fleetSummary.lowBatteryCount, dbFleet[3], 'lowBatteryCount vs DB');
  eq(d.orderTrend.length, 7, 'orderTrend 长度'); eq(d.fleetStatusDistribution.length, 6, 'fleetStatusDistribution 长度');
  eq(d.topMerchants.length, 1, 'topMerchants 仅 1 家有效商家'); eq(d.topMerchants[0].orderCount, db[0] - db[2] - db[3], 'topMerchants 有效单数');
  near(Number(d.topMerchants[0].amount), Number(sql('SELECT ROUND(SUM(total_amount),2) FROM orders WHERE status NOT IN (\'CANCELLED\',\'EXCEPTION\')')[0][0]), 0.011, 'topMerchants 金额');
  assert(typeof d.generatedAt === 'string' && d.generatedAt.length >= 10, 'generatedAt 缺失');
  return `total=${o.totalOrders} done=${o.completedOrders} cancel=${o.cancelledOrders} exception=${o.exceptionOrders}；机队 ${dbFleet.join('/')}`;
});

await check('TC-52', '订单总览筛选/分页/关键词：status=READY 全匹配；keyword=主订单号命中 1；statusGroup=CLOSED 全为 CANCELLED/EXCEPTION；date 过滤结构；分页字段完整', async () => {
  const p = await ok('GET', '/admin/orders?page=1&size=5&status=READY', { token: admin });
  assert(p.page === 1 && p.size === 5 && typeof p.pages === 'number' && p.total >= 3, '分页结构/总数异常');
  assert(p.items.length <= 5 && p.items.every((x) => x.status === 'READY'), 'READY 过滤异常');
  const kw = await ok('GET', `/admin/orders?page=1&size=10&keyword=${encodeURIComponent(state.main.orderNo)}`, { token: admin });
  eq(kw.total, 1, 'keyword 命中'); eq(kw.items[0].id, state.main.id, 'keyword 订单');
  const closed = await ok('GET', '/admin/orders?page=1&size=100&statusGroup=CLOSED', { token: admin });
  assert(closed.items.every((x) => ['CANCELLED', 'EXCEPTION'].includes(x.status)), 'CLOSED 分组含非关闭状态');
  const active = await ok('GET', '/admin/orders?page=1&size=100&statusGroup=ACTIVE', { token: admin });
  assert(active.items.every((x) => !['CANCELLED', 'EXCEPTION', 'COMPLETED'].includes(x.status)), 'ACTIVE 分组含终态');
  const today = new Date().toLocaleDateString('sv-SE', { timeZone: 'Asia/Shanghai' });
  const date = await ok('GET', `/admin/orders?page=1&size=100&dateFrom=${today}&dateTo=${today}`, { token: admin });
  assert(date.items.every((x) => x.createdAt.startsWith(today)), '日期过滤混入其他日期');
  return `READY=${p.total}；CLOSED=${closed.total}；ACTIVE=${active.total}；今日=${date.total}`;
});

await check('TC-53', '调度队列与统计一致：pending 全 READY 且按 readyAt 升序（含 2/5/6）；active 全 ASSIGNED/DELIVERING/DELIVERED 且含 7/8、不含已完成主单；DB 状态一致', async () => {
  const pending = await ok('GET', '/admin/dispatch/pending', { token: admin });
  assert(pending.every((x) => x.status === 'READY'), 'pending 含非 READY');
  assert([2, 5, 6].every((id) => pending.some((x) => x.id === id)), `pending 应含 2/5/6，实际 ${pending.map((x) => x.id)}`);
  assert(pending.every((x) => x.taskId === null), 'pending 订单不应有 task');
  const active = await ok('GET', '/admin/dispatch/active', { token: admin });
  assert(active.every((x) => ['ASSIGNED', 'DELIVERING', 'DELIVERED'].includes(x.status)), 'active 状态异常');
  assert(active.some((x) => x.id === 7) && active.some((x) => x.id === 8), 'active 应含 7/8');
  assert(!active.some((x) => x.id === state.main.id), '已完成主单不应在 active');
  const dbPending = sql("SELECT id FROM orders WHERE status='READY' ORDER BY ready_at ASC, id ASC").map((r) => Number(r[0]));
  eq(pending.map((x) => x.id).sort((a, b) => a - b).join(','), dbPending.sort((a, b) => a - b).join(','), 'pending 与 DB READY 集合');
  const dbActive = sql("SELECT id FROM orders WHERE status IN ('ASSIGNED','DELIVERING','DELIVERED') ORDER BY id").map((r) => Number(r[0]));
  eq(active.map((x) => x.id).sort((a, b) => a - b).join(','), dbActive.sort((a, b) => a - b).join(','), 'active 与 DB 集合');
  return `pending=[${pending.map((x) => x.id)}]；active=[${active.map((x) => x.id)}]`;
});

await check('TC-54', '最终一致性：种子订单 7/8 轨迹与机队未受影响（7: DELIVERING 9 点 / 8: DELIVERED 且 CHARGING 16 点）；无悬挂任务/无人机绑定异常', async () => {
  const t7 = await ok('GET', '/orders/7/tracking', { token: admin });
  eq(t7.orderStatus, 'DELIVERING', 'order7 状态'); eq(t7.drone.status, 'DELIVERING', 'order7 无人机'); eq(t7.traveled.length, 9, 'order7 traveled'); eq(t7.drone.code, 'DRN-006', 'order7 无人机编号');
  const o8 = await ok('GET', '/orders/8', { token: customer1 });
  eq(o8.status, 'DELIVERED', 'order8 状态');
  const t8 = await ok('GET', '/orders/8/tracking', { token: customer1 });
  eq(t8.drone.status, 'CHARGING', 'order8 无人机 CHARGING'); eq(t8.traveled.length, 16, 'order8 traveled=16'); eq(t8.task.status, 'CHARGING', 'order8 task CHARGING');
  const dangling = sql(`SELECT COUNT(*) FROM drone d LEFT JOIN delivery_task t ON d.current_task_id=t.id WHERE d.current_task_id IS NOT NULL AND (t.id IS NULL OR t.status NOT IN ('LOADING','DELIVERING','LANDING','RETURNING','CHARGING'))`)[0][0];
  eq(Number(dangling), 0, '存在悬挂 currentTaskId 的无人机');
  const activeAssign = sql(`SELECT COUNT(*) FROM orders o LEFT JOIN delivery_task t ON t.order_id=o.id AND t.status IN ('LOADING','DELIVERING','LANDING','RETURNING','CHARGING') WHERE o.status IN ('ASSIGNED','DELIVERING','DELIVERED') AND t.id IS NULL`)[0][0];
  eq(Number(activeAssign), 0, '存在无活跃任务的在途订单');
  const badTask = sql(`SELECT COUNT(*) FROM orders o JOIN delivery_task t ON t.order_id=o.id WHERE o.status IN ('CANCELLED','COMPLETED') AND t.status IN ('LOADING','DELIVERING','LANDING','RETURNING','CHARGING')`)[0][0];
  eq(Number(badTask), 0, '终态订单仍有活跃任务');
  return `order7=9 点 / order8=16 点；悬挂=0；终态活跃任务=0`;
});

await check('TC-55', '评价列表：管理端评价总数 4 且可按 rating 过滤；商家评价列表 4 条仅本店；新评价含 tags 数组', async () => {
  const ar = await ok('GET', '/admin/reviews?page=1&size=20', { token: admin });
  eq(ar.total, 4, 'admin reviews total'); assert(ar.items.every((x) => x.merchantId === 1), '评价混入其他商家');
  const r5 = await ok('GET', '/admin/reviews?page=1&size=20&rating=5', { token: admin });
  assert(r5.items.every((x) => x.rating === 5), 'rating 过滤异常'); assert(r5.items.some((x) => x.orderId === state.main.id), '新评价未出现在 rating=5 列表');
  const mr = await ok('GET', '/merchant/reviews?page=1&size=20', { token: merchant1 });
  eq(mr.total, 4, 'merchant reviews total');
  assert(mr.items.some((x) => x.id === ar.items.find((y) => y.orderId === state.main.id)?.id), '商家评价列表缺新评价');
  return `admin=${ar.total} merchant=${mr.total} rating5=${r5.total}`;
});

// ── 汇总输出 ──────────────────────────────────────────────────────────────
const total = results.length;
const passed = results.filter((r) => r.pass).length;
const failed = results.filter((r) => !r.pass);
const elapsedMs = Date.now() - startedAt.getTime();
const summary = {
  script: 'scripts/verify-e2e.mjs',
  startedAt: startedAt.toISOString(),
  finishedAt: new Date().toISOString(),
  apiBase: BASE,
  total, passed, failed: failed.length, elapsedMs,
  results,
};
try {
  mkdirSync(dirname(JSON_OUT), { recursive: true });
  writeFileSync(JSON_OUT, JSON.stringify(summary, null, 2), 'utf8');
  console.log(`\nJSON 摘要：${JSON_OUT}`);
} catch (e) { console.log(`写 JSON 摘要失败（不影响结论）：${e.message}`); }

let cleanupInfo = null;
if (args.has('--cleanup')) {
  resetDb();
  cleanupInfo = await clearRedis();
  console.log(`[cleanup] 已恢复干净 seed 并清 Redis winggo:* → ${JSON.stringify(cleanupInfo)}`);
  const h = await ok('GET', '/health');
  console.log(`[cleanup] health: status=${h.status} database=${h.database} redis=${h.redis}`);
  summary.cleanup = cleanupInfo;
  try { writeFileSync(JSON_OUT, JSON.stringify(summary, null, 2), 'utf8'); } catch { /* ignore */ }
}

console.log('\n════════════════════════════════════════════════════════════');
console.log(`RESULT: ${passed}/${total} checks passed, ${failed.length} failed  (${(elapsedMs / 1000).toFixed(1)}s)`);
if (failed.length) {
  console.log('FAILED CHECKS:');
  for (const f of failed) console.log(` - [${f.tc}] ${f.title}\n     ${f.detail}`);
}
console.log(`API_BASE=${BASE}`);
process.exit(failed.length ? 1 : 0);
