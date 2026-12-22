#!/usr/bin/env node
/**
 * 翼递 WingGo · Nginx 部署冒烟（scripts/smoke-nginx.mjs）
 * 针对 deploy/nginx.conf 在临时端口（默认 http://127.0.0.1:8088，见 deploy/verify-nginx-wsl.sh）的真实实例：
 * 验证 PC / 移动 /m/ 的 history fallback、静态资源 MIME 与缓存、/api/ 反代（保留前缀）、gzip、404。
 * 用法：node scripts/smoke-nginx.mjs [--base http://127.0.0.1:8088]
 */
import { mkdirSync, writeFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = dirname(fileURLToPath(import.meta.url));
const argv = process.argv.slice(2);
const baseArg = argv.find((a) => a.startsWith('--base=')) || (argv.includes('--base') ? `--base=${argv[argv.indexOf('--base') + 1]}` : null);
const BASE = baseArg ? baseArg.split('=')[1] : (process.env.WINGGO_NGINX_BASE || 'http://127.0.0.1:8088');
const results = [];
const t0 = Date.now();

async function req(path, opts = {}) {
  const res = await fetch(`${BASE}${path}`, { redirect: 'manual', ...opts });
  const buf = Buffer.from(await res.arrayBuffer());
  return { status: res.status, headers: res.headers, text: buf.toString('utf8'), size: buf.length };
}
async function check(name, fn) {
  try {
    const d = await fn();
    results.push({ name, pass: true, detail: d || '' });
    console.log(`PASS  ${name}${d ? `  «${d}»` : ''}`);
  } catch (e) {
    results.push({ name, pass: false, detail: e.message || String(e) });
    console.log(`FAIL  ${name}\n      ${e.message || e}`);
  }
}
function ok(c, m) { if (!c) throw new Error(m); }
function eq(a, b, m) { if (a !== b) throw new Error(`${m}: actual=${JSON.stringify(a)} expected=${JSON.stringify(b)}`); }

let pcIndex = '';
let pcJs = '';
let pcCss = '';
let mIndex = '';
let mJs = '';

await check('N-01 GET / → 200 PC 入口（HTML、引用 /assets/、标题/品牌）', async () => {
  const r = await req('/');
  eq(r.status, 200, 'status');
  ok(/text\/html/.test(r.headers.get('content-type') || ''), `content-type=${r.headers.get('content-type')}`);
  pcIndex = r.text;
  ok(pcIndex.includes('/assets/') && pcIndex.includes('翼递'), 'PC index 内容异常');
  const mJsM = pcIndex.match(/src="(\/assets\/index-[^"]+\.js)"/); ok(mJsM, '未找到入口 JS');
  pcJs = mJsM[1];
  const cssM = pcIndex.match(/href="(\/assets\/index-[^"]+\.css)"/); ok(cssM, '未找到入口 CSS');
  pcCss = cssM[1];
  return `index ${r.size}B；js=${pcJs}`;
});

await check('N-02 PC history fallback：/admin/dispatch、/merchant/workbench、/admin/orders 均回 /index.html 且 200', async () => {
  for (const p of ['/admin/dispatch', '/merchant/workbench', '/admin/orders', '/admin/fleet', '/some/deep/route']) {
    const r = await req(p);
    eq(r.status, 200, `${p} status`);
    ok(r.text.includes('/assets/') && r.text.includes('翼递'), `${p} 未回退到 PC index`);
  }
  return '5 条深层路由均 200 + PC index';
});

await check('N-03 PC 入口 JS：200、javascript MIME、gzip 生效、immutable 长缓存、nosniff', async () => {
  const r = await req(pcJs, { headers: { 'Accept-Encoding': 'gzip' } });
  eq(r.status, 200, 'status');
  ok(/javascript/.test(r.headers.get('content-type') || ''), `content-type=${r.headers.get('content-type')}`);
  eq(r.headers.get('content-encoding'), 'gzip', 'gzip Content-Encoding');
  const cc = r.headers.get('cache-control') || '';
  ok(cc.includes('max-age=31536000') && cc.includes('immutable'), `cache-control=${cc}`);
  eq(r.headers.get('x-content-type-options'), 'nosniff', 'nosniff');
  return `type=${r.headers.get('content-type')}；cache=${cc}`;
});

await check('N-04 PC 入口 CSS：200、text/css、长缓存 immutable', async () => {
  const r = await req(pcCss);
  eq(r.status, 200, 'status');
  ok(/text\/css/.test(r.headers.get('content-type') || ''), `content-type=${r.headers.get('content-type')}`);
  ok((r.headers.get('cache-control') || '').includes('immutable'), 'missing immutable');
  return `type=${r.headers.get('content-type')}`;
});

await check('N-05 /index.html 不缓存（no-cache / no-store）+ nosniff', async () => {
  const r = await req('/index.html');
  eq(r.status, 200, 'status');
  const cc = r.headers.get('cache-control') || '';
  ok(cc.includes('no-cache') || cc.includes('no-store'), `cache-control=${cc}`);
  eq(r.headers.get('x-content-type-options'), 'nosniff', 'nosniff');
  return cc;
});

await check('N-06 PC 图片 /images/dish-01.svg：200、image/svg+xml、7 天缓存', async () => {
  const r = await req('/images/dish-01.svg');
  eq(r.status, 200, 'status');
  ok((r.headers.get('content-type') || '').includes('image/svg+xml'), `content-type=${r.headers.get('content-type')}`);
  ok((r.headers.get('cache-control') || '').includes('max-age=604800'), `cache-control=${r.headers.get('cache-control')}`);
  return `type=${r.headers.get('content-type')}；${r.headers.get('cache-control')}`;
});

await check('N-07 缺失哈希资源 /assets/nope-qa.js → 404（不误回退 index.html）', async () => {
  const r = await req('/assets/nope-qa.js');
  eq(r.status, 404, 'status');
  ok(!r.text.includes('翼递'), '404 不应返回 index.html');
  return '404';
});

await check('N-08 GET /m → 301 /m/；/m/ → 200 移动入口（引用 /m/assets/，base=/m/ 生效）', async () => {
  const r0 = await req('/m');
  eq(r0.status, 301, '/m status');
  eq(r0.headers.get('location'), '/m/', 'Location');
  const r = await req('/m/');
  eq(r.status, 200, '/m/ status');
  mIndex = r.text;
  ok(mIndex.includes('/m/assets/'), '移动 index 未带 /m/ 前缀');
  ok(mIndex.includes('翼递'), '移动 index 品牌缺失');
  const m = mIndex.match(/src="(\/m\/assets\/index-[^"]+\.js)"/); ok(m, '未找到移动入口 JS');
  mJs = m[1];
  return `301 → /m/；入口 ${mJs}`;
});

await check('N-09 移动 history fallback：/m/orders/18、/m/login、/m/review/18 均 200 回 /m/index.html', async () => {
  for (const p of ['/m/orders/18', '/m/login', '/m/review/18', '/m/address', '/m/not-a-real-page']) {
    const r = await req(p);
    eq(r.status, 200, `${p} status`);
    ok(r.text.includes('/m/assets/') && r.text.includes('翼递'), `${p} 未回退到移动 index`);
  }
  return '5 条移动深层路由 200 + 移动 index';
});

await check('N-10 移动入口 JS：200、javascript MIME、gzip、immutable 缓存、nosniff', async () => {
  const r = await req(mJs, { headers: { 'Accept-Encoding': 'gzip' } });
  eq(r.status, 200, 'status');
  ok(/javascript/.test(r.headers.get('content-type') || ''), `content-type=${r.headers.get('content-type')}`);
  eq(r.headers.get('content-encoding'), 'gzip', 'gzip');
  ok((r.headers.get('cache-control') || '').includes('immutable'), `cache-control=${r.headers.get('cache-control')}`);
  eq(r.headers.get('x-content-type-options'), 'nosniff', 'nosniff');
  return `type=${r.headers.get('content-type')}`;
});

await check('N-11 移动资源 /m/images/dish-01.svg → 200 image/svg+xml；/m/favicon.svg → 200 image/svg+xml', async () => {
  const a = await req('/m/images/dish-01.svg');
  eq(a.status, 200, 'dish-01 status');
  ok((a.headers.get('content-type') || '').includes('image/svg+xml'), `dish content-type=${a.headers.get('content-type')}`);
  const b = await req('/m/favicon.svg');
  eq(b.status, 200, 'favicon status');
  ok((b.headers.get('content-type') || '').includes('image/svg+xml'), `favicon content-type=${b.headers.get('content-type')}`);
  return `dish=${a.headers.get('content-type')} favicon=${b.headers.get('content-type')}`;
});

await check('N-12 /api/ 反代（保留前缀）：GET /api/v1/health → 200 JSON；未登录 GET /api/v1/admin/orders → 401 统一结构；未知 /api 路由 → 404/10002', async () => {
  const h = await req('/api/v1/health');
  eq(h.status, 200, 'health status');
  ok(/application\/json/.test(h.headers.get('content-type') || ''), `health content-type=${h.headers.get('content-type')}`);
  const j = JSON.parse(h.text);
  eq(j.code, 0, 'health code'); eq(j.data.status, 'UP', 'health status'); eq(j.data.database, 'UP', 'health database');
  ok((h.headers.get('cache-control') || '').includes('no-store'), `api cache-control=${h.headers.get('cache-control')}`);
  const a = await req('/api/v1/admin/orders');
  eq(a.status, 401, 'unauth status'); eq(JSON.parse(a.text).code, 20000, 'unauth code');
  const n = await req('/api/v1/no-such-route-qa');
  eq(n.status, 404, 'unknown api status'); eq(JSON.parse(n.text).code, 10002, 'unknown api code');
  return `health=${j.data.status}/${j.data.database}/${j.data.redis}；401→20000；404→10002`;
});

await check('N-13 /api/ 反代 POST 登录：POST /api/v1/auth/login（admin）→ 200 返回 JWT；随后带 Bearer 经 Nginx 读 /api/v1/auth/me → admin', async () => {
  const lr = await req('/api/v1/auth/login', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ account: 'admin', password: 'WingGo@2026' }) });
  eq(lr.status, 200, 'login status');
  const lj = JSON.parse(lr.text);
  eq(lj.code, 0, 'login code'); ok(lj.data && lj.data.token, 'token missing');
  const me = await req('/api/v1/auth/me', { headers: { Authorization: `Bearer ${lj.data.token}` } });
  eq(me.status, 200, 'me status');
  const mj = JSON.parse(me.text);
  eq(mj.data.username, 'admin', 'me.username'); eq(mj.data.role, 'ADMIN', 'me.role');
  return `login 200 + JWT；me=${mj.data.username}/${mj.data.role}`;
});

const passed = results.filter((r) => r.pass).length;
const failed = results.filter((r) => !r.pass);
const summary = { script: 'scripts/smoke-nginx.mjs', base: BASE, at: new Date().toISOString(), elapsedMs: Date.now() - t0, total: results.length, passed, failed: failed.length, results };
try {
  mkdirSync(resolve(__dirname, 'logs'), { recursive: true });
  writeFileSync(resolve(__dirname, 'logs', 'nginx-smoke-result.json'), JSON.stringify(summary, null, 2), 'utf8');
} catch { /* ignore */ }
console.log(`\nRESULT: ${passed}/${results.length} nginx checks passed, ${failed.length} failed  (${(summary.elapsedMs / 1000).toFixed(1)}s)  base=${BASE}`);
process.exit(failed.length ? 1 : 0);
