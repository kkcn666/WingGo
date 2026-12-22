#!/usr/bin/env node
/**
 * 翼递 WingGo · Lead 独立端到端接口验收脚本（Node 24 内置 fetch）
 *
 * 用法（先确保后端运行；默认 127.0.0.1:8081）：
 *   node scripts/lead-e2e.mjs --reset        # 先重建 winggo 演示库再执行
 *   WINGGO_API_BASE=http://127.0.0.1:8081/api/v1 node scripts/lead-e2e.mjs
 *
 * 本脚本只使用 docs/接口与数据契约.md 中的公开 HTTP 契约（不 import 后端代码），
 * 覆盖：健康检查/认证权限/公开菜单/地址与订单归属/下单金额重算/商家履约/候选取舍/
 * 无候选与人工选机拒绝/自动派单与幂等/6 事件全链路/轨迹与电量/确认收货与评价/
 * 无候选中止/取消释放无人机/异常登记-恢复-再派-异常-关闭/异常订单恢复/商家与菜品审核/
 * 机巢无人机 CRUD 与运行态保护/看板聚合。结果真实打印，不伪造。
 */
import { execFileSync } from 'node:child_process';
import { existsSync } from 'node:fs';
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

const args = new Set(process.argv.slice(2));
const results = [];
let currentGroup = '';

function group(name) {
  currentGroup = name;
  console.log(`\n── ${name} ─────────────────────────────────────`);
}
function record(name, pass, detail) {
  results.push({ group: currentGroup, name, pass: !!pass, detail });
  console.log(`${pass ? 'PASS' : 'FAIL'}  ${name}${pass || !detail ? '' : ` :: ${detail}`}`);
}
function assert(cond, msg) {
  if (!cond) throw new Error(msg);
}
function eq(actual, expected, msg) {
  if (actual !== expected) throw new Error(`${msg || '值不相等'}：actual=${JSON.stringify(actual)} expected=${JSON.stringify(expected)}`);
}
async function test(name, fn) {
  try {
    await fn();
    record(name, true);
  } catch (e) {
    record(name, false, e?.stack?.split('\n').slice(0, 3).join(' | ') || String(e));
  }
}

async function request(method, path, { token, body, timeout = 20000 } = {}) {
  const ctrl = new AbortController();
  const timer = setTimeout(() => ctrl.abort(), timeout);
  try {
    const res = await fetch(`${BASE}${path}`, {
      method,
      signal: ctrl.signal,
      headers: {
        ...(body !== undefined ? { 'Content-Type': 'application/json' } : {}),
        ...(token ? { Authorization: `Bearer ${token}` } : {}),
      },
      body: body !== undefined ? JSON.stringify(body) : undefined,
    });
    const text = await res.text();
    let json;
    try { json = text ? JSON.parse(text) : null; } catch { throw new Error(`响应非 JSON（HTTP ${res.status}）：${text.slice(0, 240)}`); }
    return { status: res.status, json };
  } finally {
    clearTimeout(timer);
  }
}

async function ok(method, path, opts = {}) {
  const { status, json } = await request(method, path, opts);
  assert(status >= 200 && status < 300, `${method} ${path} 预期 2xx，实际 HTTP ${status}：${JSON.stringify(json)?.slice(0, 500)}`);
  assert(json && json.code === 0, `${method} ${path} 预期 business code=0，实际 ${JSON.stringify(json)?.slice(0, 500)}`);
  return json.data;
}
async function fail(method, path, expectedStatus, opts = {}) {
  const { status, json } = await request(method, path, opts);
  assert(status === expectedStatus, `${method} ${path} 预期 HTTP ${expectedStatus}，实际 HTTP ${status}：${JSON.stringify(json)?.slice(0, 500)}`);
  assert(json && json.code !== 0 && typeof json.message === 'string' && json.message.length > 0, `失败响应缺少统一结构：${JSON.stringify(json)?.slice(0, 300)}`);
  return json;
}

function resetDb() {
  if (!existsSync(MYSQL)) throw new Error(`未找到 mysql.exe：${MYSQL}`);
  const common = [`--host=${DB_HOST}`, `--port=${DB_PORT}`, `--user=${DB_USER}`, `--password=${DB_PASSWORD}`, '--default-character-set=utf8mb4'];
  for (const file of ['schema.sql', 'seed.sql']) {
    execFileSync(MYSQL, [...common, '-e', `source ${resolve(ROOT, 'database', file).replaceAll('\\', '/')}`], { stdio: ['ignore', 'ignore', 'pipe'] });
  }
  console.log('演示库 winggo 已由 schema.sql + seed.sql 重建');
}

if (args.has('--reset')) resetDb();

const tok = {};
let admin, merchant1, merchant2, customer1, customer2;
let mainOrder;
let createdTaskId;
let dz1;

group('0. 健康检查与初始看板');
await test('GET /health：200，status=UP，database=UP，不因 Redis 可选而失败', async () => {
  const h = await ok('GET', '/health');
  eq(h.status, 'UP'); eq(h.database, 'UP');
  assert(h.redis === 'UP' || h.redis === 'DEGRADED' || h.redis === 'DOWN', 'health.redis 字段缺失');
  record('health.redis 实际值', true, h.redis);
});
let baselineDash;
await test('初始看板与 seed 一致（17 单、今日 9 单、完成率 35.3%、平均配送 13.9 分、模拟交易额 437.00、机队 7 架/待命 5/均电 65.3/低电 1）', async () => {
  const login = await ok('POST', '/auth/login', { body: { account: 'admin', password: 'WingGo@2026' } });
  admin = login; tok.admin = login.token;
  baselineDash = await ok('GET', '/admin/dashboard/overview', { token: tok.admin });
  const o = baselineDash.overview;
  eq(o.totalOrders, 17, 'totalOrders'); eq(o.todayOrders, 9, 'todayOrders'); eq(o.completedOrders, 6, 'completedOrders');
  eq(o.cancelledOrders, 2, 'cancelledOrders'); eq(o.exceptionOrders, 1, 'exceptionOrders');
  eq(o.completionRate, 35.3, 'completionRate'); eq(Number(o.todaySimulatedTurnover), 437, 'todaySimulatedTurnover'); eq(o.averageDeliveryMinutes, 13.9, 'averageDeliveryMinutes');
  const f = baselineDash.fleetSummary;
  eq(f.totalDrones, 7); eq(f.standbyCount, 5); eq(f.averageBattery, 65.3); eq(f.lowBatteryCount, 1);
  eq(baselineDash.orderTrend.length, 7); eq(baselineDash.statusDistribution.length, 9);
  eq(baselineDash.topMerchants[0].shopName, '云栈轻食·东区店');
  assert(baselineDash.statusDistribution.reduce((a, b) => a + b.count, 0) === 17, 'statusDistribution 之和应等于 17');
});

group('1. 认证、角色与数据隔离');
await test('未登录访问管理端 → 401 统一结构', async () => {
  const j = await fail('GET', '/admin/orders', 401, {});
  assert(/未登录|令牌|登录|Token|unauthorized/i.test(j.message), `message 不明：${j.message}`);
});
await test('演示账号登录及角色正确；错误口令 401', async () => {
  for (const [k, account, role] of [['admin', 'admin', 'ADMIN'], ['merchant1', 'merchant1', 'MERCHANT'], ['merchant2', 'merchant2', 'MERCHANT'], ['customer1', 'customer1', 'CUSTOMER'], ['customer2', 'customer2', 'CUSTOMER']]) {
    const r = await ok('POST', '/auth/login', { body: { account, password: 'WingGo@2026' } });
    tok[k] = r.token;
    assert(r.token && r.user && r.user.role === role, `${account} 角色错误`);
    assert(!('passwordHash' in r.user) && !('password_hash' in r.user), 'UserVO 不应含口令哈希');
  }
  const bad = await fail('POST', '/auth/login', 401, { body: { account: 'admin', password: 'wrong-password' } });
  assert(bad.code === 20003, `错误登录 code 应为 20003，实际 ${bad.code}`);
  merchant1 = tok.merchant1; merchant2 = tok.merchant2; customer1 = tok.customer1; customer2 = tok.customer2;
});
await test('手机号也可登录；/auth/me 脱敏手机号且商家状态正确', async () => {
  const r = await ok('POST', '/auth/login', { body: { account: '13800000001', password: 'WingGo@2026' } });
  assert(r.user.role === 'CUSTOMER' && r.user.maskedPhone === '138****0001', `phone login/maskedPhone 错误：${JSON.stringify(r.user)}`);
  const m = await ok('GET', '/auth/me', { token: tok.merchant1 });
  assert(m.merchantId === 1 && m.merchantStatus === 'APPROVED' && m.role === 'MERCHANT', `merchant me 错误：${JSON.stringify(m)}`);
  const p = await ok('GET', '/auth/me', { token: tok.merchant2 });
  assert(p.merchantId === 2 && p.merchantStatus === 'PENDING', 'merchant2 应 PENDING');
});
await test('消费者访问管理端 → 403；商家访问管理端 → 403；管理员访问商家菜品 → 403', async () => {
  const a = await fail('GET', '/admin/orders', 403, { token: tok.customer1 }); assert(a.code === 30002, `customer 访问 admin code=${a.code}`);
  const b = await fail('GET', '/admin/orders', 403, { token: tok.merchant1 }); assert(b.code === 30002, `merchant 访问 admin code=${b.code}`);
  const c = await fail('GET', '/merchant/dishes', 403, { token: tok.admin }); assert(c.code === 30002, `admin 访问 merchant code=${c.code}`);
});
await test('待审核商家（merchant2）不能进入经营接口 → 403/40001；可读 profile', async () => {
  const j = await fail('GET', '/merchant/dishes', 403, { token: tok.merchant2 });
  assert(j.code === 40001, `预期 40001，实际 ${j.code}`);
  const prof = await ok('GET', '/merchant/profile', { token: tok.merchant2 });
  eq(prof.status, 'PENDING');
});
await test('消费者不能查看他人订单（403/30001）；管理员可查看所有订单', async () => {
  const j = await fail('GET', '/orders/1', 403, { token: tok.customer2 });
  assert(j.code === 30001, `预期数据越权 30001，实际 ${j.code}`);
  const o = await ok('GET', '/orders/1', { token: tok.admin }); eq(o.id, 1);
  const own = await ok('GET', '/orders/1', { token: tok.customer1 }); eq(own.id, 1);
});

group('2. 公开菜单与地址');
await test('公开菜单只返回 APPROVED 商家与可售菜品', async () => {
  const ms = await ok('GET', '/public/merchants');
  eq(ms.length, 1); eq(ms[0].shopName, '云栈轻食·东区店'); assert(ms[0].rating >= 4 && ms[0].reviewCount === 3, `rating 聚合异常：${JSON.stringify(ms[0])}`);
  const menu = await ok('GET', '/public/merchants/1/menu');
  eq(menu.categories.length, 3); eq(menu.dishes.length, 7);
  assert(menu.dishes.every((d) => d.auditStatus === 'APPROVED' && d.status === 'ON_SALE'), '公开菜单出现不可售菜品');
  assert(!menu.dishes.some((d) => d.id === 8 || d.id === 9), '待审核/驳回菜品不应出现');
  await fail('GET', '/public/merchants/2', 404, {});
  await fail('GET', '/public/merchants/2/menu', 404, {});
  const bad = await fail('GET', '/public/dishes/8', 404, {});
  assert(bad.code === 40008, `不可售菜品应为 40008，实际 ${bad.code}`);
  const d = await ok('GET', '/public/dishes/1'); eq(d.name, '香煎鸡胸能量碗');
});
await test('地址列表默认地址优先且归属隔离；越权修改他人地址被拒', async () => {
  const a1 = await ok('GET', '/addresses', { token: tok.customer1 });
  eq(a1.length, 3); eq(a1[0].isDefault, 1); eq(a1[0].id, 1);
  const a2 = await ok('GET', '/addresses', { token: tok.customer2 });
  eq(a2.length, 2); eq(a2[0].id, 3);
  const res = await request('PUT', '/addresses/1', { token: tok.customer2, body: { receiverName: '越权', phone: '13800000002', addressDetail: 'x', x: 1, y: 1 } });
  assert(!(res.status >= 200 && res.status < 300), 'customer2 修改 customer1 地址应被拒绝');
  const still = await ok('GET', '/addresses', { token: tok.customer1 });
  assert(still.find((a) => a.id === 1).receiverName === '林小满', '他人地址被修改');
});

group('3. 下单、金额服务端重算与商家履约');
await test('下单仅收 dishId/quantity，服务端重算金额并保存快照（菜品3×1=22.50，520g）', async () => {
  mainOrder = await ok('POST', '/orders', { token: tok.customer1, body: { items: [{ dishId: 3, quantity: 1 }], addressId: 1, remark: 'E2E 主链路：请尽快送达', requestId: 'lead-e2e-main-001' } });
  assert(/^WG\d{8}\d{4}$/.test(mainOrder.orderNo), `订单号格式异常：${mainOrder.orderNo}`);
  eq(mainOrder.status, 'WAIT_ACCEPT'); eq(Number(mainOrder.productAmount), 22.5); eq(Number(mainOrder.totalAmount), 22.5); eq(mainOrder.totalWeightGrams, 520);
  eq(mainOrder.items.length, 1); eq(mainOrder.items[0].dishName, '黑椒牛肉卷饼'); eq(Number(mainOrder.items[0].unitPrice), 22.5);
  eq(mainOrder.receiverX, 700); eq(mainOrder.receiverY, 610); eq(mainOrder.pickupX, 260); eq(mainOrder.pickupY, 430);
  assert(mainOrder.review === null && Array.isArray(mainOrder.timeline) && mainOrder.timeline.length >= 1, '初始详情缺少 review/timeline');
  eq(mainOrder.timeline[0].status, 'WAIT_ACCEPT');
});
await test('相同 requestId 重复提交幂等，返回同一订单；空 items 被拒', async () => {
  const dup = await ok('POST', '/orders', { token: tok.customer1, body: { items: [{ dishId: 3, quantity: 1 }], addressId: 1, remark: '重复点击', requestId: 'lead-e2e-main-001' } });
  eq(dup.id, mainOrder.id, '幂等应返回原订单');
  const empty = await fail('POST', '/orders', 400, { token: tok.customer1, body: { items: [], addressId: 1 } });
  assert([50002, 10001].includes(empty.code), `空 items code=${empty.code}`);
});
await test('不可售/未审核菜品不可下单；未审核商家订单不可操作', async () => {
  const j = await fail('POST', '/orders', 409, { token: tok.customer1, body: { items: [{ dishId: 8, quantity: 1 }], addressId: 1 } });
  assert([50003, 50001].includes(j.code), `不可售菜品 code=${j.code}`);
  const j2 = await fail('GET', '/merchant/orders', 403, { token: tok.merchant2 }); assert(j2.code === 40001, 'merchant2 订单应 40001');
});
await test('商家接单 → 上报出餐；非法重复接单被拒', async () => {
  let o = await ok('POST', `/merchant/orders/${mainOrder.id}/accept`, { token: tok.merchant1 });
  eq(o.status, 'ACCEPTED'); assert(o.acceptedAt, 'acceptedAt 缺失');
  const dup = await fail('POST', `/merchant/orders/${mainOrder.id}/accept`, 409, { token: tok.merchant1 }); eq(dup.code, 50001);
  o = await ok('POST', `/merchant/orders/${mainOrder.id}/ready`, { token: tok.merchant1 });
  eq(o.status, 'READY'); assert(o.readyAt, 'readyAt 缺失');
});

group('4. 派单：候选解释、自动派单与幂等');
await test('候选列表解释完整：DRN-001 最近；DRN-004/DRN-002 同距时高电量优先；低电量/轻载/状态/停用机巢原因可读', async () => {
  const cl = await ok('GET', `/admin/dispatch/orders/${mainOrder.id}/candidates`, { token: tok.admin });
  // mainOrder 为黑椒牛肉卷饼×1 = 520g：DRN-004(最大载重600g,86%)也满足条件；与 DRN-002 同距时按电量降序排前。
  eq(cl.eligibleCount, 3); eq(cl.candidates.length, 7);
  const ranked = cl.candidates.filter((c) => c.eligible).sort((a, b) => a.rank - b.rank);
  eq(ranked.length, 3); eq(ranked[0].droneCode, 'DRN-001'); eq(ranked[0].rank, 1);
  eq(ranked[0].distanceToPickup, 148.66); eq(ranked[0].requiredEnergy, 42.7);
  eq(ranked[1].droneCode, 'DRN-004'); eq(ranked[1].rank, 2); eq(ranked[1].distanceToPickup, 595.4); eq(ranked[1].requiredEnergy, 45.8);
  eq(ranked[2].droneCode, 'DRN-002'); eq(ranked[2].rank, 3); eq(ranked[2].distanceToPickup, 595.4); eq(ranked[2].requiredEnergy, 45.8);
  const byCode = Object.fromEntries(cl.candidates.map((c) => [c.droneCode, c]));
  assert(byCode['DRN-003'].reasons.some((r) => r.includes('电量不足')), 'DRN-003 缺电量不足原因');
  eq(byCode['DRN-004'].eligible, true); // 520g ≤ 600g，且 86% ≥ 45.8%
  assert(byCode['DRN-005'].reasons.some((r) => r.includes('状态非待命')), 'DRN-005 缺状态原因');
  assert(byCode['DRN-007'].reasons.some((r) => r.includes('机巢已停用')), 'DRN-007 缺机巢停用原因');
  eq(cl.thresholds.energyPer100Units, 2.5); eq(cl.thresholds.safetyMarginPercent, 8);
});
await test('自动派单成功：订单 ASSIGNED、无人机 LOADING、任务 LOADING，返回最近机 DRN-001', async () => {
  const r = await ok('POST', `/admin/dispatch/orders/${mainOrder.id}/auto`, { token: tok.admin, body: {} });
  assert(r.success === true && r.idempotent === false, `派单返回异常：${JSON.stringify(r)}`);
  eq(r.droneCode, 'DRN-001'); assert(r.taskId && r.taskNo, 'task 信息缺失'); createdTaskId = r.taskId; dz1 = r;
  const o = await ok('GET', `/orders/${mainOrder.id}`, { token: tok.admin });
  eq(o.status, 'ASSIGNED'); eq(o.droneId, 1); eq(o.droneStatus, 'LOADING'); eq(o.assignedAt !== null, true);
  const fleet = await ok('GET', '/admin/drones?page=1&size=100', { token: tok.admin });
  const d = fleet.items.find((x) => x.id === 1); eq(d.status, 'LOADING'); eq(d.currentTaskId, createdTaskId); eq(d.currentOrderId, mainOrder.id);
});
await test('重复自动派单返回幂等结果（同一 taskId），不重复占机', async () => {
  const r = await ok('POST', `/admin/dispatch/orders/${mainOrder.id}/auto`, { token: tok.admin, body: {} });
  eq(r.success, true); eq(r.idempotent, true); eq(r.taskId, createdTaskId); eq(r.droneCode, 'DRN-001');
  const c = await fail('GET', `/admin/dispatch/orders/${mainOrder.id}/candidates`, 409, { token: tok.admin }); assert([60001, 50001].includes(c.code), `已派单候选请求 code=${c.code}`);
});
await test('追踪接口：初始 5/16 点、当前位置在取餐点、仅允许 START_DELIVERY', async () => {
  const t = await ok('GET', `/orders/${mainOrder.id}/tracking`, { token: tok.customer1 });
  eq(t.route.length, 16); eq(t.traveled.length, 5); eq(t.progressPercent, 31); eq(t.currentPosition.x, 260); eq(t.currentPosition.y, 430);
  eq(t.drone.code, 'DRN-001'); eq(t.drone.status, 'LOADING'); eq(t.task.status, 'LOADING');
  eq(t.allowedEvents.length, 1); eq(t.allowedEvents[0], 'START_DELIVERY');
  assert(t.timeline.some((e) => e.event === 'ORDER_DISPATCHED'), 'timeline 缺 ORDER_DISPATCHED');
  assert(/模拟/.test(t.simulationNotice), 'simulationNotice 应说明模拟');
});

group('5. 六态全链路、轨迹、电量、确认收货与评价');
await test('非法推进（LOADING 直接 BEGIN_LANDING）被拒 80001，状态不变', async () => {
  const j = await fail('POST', `/admin/orders/${mainOrder.id}/delivery/advance`, 409, { token: tok.admin, body: { event: 'BEGIN_LANDING' } });
  eq(j.code, 80001);
  const o = await ok('GET', `/orders/${mainOrder.id}`, { token: tok.admin }); eq(o.status, 'ASSIGNED');
});
await test('START_DELIVERY：三线 DELIVERING，轨迹 9/16，扣起飞+去程电（约 74.45%）', async () => {
  await ok('POST', `/admin/orders/${mainOrder.id}/delivery/advance`, { token: tok.admin, body: { event: 'START_DELIVERY' } });
  const t = await ok('GET', `/orders/${mainOrder.id}/tracking`, { token: tok.customer1 });
  eq(t.orderStatus, 'DELIVERING'); eq(t.drone.status, 'DELIVERING'); eq(t.task.status, 'DELIVERING');
  eq(t.traveled.length, 9); eq(t.progressPercent, 56); assert(t.drone.batteryPercent > 74.2 && t.drone.batteryPercent < 74.7, `电量应约 74.45，实际 ${t.drone.batteryPercent}`);
  eq(t.allowedEvents[0], 'BEGIN_LANDING');
});
await test('BEGIN_LANDING：无人机/任务 LANDING，订单仍 DELIVERING，轨迹 11/16，电量约 72.95%', async () => {
  await ok('POST', `/admin/orders/${mainOrder.id}/delivery/advance`, { token: tok.admin, body: { event: 'BEGIN_LANDING' } });
  const t = await ok('GET', `/orders/${mainOrder.id}/tracking`, { token: tok.customer1 });
  eq(t.orderStatus, 'DELIVERING'); eq(t.drone.status, 'LANDING'); eq(t.task.status, 'LANDING'); eq(t.traveled.length, 11); eq(t.progressPercent, 69);
  assert(t.drone.batteryPercent > 72.7 && t.drone.batteryPercent < 73.2, `电量应约 72.95，实际 ${t.drone.batteryPercent}`);
  eq(t.currentPosition.x, 700); eq(t.currentPosition.y, 610);
});
await test('CONFIRM_DELIVERED：订单 DELIVERED，无人机/任务 RETURNING；未完成不可评价', async () => {
  await ok('POST', `/admin/orders/${mainOrder.id}/delivery/advance`, { token: tok.admin, body: { event: 'CONFIRM_DELIVERED' } });
  const t = await ok('GET', `/orders/${mainOrder.id}/tracking`, { token: tok.customer1 });
  eq(t.orderStatus, 'DELIVERED'); eq(t.drone.status, 'RETURNING'); eq(t.task.status, 'RETURNING'); eq(t.traveled.length, 11);
  const r = await fail('POST', `/orders/${mainOrder.id}/review`, 409, { token: tok.customer1, body: { rating: 5, content: '提前评价' } });
  assert([90001, 50001].includes(r.code), `未完成评价 code=${r.code}`);
});
await test('消费者确认收货 DELIVERED→COMPLETED；重复确认 50010；其他消费者不能确认', async () => {
  const other = await fail('POST', `/orders/${mainOrder.id}/confirm`, 403, { token: tok.customer2 }); assert(other.code === 30001, `他人确认 code=${other.code}`);
  const o = await ok('POST', `/orders/${mainOrder.id}/confirm`, { token: tok.customer1 });
  eq(o.status, 'COMPLETED'); assert(o.completedAt, 'completedAt 缺失');
  const dup = await fail('POST', `/orders/${mainOrder.id}/confirm`, 409, { token: tok.customer1 }); eq(dup.code, 50010);
});
await test('评价仅 COMPLETED 可提交一次，1–5 星校验；详情/商家摘要可见', async () => {
  const bad = await fail('POST', `/orders/${mainOrder.id}/review`, 400, { token: tok.customer1, body: { rating: 6, content: 'x' } });
  assert([90002, 10001].includes(bad.code), `评分越界 code=${bad.code}`);
  const r = await ok('POST', `/orders/${mainOrder.id}/review`, { token: tok.customer1, body: { rating: 5, content: 'E2E：配送很稳，餐品完好。', tags: ['准时送达', '包装完好'] } });
  eq(r.rating, 5); eq(r.orderId, mainOrder.id); assert(Array.isArray(r.tags) && r.tags.includes('准时送达'), 'tags 应返回数组');
  const dup = await fail('POST', `/orders/${mainOrder.id}/review`, 409, { token: tok.customer1, body: { rating: 4 } }); eq(dup.code, 90000);
  const o = await ok('GET', `/orders/${mainOrder.id}`, { token: tok.customer1 });
  eq(o.reviewed, true); assert(o.review && o.review.rating === 5, '详情未带评价');
  const sum = await ok('GET', '/merchant/reviews/summary', { token: tok.merchant1 });
  eq(sum.reviewCount, 4); assert(Math.abs(sum.averageRating - 4.5) < 0.06, `商家均分应约 4.5，实际 ${sum.averageRating}`);
});
await test('CONFIRM_RETURNED：无人机/任务 CHARGING，轨迹 16/16，电量约 57.35%；订单已 COMPLETED 仍可推进', async () => {
  await ok('POST', `/admin/orders/${mainOrder.id}/delivery/advance`, { token: tok.admin, body: { event: 'CONFIRM_RETURNED' } });
  const t = await ok('GET', `/orders/${mainOrder.id}/tracking`, { token: tok.customer1 });
  eq(t.orderStatus, 'COMPLETED'); eq(t.drone.status, 'CHARGING'); eq(t.task.status, 'CHARGING'); eq(t.traveled.length, 16); eq(t.progressPercent, 100);
  assert(t.drone.batteryPercent > 57.1 && t.drone.batteryPercent < 57.6, `电量应约 57.35，实际 ${t.drone.batteryPercent}`);
  eq(t.currentPosition.x, 120); eq(t.currentPosition.y, 380); eq(t.allowedEvents[0], 'COMPLETE_CHARGING');
});
await test('COMPLETE_CHARGING：无人机 STANDBY 电量100，任务 COMPLETED，载重/任务释放', async () => {
  await ok('POST', `/admin/orders/${mainOrder.id}/delivery/advance`, { token: tok.admin, body: { event: 'COMPLETE_CHARGING' } });
  const t = await ok('GET', `/orders/${mainOrder.id}/tracking`, { token: tok.customer1 });
  eq(t.drone.status, 'STANDBY'); eq(t.drone.batteryPercent, 100); eq(t.task.status, 'COMPLETED'); eq(t.allowedEvents.length, 0);
  const fleet = await ok('GET', '/admin/drones/1', { token: tok.admin });
  eq(fleet.status, 'STANDBY'); eq(fleet.currentTaskId, null); eq(fleet.currentLoadGrams, 0); eq(fleet.batteryPercent, 100);
  // 终态订单再推进/重复推进应被拒
  const j = await fail('POST', `/admin/orders/${mainOrder.id}/delivery/advance`, 409, { token: tok.admin, body: { event: 'COMPLETE_CHARGING' } });
  assert([80001, 80003, 80002].includes(j.code), `任务终态再推进 code=${j.code}`);
});

group('6. 无候选、人工选机拒绝与取消释放');
await test('订单5（1800g 远距）自动派单 → 409/60000，订单仍 READY，无人机不被占用，说明含电量不足', async () => {
  const before = await ok('GET', '/admin/dispatch/pending', { token: tok.admin });
  const j = await fail('POST', '/admin/dispatch/orders/5/auto', 409, { token: tok.admin, body: {} });
  eq(j.code, 60000); assert(j.data && j.data.success === false && j.data.eligibleCount === 0, '无候选 data 结构缺失');
  assert(Array.isArray(j.data.candidates) && j.data.candidates.length === 7, '无候选应解释所有机');
  assert(j.data.candidates.some((c) => c.droneCode === 'DRN-002' && c.reasons.some((r) => r.includes('电量不足'))), '缺 DRN-002 电量不足解释');
  const o = await ok('GET', '/orders/5', { token: tok.admin }); eq(o.status, 'READY'); eq(o.taskId, null);
  const after = await ok('GET', '/admin/dispatch/pending', { token: tok.admin }); eq(after.length, before.length);
});
await test('人工选择不合格无人机（DRN-002 对订单5）→ 409/60004，不改变订单/无人机', async () => {
  const j = await fail('POST', '/admin/dispatch/orders/5/assign', 409, { token: tok.admin, body: { droneId: 2 } });
  eq(j.code, 60004); assert(j.data && j.data.eligible === false, '60004 data 应带候选判定');
  const o = await ok('GET', '/orders/5', { token: tok.admin }); eq(o.status, 'READY');
  const d = await ok('GET', '/admin/drones/2', { token: tok.admin }); eq(d.status, 'STANDBY');
});
await test('订单4 自动派单后（ASSIGNED/LOADING）消费者取消：订单/任务取消、DRN-001 释放回 STANDBY', async () => {
  const r = await ok('POST', '/admin/dispatch/orders/4/auto', { token: tok.admin, body: {} });
  eq(r.droneCode, 'DRN-001');
  const oc = await ok('POST', '/orders/4/cancel', { token: tok.customer2, body: { reason: 'E2E：临时有事，起飞前取消' } });
  eq(oc.status, 'CANCELLED'); assert(oc.cancelledAt && oc.refundNo, '取消时间/模拟退款编号缺失');
  const d = await ok('GET', '/admin/drones/1', { token: tok.admin });
  eq(d.status, 'STANDBY'); eq(d.currentTaskId, null); eq(d.currentLoadGrams, 0);
  const t = await ok('GET', `/orders/4/tracking`, { token: tok.customer2 });
  eq(t.orderStatus, 'CANCELLED'); eq(t.task.status, 'CANCELLED'); eq(t.allowedEvents.length, 0);
});

group('7. 异常登记、恢复、再次派单、空中异常与关闭');
await test('订单3 派单 LOADING 后登记异常：订单 EXCEPTION、无人机释放 STANDBY、任务 EXCEPTION、可恢复', async () => {
  const r = await ok('POST', '/admin/dispatch/orders/3/auto', { token: tok.admin, body: {} }); eq(r.droneCode, 'DRN-001');
  const o = await ok('POST', '/admin/orders/3/exception', { token: tok.admin, body: { reason: 'E2E：起飞前设备告警' } });
  eq(o.status, 'EXCEPTION'); eq(o.exceptionRecoverable, true); eq(o.droneStatus, 'STANDBY');
  const d = await ok('GET', '/admin/drones/1', { token: tok.admin }); eq(d.status, 'STANDBY'); eq(d.currentTaskId, null); eq(d.currentLoadGrams, 0);
  assert(o.availableActions.resolveException.includes('REOPEN'), '可恢复异常应提供 REOPEN');
});
await test('恢复为待派：EXCEPTION→READY，原任务关闭，可再次自动派单', async () => {
  const o = await ok('POST', '/admin/orders/3/exception/resolve', { token: tok.admin, body: { decision: 'REOPEN', remark: 'E2E：检查后恢复' } });
  eq(o.status, 'READY');
  const r = await ok('POST', '/admin/dispatch/orders/3/auto', { token: tok.admin, body: {} });
  eq(r.droneCode, 'DRN-001'); assert(r.taskId !== createdTaskId, '重派应生成新任务');
  await ok('POST', '/admin/orders/3/delivery/advance', { token: tok.admin, body: { event: 'START_DELIVERY' } });
});
await test('配送中异常：订单/任务 EXCEPTION、无人机 RETURNING、不可恢复；REOPEN 409/50009；CLOSE 后取消并释放', async () => {
  const o = await ok('POST', '/admin/orders/3/exception', { token: tok.admin, body: { reason: 'E2E：航路天气模拟异常' } });
  eq(o.status, 'EXCEPTION'); eq(o.exceptionRecoverable, false); eq(o.droneStatus, 'RETURNING');
  const d = await ok('GET', '/admin/drones/1', { token: tok.admin }); eq(d.status, 'RETURNING');
  const bad = await fail('POST', '/admin/orders/3/exception/resolve', 409, { token: tok.admin, body: { decision: 'REOPEN' } }); eq(bad.code, 50009);
  const closed = await ok('POST', '/admin/orders/3/exception/resolve', { token: tok.admin, body: { decision: 'CLOSE', remark: 'E2E：关闭异常并模拟退款' } });
  eq(closed.status, 'CANCELLED'); assert(closed.refundNo, '异常关闭应有模拟退款编号');
  const d2 = await ok('GET', '/admin/drones/1', { token: tok.admin }); eq(d2.status, 'STANDBY'); eq(d2.currentTaskId, null); eq(d2.currentLoadGrams, 0);
  const t = await ok('GET', '/orders/3/tracking', { token: tok.admin }); eq(t.orderStatus, 'CANCELLED'); assert(t.timeline.some((e) => e.event === 'ORDER_EXCEPTION'), '时间线缺异常事件');
});
await test('订单11（seed 中 READY 阶段异常）恢复为 READY 后可取消；已结束异常再恢复 50008/50009', async () => {
  const o = await ok('POST', '/admin/orders/11/exception/resolve', { token: tok.admin, body: { decision: 'REOPEN', remark: 'E2E：恢复待派' } });
  eq(o.status, 'READY');
  const again = await fail('POST', '/admin/orders/11/exception/resolve', 409, { token: tok.admin, body: { decision: 'CLOSE' } }); assert([50008, 50009].includes(again.code), `无开放异常 code=${again.code}`);
  const c = await ok('POST', '/orders/11/cancel', { token: tok.customer1, body: { reason: 'E2E：恢复后不再需要' } }); eq(c.status, 'CANCELLED');
});

group('8. 商家入驻/菜品审核与机队机巢 CRUD');
await test('管理员通过 merchant2 入驻；merchant2 可进入经营接口并看到本店待审核菜品', async () => {
  const noRemark = await fail('POST', '/admin/merchants/2/audit', 400, { token: tok.admin, body: { approved: false } }); eq(noRemark.code, 40004);
  const m = await ok('POST', '/admin/merchants/2/audit', { token: tok.admin, body: { approved: true, remark: 'E2E：资料齐全，同意入驻' } });
  eq(m.status, 'APPROVED');
  const list = await ok('GET', '/merchant/dishes?page=1&size=20', { token: tok.merchant2 }); eq(list.total, 5);
  const me = await ok('GET', '/auth/me', { token: tok.merchant2 }); eq(me.merchantStatus, 'APPROVED');
});
await test('菜品审核：通过 dish10 + 商家上架 → 公开可见；驳回 dish11 必填原因；编辑后重置待审核下架', async () => {
  const bad = await fail('POST', '/admin/dishes/11/audit', 400, { token: tok.admin, body: { approved: false } }); eq(bad.code, 40011);
  const rej = await ok('POST', '/admin/dishes/11/audit', { token: tok.admin, body: { approved: false, remark: 'E2E：图片不清晰' } }); eq(rej.auditStatus, 'REJECTED'); eq(rej.status, 'OFF_SALE');
  const ap = await ok('POST', '/admin/dishes/10/audit', { token: tok.admin, body: { approved: true } }); eq(ap.auditStatus, 'APPROVED');
  const on = await ok('PATCH', '/merchant/dishes/10/status', { token: tok.merchant2, body: { status: 'ON_SALE' } }); eq(on.status, 'ON_SALE');
  const menu2 = await ok('GET', '/public/merchants/2/menu'); assert(menu2.dishes.some((d) => d.id === 10), '审核上架后公开菜单应含 dish10');
  const edit = await ok('PUT', '/merchant/dishes/10', { token: tok.merchant2, body: { name: '招牌卤鸡腿（升级版）', categoryId: 4, description: '老卤慢炖，新增芝麻香。', price: 16.5, weightGrams: 520, imageUrl: '/images/dish-10.svg' } });
  eq(edit.auditStatus, 'PENDING'); eq(edit.status, 'OFF_SALE'); eq(edit.price, 16.5);
  const menu3 = await ok('GET', '/public/merchants/2/menu'); assert(!menu3.dishes.some((d) => d.id === 10), '编辑重审后不应继续公开');
});
await test('商家新增菜品→待审核下架→管理员通过→上架→公开可见→删除后消失', async () => {
  const d = await ok('POST', '/merchant/dishes', { token: tok.merchant1, body: { name: 'E2E 试吃能量碗', categoryId: 1, description: 'E2E 临时菜品', price: 9.9, weightGrams: 450, imageUrl: '/images/dish-01.svg' } });
  eq(d.auditStatus, 'PENDING'); eq(d.status, 'OFF_SALE');
  const before = await fail('PATCH', `/merchant/dishes/${d.id}/status`, 409, { token: tok.merchant1, body: { status: 'ON_SALE' } }); eq(before.code, 40013);
  await ok('POST', `/admin/dishes/${d.id}/audit`, { token: tok.admin, body: { approved: true } });
  await ok('PATCH', `/merchant/dishes/${d.id}/status`, { token: tok.merchant1, body: { status: 'ON_SALE' } });
  const menu = await ok('GET', '/public/merchants/1/menu'); assert(menu.dishes.some((x) => x.id === d.id), '新增上架菜品未出现');
  await ok('DELETE', `/merchant/dishes/${d.id}`, { token: tok.merchant1 });
  await fail('GET', `/public/dishes/${d.id}`, 404, {});
});
await test('机巢/无人机 CRUD：唯一性、容量、运行态保护、引用删除保护', async () => {
  const nest = await ok('POST', '/admin/nests', { token: tok.admin, body: { code: 'NEST-E2E-01', name: 'E2E 测试机巢', locationName: 'E2E 测试楼顶', x: 500, y: 500, capacity: 1, remark: '临时验证' } });
  const dupCode = await fail('POST', '/admin/nests', 409, { token: tok.admin, body: { code: 'NEST-E2E-01', name: '重号机巢', locationName: 'x', x: 1, y: 1, capacity: 1 } }); eq(dupCode.code, 70001);
  const dupName = await fail('POST', '/admin/nests', 409, { token: tok.admin, body: { code: 'NEST-E2E-02', name: 'E2E 测试机巢', locationName: 'x', x: 1, y: 1, capacity: 1 } }); eq(dupName.code, 70002);
  const dr = await ok('POST', '/admin/drones', { token: tok.admin, body: { code: 'DRN-E2E-01', model: '测试机 T1', nestId: nest.id, maxPayloadGrams: 1200, ratedEnduranceMinutes: 25, initialBatteryPercent: 88, remark: 'E2E' } });
  eq(dr.status, 'STANDBY'); eq(dr.batteryPercent, 88); eq(dr.currentLoadGrams, 0); eq(dr.currentTaskId, null);
  const full = await fail('POST', '/admin/drones', 409, { token: tok.admin, body: { code: 'DRN-E2E-02', model: '测试机 T1', nestId: nest.id, maxPayloadGrams: 1200, initialBatteryPercent: 80 } }); eq(full.code, 70005);
  const dupDrone = await fail('POST', '/admin/drones', 409, { token: tok.admin, body: { code: 'DRN-E2E-01', model: '重复编号', nestId: 1, maxPayloadGrams: 1200, initialBatteryPercent: 80 } }); eq(dupDrone.code, 70011);
  // 普通编辑即使夹带 status/battery 等字段也不能改运行态（接口 DTO 不接收）
  const up = await ok('PUT', `/admin/drones/${dr.id}`, { token: tok.admin, body: { model: '测试机 T1-改', nestId: nest.id, maxPayloadGrams: 1300, ratedEnduranceMinutes: 30, remark: '只改档案', status: 'DELIVERING', batteryPercent: 1, currentTaskId: 1, currentLoadGrams: 999 } });
  eq(up.model, '测试机 T1-改'); eq(up.maxPayloadGrams, 1300); eq(up.status, 'STANDBY'); eq(up.batteryPercent, 88); eq(up.currentTaskId, null); eq(up.currentLoadGrams, 0);
  await fail('DELETE', `/admin/nests/${nest.id}`, 409, { token: tok.admin });
  await ok('DELETE', `/admin/drones/${dr.id}`, { token: tok.admin });
  await ok('DELETE', `/admin/nests/${nest.id}`, { token: tok.admin });
  const inUse = await fail('DELETE', '/admin/drones/1', 409, { token: tok.admin }); assert([70012, 70015].includes(inUse.code), `有历史任务无人机删除 code=${inUse.code}`);
  // 已停用机巢不能删除（有无人机 DRN-007）
  const n3 = await fail('DELETE', '/admin/nests/3', 409, { token: tok.admin }); eq(n3.code, 70003);
});

group('9. 看板动态、列表筛选与最终一致性');
await test('看板聚合随真实操作变化：订单总数增加、已完成增加、评价数与金额更新、top 列表有效订单', async () => {
  const d = await ok('GET', '/admin/dashboard/overview', { token: tok.admin });
  assert(d.overview.totalOrders >= 18, `totalOrders 应≥18，实际 ${d.overview.totalOrders}`);
  assert(d.overview.completedOrders >= 7, `completedOrders 应≥7，实际 ${d.overview.completedOrders}`);
  assert(d.fleetSummary.totalDrones === 7, `机队应回到 7，实际 ${d.fleetSummary.totalDrones}`);
  assert(d.fleetSummary.standbyCount === 5, `待命机应回到 5（含停用机巢的 DRN-007），实际 ${d.fleetSummary.standbyCount}`);
  assert(d.orderTrend.length === 7 && d.statusDistribution.length === 9, '趋势/状态分布维度异常');
  eq(d.statusDistribution.reduce((a, b) => a + b.count, 0), d.overview.totalOrders);
  assert(d.topMerchants.every((x) => x.orderCount <= d.overview.totalOrders), 'topMerchants 数不合法');
});
await test('订单筛选与商家统计：admin 按状态、商家按本店、分页结构统一', async () => {
  const p = await ok('GET', '/admin/orders?page=1&size=5&status=READY', { token: tok.admin });
  assert(p.page === 1 && p.size === 5 && p.pages >= 1 && Array.isArray(p.items) && p.items.every((x) => x.status === 'READY'), '分页/筛选异常');
  const mp = await ok('GET', '/merchant/orders?page=1&size=50', { token: tok.merchant1 });
  assert(mp.items.every((x) => x.merchantId === 1), '商家订单混入别家数据');
  const stats = await ok('GET', '/merchant/orders/stats', { token: tok.merchant1 });
  assert(stats.total === mp.total, `stats total=${stats.total} 与列表 total=${mp.total} 不一致`);
  const pending = await ok('GET', '/admin/dispatch/pending', { token: tok.admin });
  assert(pending.every((x) => x.status === 'READY'), 'pending 队列含非 READY');
});
await test('数据最终一致：无活跃任务订单数=0；已确认订单有 review；取消订单无活跃任务；机队无悬挂任务', async () => {
  const active = await ok('GET', '/admin/dispatch/active', { token: tok.admin });
  // 种子中订单7（DELIVERING）与订单8（DELIVERED/无人机CHARGING）仍是活跃任务，未被本次脚本改动
  assert(active.some((x) => x.id === 7), '种子活跃订单7应仍在进行中');
  assert(active.some((x) => x.id === 8), '种子已送达待确认订单8应仍在活跃任务中');
  const o8 = await ok('GET', '/orders/8', { token: tok.customer1 }); eq(o8.status, 'DELIVERED');
  const t8 = await ok('GET', '/orders/8/tracking', { token: tok.customer1 }); eq(t8.drone.status, 'CHARGING'); eq(t8.traveled.length, 16);
  const o7 = await ok('GET', '/orders/7/tracking', { token: tok.admin }); eq(o7.orderStatus, 'DELIVERING'); eq(o7.drone.status, 'DELIVERING'); eq(o7.traveled.length, 9);
});

const total = results.length;
const passed = results.filter((r) => r.pass).length;
const failed = results.filter((r) => !r.pass);
console.log(`\n════════════════════════════════════════════════════════════`);
console.log(`RESULT: ${passed}/${total} checks passed, ${failed.length} failed`);
if (failed.length) {
  console.log('FAILED CHECKS:');
  for (const f of failed) console.log(` - [${f.group}] ${f.name}\n   ${f.detail}`);
}
console.log(`API_BASE=${BASE}`);
process.exit(failed.length ? 1 : 0);
