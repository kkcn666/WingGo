#!/usr/bin/env node
/**
 * 翼递WingGo · 真实浏览器双端验收脚本（scripts/smoke-ui.mjs）
 * ---------------------------------------------------------------------------
 * 真实后端（8081 最终 jar）+ 生产构建 + Nginx（deploy/nginx.conf 临时实例 8088，见 deploy/verify-nginx-wsl.sh）。
 * 使用 Playwright-core + 本机 Chrome（headless）驱动 PC（1440×900，admin/merchant1）与移动 H5（375×812，customer1）。
 * 不拦截任何 API、不 mock 任何数据；真实写演示库。运行前请重置演示库（--reset），结束后请再恢复干净 seed。
 *
 * 用法（前置：8081 后端运行、8088 nginx 已由 deploy/verify-nginx-wsl.sh 启动、演示库干净 seed）：
 *   node scripts/smoke-ui.mjs --reset        # 先重置 winggo 演示库 + 清 Redis，再走完整双端流程
 *   node scripts/smoke-ui.mjs                # 直接对当前演示库执行（需为干净 seed）
 * 可设置 WINGGO_VIEWPORT=desktop 或 phone，让三个角色在同一尺寸完整演示。请仅使用隔离的测试库。
 * 环境变量：WINGGO_UI_BASE（默认 http://127.0.0.1:8088）、WINGGO_API_BASE（默认 http://127.0.0.1:8081/api/v1）、
 *           CHROME_PATH、WINGGO_UI_OUT（默认 docs/screenshots）、WINGGO_UI_JSON（默认 scripts/logs/ui-smoke-result.json）
 *
 * 流程（每条记录写 JSON；截图保存到 docs/screenshots/）：
 *   [1] 移动 customer1 登录 → 首页 → 菜品详情加购 → 购物车 → 结算 → 真实下单（得到 #18）
 *   [2] PC merchant1 登录 → 工作台接单 → 上报出餐（移动端 2s 轮询看到「等待无人机派单」）
 *   [3] PC admin 登录 → 运营概览 → 订单总览 → 调度中心候选解释/展开未通过原因 → 自动派单 DRN-001
 *       → 装餐完成·起飞 →（移动端 2s 轮询看到「无人机配送中」+ 轨迹）→ 轨迹抽屉 → 开始降落 → 确认送达
 *   [4] 移动端看到「无人机返航中」→ 确认收货 → 评价（5 星 + 标签 + 文字）→ 已评价订单详情
 *   [5] PC admin 确认返航到位 → 充电完成·恢复待命（机队/订单终态一致）
 *   [6] PC admin 异常：待派订单登记异常 → 恢复为待派单 → 再次登记异常 → 关闭异常并取消订单
 *   [7] PC admin 审核：商家审核（通过 merchant2）、菜品审核（通过「酸梅汤」）；机队；数据看板
 *   [8] 375px 无横向溢出、控制台无 pageerror / console error、无 4xx/5xx 响应
 */
import { execFileSync, spawnSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = dirname(fileURLToPath(import.meta.url));
const ROOT = resolve(__dirname, '..');
const require = createRequire(import.meta.url);
const { chromium } = require(resolve(__dirname, '..', 'winggo-mobile-web', 'node_modules', 'playwright-core'));

const argv = process.argv.slice(2);
const args = new Set(argv);
const BASE = process.env.WINGGO_UI_BASE || 'http://127.0.0.1:8088';
const M = `${BASE}/m`;
const API = process.env.WINGGO_API_BASE || 'http://127.0.0.1:8081/api/v1';
const CHROME = process.env.CHROME_PATH || 'C:/Program Files/Google/Chrome/Application/chrome.exe';
const SHOT_DIR = resolve(ROOT, process.env.WINGGO_UI_OUT || 'docs/screenshots');
const JSON_OUT = resolve(ROOT, process.env.WINGGO_UI_JSON || 'scripts/logs/ui-smoke-result.json');
const MYSQL = process.env.WINGGO_MYSQL || 'C:\\Program Files\\MySQL\\MySQL Server 8.0\\bin\\mysql.exe';
const mode = process.env.WINGGO_VIEWPORT || 'mixed';
if (!['desktop','phone','mixed'].includes(mode)) throw new Error('未知视口模式');
const STAMP = new Date().toISOString().slice(0,10).replaceAll('-', '') + '-' + mode;
const desktop = { viewport: { width: 1440, height: 900 } };
const phone = { viewport: { width: 375, height: 812 }, screen: { width: 375, height: 812 }, isMobile: true, hasTouch: true, deviceScaleFactor: 2 };
const business = mode === 'phone' ? phone : desktop;
const customer = mode === 'desktop' ? desktop : phone;
const context = { locale: 'zh-CN', timezoneId: 'Asia/Shanghai' };
async function jump(page, name, section) {
  await page.locator('.dispatch-jump').getByRole('button', { name }).tap();
  await page.waitForFunction(id => {
    const y = document.getElementById(id).getBoundingClientRect().top;
    return y >= 104 && y < innerHeight;
  }, 'dispatch-' + section, { timeout: 3000 });
}
async function openNavigation(page) {
  if (business === phone) await page.getByRole('button', { name: '打开导航' }).click();
}

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

mkdirSync(SHOT_DIR, { recursive: true });
mkdirSync(dirname(JSON_OUT), { recursive: true });

const report = {
  script: 'scripts/smoke-ui.mjs', kind: 'REAL backend + production build; no route interception; writes demo DB',
  mode, workspaceViewport: business.viewport, customerViewport: customer.viewport,
  startedAt: new Date().toISOString(), uiBase: BASE, apiBase: API, chrome: CHROME,
  steps: [], checks: {}, screenshots: [], layouts: [], console: { consoleErrors: [], pageErrors: [], badResponses: [] },
  failure: null, finishedAt: null,
};
function saveReport() { report.finishedAt = new Date().toISOString(); writeFileSync(JSON_OUT, JSON.stringify(report, null, 2), 'utf8'); }
let stepNo = 0;
async function step(name, fn) {
  stepNo += 1;
  const t0 = Date.now();
  try {
    const detail = await fn();
    report.steps.push({ no: stepNo, name, ok: true, ms: Date.now() - t0, detail: detail ?? '' });
    console.log(`PASS [${stepNo}] ${name}${detail ? `  «${detail}»` : ''}  (${Date.now() - t0}ms)`);
    saveReport();
  } catch (e) {
    report.steps.push({ no: stepNo, name, ok: false, ms: Date.now() - t0, detail: (e && e.stack) || String(e) });
    report.failure = { step: stepNo, name, message: (e && e.message) || String(e) };
    console.error(`FAIL [${stepNo}] ${name}\n   ${(e && e.stack) || e}`);
    throw e;
  }
}
function assert(cond, msg) { if (!cond) throw new Error(msg); }
function eq(a, b, m) { if (a !== b) throw new Error(`${m}: actual=${JSON.stringify(a)} expected=${JSON.stringify(b)}`); }
function near(a, b, tol, m) { if (typeof a !== 'number' || Math.abs(a - b) > tol) throw new Error(`${m || '数值超差'}: actual=${a} expected=${b}±${tol}`); }

/* ---------------- API（只用于只读断言 / 取 token；所有业务动作均由浏览器 UI 发出） ---------------- */
async function api(method, path, token, body) {
  const res = await fetch(`${API}${path}`, {
    method,
    headers: { ...(body !== undefined ? { 'Content-Type': 'application/json' } : {}), ...(token ? { Authorization: `Bearer ${token}` } : {}) },
    body: body !== undefined ? JSON.stringify(body) : undefined,
  });
  const text = await res.text();
  let json = null; try { json = text ? JSON.parse(text) : null; } catch { /* ignore */ }
  if (!json || json.code !== 0) throw new Error(`API ${method} ${path} 失败: HTTP ${res.status} ${text.slice(0, 240)}`);
  return json.data;
}
async function apiLogin(account, password = 'WingGo@2026') {
  return (await api('POST', '/auth/login', null, { account, password })).token;
}
const apiTok = {};

/* ---------------- 浏览器辅助 ---------------- */
function track(page, label) {
  page.on('pageerror', (e) => report.console.pageErrors.push(`${label}: ${String(e.message).slice(0, 300)}`));
  page.on('console', (m) => { if (m.type() === 'error') report.console.consoleErrors.push(`${label}: ${m.text().slice(0, 300)}`); });
  page.on('response', (r) => { if (r.status() >= 400) report.console.badResponses.push(`${label}: HTTP ${r.status()} ${r.request().method()} ${r.url()}`); });
}
async function goto(page, url) { await page.goto(url, { waitUntil: 'domcontentloaded' }); await sleep(350); }
async function waitText(page, text, timeout = 12000) {
  try {
    await page.waitForFunction((t) => document.body.innerText.replace(/\s+/g, ' ').includes(t), text, { timeout });
  } catch (e) {
    const snip = await page.locator('body').innerText().then((s) => s.replace(/\s+/g, ' ').slice(0, 500)).catch(() => '');
    throw new Error(`等待文本「${text}」超时；URL=${page.url()}；body=${snip}`);
  }
}
async function waitSelText(page, selector, text, timeout = 12000) {
  await page.waitForFunction(([sel, t]) => [...document.querySelectorAll(sel)].some((el) => (el.innerText || '').includes(t)), [selector, text], { timeout });
}
async function waitHero(page, text, timeout = 14000) {
  await page.waitForFunction((t) => (document.querySelector('.track-hero__title')?.textContent || '').includes(t), text, { timeout });
}
async function confirmBox(page, buttonText = null) {
  const box = page.locator('.el-message-box');
  await box.waitFor({ state: 'visible', timeout: 8000 });
  const boxText = (await box.innerText()).replace(/\s+/g, ' ');
  if (buttonText) await box.getByRole('button', { name: buttonText, exact: false }).click();
  else await box.locator('.el-button--primary').click();
  await box.waitFor({ state: 'hidden', timeout: 2500 }).catch(() => {});
  await sleep(180);
  return boxText.slice(0, 120);
}
async function layout(page, label, requireNoBroken = true) {
  const r = await page.evaluate(() => {
    const de = document.documentElement;
    const imgs = [...document.images];
    return {
      innerWidth: window.innerWidth, innerHeight: window.innerHeight,
      scrollWidth: Math.max(de.scrollWidth, document.body.scrollWidth),
      brokenImages: imgs.filter((i) => i.complete && i.naturalWidth === 0).map((i) => i.getAttribute('src')),
      imageCount: imgs.length, title: document.title,
    };
  });
  label = label.replace(/-(375|1440)$/, "-" + r.innerWidth);
  report.layouts.push({ label, ...r });
  assert(r.scrollWidth <= r.innerWidth + 1, `${label} 横向溢出：scrollWidth=${r.scrollWidth} innerWidth=${r.innerWidth}`);
  if (requireNoBroken) assert(r.brokenImages.length === 0, `${label} 图片加载失败：${JSON.stringify(r.brokenImages)}`);
  return r;
}
async function shot(page, name, { fullPage = false } = {}) {
  const file = join(SHOT_DIR, `${STAMP}-${name}.png`);
  await sleep(250);
  await page.screenshot({ path: file, fullPage });
  const buf = readFileSync(file);
  report.screenshots.push({ file: `${STAMP}-${name}.png`, bytes: buf.length, sha256: createHash('sha256').update(buf).digest('hex').slice(0, 16), at: new Date().toISOString(), viewport: page.viewportSize() });
  return file;
}
async function closeAuditDrawer(page) {
  await page.keyboard.press('Escape');
  await sleep(650);
  const overlay = page.locator('.el-overlay.is-drawer').first();
  if (await overlay.isVisible().catch(() => false)) {
    await page.locator('.el-drawer__close-btn').last().click({ timeout: 2000 }).catch(() => {});
    await sleep(650);
  }
  await page.waitForFunction(() => {
    const o = document.querySelector('.el-overlay.is-drawer');
    return !o || getComputedStyle(o).display === 'none';
  }, { timeout: 5000 }).catch(() => {});
  await sleep(300);
}
async function mobileLogin(page) {
  await goto(page, `${M}/login`);
  await page.locator('#login-account').waitFor({ timeout: 10000 });
  await page.getByRole('button', { name: /一键填入/ }).click();
  await sleep(200);
  await page.locator('button[type="submit"]').click();
  await page.waitForURL(/\/m\/home/, { timeout: 15000 });
  await page.locator('.dish-card').first().waitFor({ timeout: 10000 });
  await sleep(500);
}
async function pcLogin(page, account, urlPattern) {
  await goto(page, `${BASE}/login`);
  // 同一浏览器上下文可能已登录另一角色：登录页为 guest-only 会重定向，故先清本地会话再进登录页
  await page.evaluate(() => { try { localStorage.clear(); sessionStorage.clear(); } catch { /* ignore */ } });
  await goto(page, `${BASE}/login`);
  await page.locator('.demo-item').first().waitFor({ timeout: 10000 });
  await page.locator('.demo-item').filter({ hasText: account }).first().click();
  await sleep(200);
  await page.locator('button.login-submit').click();
  await page.waitForURL(urlPattern, { timeout: 15000 });
  await sleep(900);
}

/* ---------------- 0. 环境自检 / 可选重置 ---------------- */
if (args.has('--reset')) {
  const r = spawnSync(process.execPath, [join(__dirname, 'verify-e2e.mjs'), '--reset-only'], { stdio: 'inherit' });
  if (r.status !== 0) console.log(`[reset] verify-e2e --reset-only 退出码 ${r.status}（继续用 health/基线核验重置结果）`);
}
for (let i = 0; i < 15; i += 1) {
  const hh = await fetch(`${API}/health`).then((r) => r.json()).catch(() => null);
  if (hh && hh.data && hh.data.redis === 'UP') break;
  await sleep(1000);
}
assert(existsSync(CHROME), `未找到 Chrome：${CHROME}`);
let browser;
try {
  apiTok.admin = await apiLogin('admin');
  apiTok.merchant1 = await apiLogin('merchant1');
  apiTok.customer1 = await apiLogin('customer1');
  assert(apiTok.admin && apiTok.merchant1 && apiTok.customer1, 'API 登录失败');
  const dash0 = await api('GET', '/admin/dashboard/overview', apiTok.admin);
  eq(dash0.overview.totalOrders, 17, '前置：演示库应为干净 seed（17 单）');
  eq(dash0.overview.exceptionOrders, 1, '前置：seed 异常订单 1 单');
  report.checks.preSeed = { totalOrders: dash0.overview.totalOrders, completed: dash0.overview.completedOrders, exception: dash0.overview.exceptionOrders };
  console.log(`[pre] 干净 seed：${dash0.overview.totalOrders} 单；health redis=UP；base=${BASE}`);

  browser = await chromium.launch({ executablePath: CHROME, headless: true, args: ['--no-sandbox', '--disable-dev-shm-usage'] });
  const pcCtx = await browser.newContext({ ...business, ...context });
  const pcAdminCtx = await browser.newContext({ ...business, ...context });
  const mCtx = await browser.newContext({ ...customer, ...context });
  const mobile = await mCtx.newPage(); track(mobile, 'mobile');
  const pcMerchant = await pcCtx.newPage(); track(pcMerchant, 'pc-merchant');
  // 管理员与商家使用独立浏览器上下文（不同登录身份不共享 localStorage，避免商家页轮询携带管理员 token 产生 403 噪声）
  const pcAdmin = await pcAdminCtx.newPage(); track(pcAdmin, 'pc-admin');
  for (const p of [mobile, pcMerchant, pcAdmin]) p.setDefaultTimeout(12000);

  let createdId = 0, orderNo = '', excId = 0, excNo = '';
  const views = {};

  /* ======================= [1] 点餐平台：登录 → 首页 → 加购 → 结算 → 下单 ======================= */
  await step('消费者 customer1 登录 → 首页 7 菜/1 商家；无横向溢出、图片无失败；首页真实数据', async () => {
    await goto(mobile, BASE + '/login');
    await mobile.locator('.lp-sub a').click();
    await mobile.waitForURL(M + '/login');
    await mobile.locator('.workspace-link').click();
    await mobile.waitForURL(BASE + '/login');
    await mobileLogin(mobile);
    eq(await mobile.locator('.dish-card').count(), 7, '首页菜品卡片数');
    eq(await mobile.locator('.merchant-pill').count(), 2, '商家 pill（全部+1家）');
    const t = (await mobile.locator('body').innerText()).replace(/\s+/g, ' ');
    assert(t.includes('云栈轻食·东区店'), '首页未出现真实商家');
    const l = await layout(mobile, 'mobile-home-375');
    assert(l.imageCount > 0, '首页应有图片');
    const tok = await mobile.evaluate(() => localStorage.getItem('winggo_mobile_token'));
    assert(tok && tok.split('.').length === 3, '未写入真实 JWT');
    await mobile.locator('.van-toast:visible').first().waitFor({ state: 'hidden' });
    const columns = await mobile.locator('.dish-list').evaluate(el => getComputedStyle(el).gridTemplateColumns);
    if (customer === desktop) eq(columns.split(' ').length, 3, '宽屏菜单列数');
    else eq(columns, 'none', '窄屏菜单单列');
    await shot(mobile, 'mobile-01-home');
    report.checks.home = { dishCards: 7, merchantPills: 2, images: l.imageCount, tokenSegments: 3 };
    return `7 道菜 · 全部商家和 1 家店铺 · 图片 ${l.imageCount} 张 · 无溢出`;
  });

  await step('点餐平台：点击「黑椒牛肉卷饼」→ 详情 → 加入购物车（1 份）→ 购物车 → 结算页（默认地址+备注）', async () => {
    await mobile.locator('.dish-card').filter({ hasText: '黑椒牛肉卷饼' }).first().click();
    await mobile.waitForURL(/\/m\/dish\/3/, { timeout: 10000 });
    await mobile.locator('.dish-title').waitFor();
    eq((await mobile.locator('.dish-title').innerText()).trim(), '黑椒牛肉卷饼', '菜品详情标题');
    await layout(mobile, 'mobile-dish-375');
    await mobile.locator('.dish-bar__cta').click();
    await mobile.waitForFunction(() => document.querySelector('.dish-cart-btn .wg-badge')?.textContent?.trim() === '1', { timeout: 8000 });
    await mobile.locator('.dish-cart-btn').click();
    await mobile.waitForURL(/\/m\/cart/, { timeout: 10000 });
    await mobile.locator('.cart-item').first().waitFor();
    await layout(mobile, 'mobile-cart-375');
    await mobile.locator('.cart-bar__cta').click();
    await mobile.waitForURL(/\/m\/checkout/, { timeout: 10000 });
    await mobile.locator('.address-card').waitFor();
    const ct = (await mobile.locator('body').innerText()).replace(/\s+/g, ' ');
    assert(ct.includes('黑椒牛肉卷饼') && ct.includes('东区 3 号学生公寓 412 室'), '结算页商品/默认地址异常');
    assert(ct.includes('模拟支付') || ct.includes('模拟'), '结算页缺少模拟支付说明');
    await mobile.locator('#checkout-remark').fill('UI 验收：主链路真实下单，请尽快送达');
    const l = await layout(mobile, 'mobile-checkout-375');
    await shot(mobile, 'mobile-02-checkout');
    report.checks.checkout = { item: '黑椒牛肉卷饼 ×1', address: '东区 3 号学生公寓 412 室（默认）', remark: 'UI 验收：主链路真实下单，请尽快送达', images: l.imageCount };
    return '黑椒牛肉卷饼 ×1 · 默认地址 · 备注已填 · 无溢出';
  });

  await step('点餐平台提交订单：真实 POST /orders → 跳转订单追踪 #18，WAIT_ACCEPT、¥22.50、520g，API 复核一致', async () => {
    await mobile.locator('.checkout-bar__cta').click();
    await mobile.waitForURL(/\/m\/orders\/(\d+)(\?.*)?$/, { timeout: 15000 });
    createdId = Number(/\/m\/orders\/(\d+)/.exec(mobile.url())[1]);
    await mobile.locator('.track-hero').waitFor();
    await mobile.locator('.od-created').waitFor({ timeout: 10000 });
    assert((await mobile.locator('.od-created').innerText()).includes('下单成功'), '缺少下单成功提示');
    await waitHero(mobile, '等待商家接单');
    await layout(mobile, 'mobile-order-created-375');
    const o = await api('GET', `/orders/${createdId}`, apiTok.customer1);
    orderNo = o.orderNo;
    eq(o.status, 'WAIT_ACCEPT', '新订单状态'); near(Number(o.totalAmount), 22.5, 0.001, '订单金额'); eq(o.totalWeightGrams, 520, '订单重量');
    eq(o.customerId, 4, 'customerId'); eq(o.payStatus, 'SIMULATED_PAID', 'payStatus');
    assert(o.timeline?.[0]?.event === 'ORDER_CREATED', 'timeline 首条应为 ORDER_CREATED');
    report.checks.createdOrder = { id: createdId, orderNo, status: o.status, totalAmount: o.totalAmount, totalWeightGrams: o.totalWeightGrams, payStatus: o.payStatus, paymentNo: o.paymentNo };
    return `#${createdId} ${orderNo} ¥${o.totalAmount} / ${o.totalWeightGrams}g；真实 POST 写入`;
  });

  /* ======================= [2] 工作台 商家：接单 → 出餐 ======================= */
  await step('工作台 merchant1 登录工作台 → 新订单卡片（待接单）→ 点击「接单」→ 状态变为已接单/可上报出餐 → API=ACCEPTED', async () => {
    await pcLogin(pcMerchant, 'merchant1', /\/merchant\/workbench/);
    await pcMerchant.locator('.wb-card').first().waitFor();
    const card = pcMerchant.locator('.wb-card').filter({ hasText: orderNo }).first();
    await card.waitFor({ timeout: 10000 });
    const txt = (await card.innerText()).replace(/\s+/g, ' ');
    assert(txt.includes('待接单'), `新订单卡片状态应为待接单：${txt.slice(0, 120)}`);
    assert(txt.includes('林小满'), '卡片缺少顾客信息');
    await layout(pcMerchant, 'pc-merchant-workbench-1440');
    await shot(pcMerchant, 'merchant-01-workbench');
    await card.getByRole('button', { name: '接单', exact: true }).click();
    const acceptBox = await confirmBox(pcMerchant, '确认接单');
    assert(acceptBox.includes('确认接单'), `接单二次确认弹窗内容异常：${acceptBox}`);
    await card.getByRole('button', { name: '上报出餐', exact: false }).waitFor({ timeout: 10000 });
    const o = await api('GET', `/orders/${createdId}`, apiTok.merchant1);
    eq(o.status, 'ACCEPTED', '接单后 API 状态'); assert(o.acceptedAt, 'acceptedAt 缺失');
    report.checks.merchantAccept = { id: createdId, status: o.status, acceptedAt: o.acceptedAt };
    return `接单成功 → ACCEPTED @${o.acceptedAt}`;
  });

  await step('工作台 merchant1 点击「上报出餐」→ API=READY；点餐平台不刷新、2 秒轮询自动变为「等待无人机派单」', async () => {
    const card = pcMerchant.locator('.wb-card').filter({ hasText: orderNo }).first();
    await card.getByRole('button', { name: '上报出餐', exact: false }).click();
    const readyBox = await confirmBox(pcMerchant, '确认上报出餐');
    assert(readyBox.includes('确认已备餐完成并上报出餐'), `出餐二次确认弹窗内容异常：${readyBox}`);
    await pcMerchant.waitForFunction(([no]) => [...document.querySelectorAll('.wb-card')].some((c) => c.innerText.includes(no) && c.innerText.includes('已出餐/待派单')), [orderNo], { timeout: 12000 });
    const o = await api('GET', `/orders/${createdId}`, apiTok.merchant1);
    eq(o.status, 'READY', '出餐后 API 状态'); assert(o.readyAt, 'readyAt 缺失');
    const t0 = Date.now();
    await waitHero(mobile, '等待无人机派单', 13000);
    const syncMs = Date.now() - t0;
    report.checks.merchantReady = { status: o.status, readyAt: o.readyAt, mobileSyncMs: syncMs };
    return `READY；点餐平台 ${syncMs}ms 内轮询到「等待无人机派单」`;
  });

  /* ======================= [3] 工作台 管理员：概览 → 订单 → 调度中心 ======================= */
  await step('工作台 admin 登录 → 运营概览（累计 18 单；待派 5）→ 截图；订单总览 18 单且含新订单', async () => {
    await pcLogin(pcAdmin, 'admin', /\/admin\/overview/);
    // 概览的「实时待派队列」只展示前 4 条（新单按 readyAt 排在末尾，不在该预览里），故此处核验 KPI。
    try {
      await waitText(pcAdmin, '累计订单 18 单', 10000);
    } catch {
      await pcAdmin.getByRole('button', { name: '刷新概览', exact: false }).click();
      await waitText(pcAdmin, '累计订单 18 单', 10000);
    }
    await sleep(500);
    const ovt = (await pcAdmin.locator('main').innerText()).replace(/\s+/g, ' ');
    assert(ovt.includes('累计订单 18 单'), `运营概览未显示累计 18 单：${ovt.slice(0, 280)}`);
    assert(ovt.includes('待派订单 5'), `运营概览待派订单应为 5：${ovt.slice(0, 280)}`);
    assert(ovt.includes('待派订单') && ovt.includes('今日订单'), '概览缺少关键指标');
    await layout(pcAdmin, 'pc-overview-1440');
    await shot(pcAdmin, 'pc-01-overview');
    views.overview = ovt.slice(0, 600);
    await openNavigation(pcAdmin);
    await pcAdmin.locator('.app-sidebar a[href="/admin/orders"]').click();
    await pcAdmin.waitForURL(/\/admin\/orders/, { timeout: 10000 });
    await pcAdmin.locator('.el-table__body tbody tr').first().waitFor();
    await waitText(pcAdmin, orderNo, 10000);
    await waitText(pcAdmin, '共 18 笔订单', 10000);
    const rows = await pcAdmin.locator('.el-table__body tbody tr').count();
    await layout(pcAdmin, 'pc-orders-1440');
    await shot(pcAdmin, 'pc-02-orders');
    report.checks.ordersList = { rows, totalText: '共 18 笔订单', containsNewOrder: true };
    return `概览 18 单/待派 5；订单总览 ${rows} 行（每页 10）且含 ${orderNo}`;
  });

  await step('工作台 调度中心：选中新订单 → 候选解释（7 架/3 架满足；DRN-001→DRN-004→DRN-002；展开 7 架含电量/状态/机巢原因）', async () => {
    await openNavigation(pcAdmin);
    await pcAdmin.locator('.app-sidebar a[href="/admin/dispatch"]').click();
    await pcAdmin.waitForURL(/\/admin\/dispatch/, { timeout: 10000 });
    await pcAdmin.locator('.queue-item').first().waitFor();
    const item = pcAdmin.locator('.queue-item').filter({ hasText: orderNo }).first();
    await item.waitFor({ timeout: 10000 });
    await item.click();
    await pcAdmin.locator('.cand-panel').waitFor();
    await waitSelText(pcAdmin, '.cand-panel', '3 架可派遣', 10000);
    const before = (await pcAdmin.locator('.cand-panel').innerText()).replace(/\s+/g, ' ');
    assert(before.includes('DRN-001') && before.includes('DRN-004') && before.includes('DRN-002'), '候选列表缺 DRN-001/004/002');
    await pcAdmin.locator('.cand-more').click();
    await pcAdmin.waitForFunction(() => document.querySelectorAll('.cand-card').length === 7, { timeout: 8000 });
    const all = (await pcAdmin.locator('.cand-panel').innerText()).replace(/\s+/g, ' ');
    for (const reason of ['电量不足', '状态非待命', '机巢已停用']) assert(all.includes(reason), `未展示未通过原因：${reason}`);
    await pcAdmin.evaluate(() => window.scrollTo(0, 0));
    await layout(pcAdmin, 'pc-dispatch-candidates-1440');
    if (business === phone) await jump(pcAdmin, '选机派单', 'side');
    await shot(pcAdmin, 'pc-03-dispatch-candidates');
    views.candidates = all.slice(0, 900);
    report.checks.candidates = { eligibleCount: 3, total: 7, ranked: ['DRN-001', 'DRN-004', 'DRN-002'], reasonsShown: ['电量不足', '状态非待命', '机巢已停用'] };
    return '3/7 满足；展开后 7 架与 3 类原因均可见';
  });

  await step('工作台 调度中心点击「自动派单」→ 成功提示 + 返回 DRN-001/任务号；订单 ASSIGNED、无人机 LOADING、按钮「装餐完成 · 起飞」', async () => {
    await pcAdmin.locator('.auto-btn').click();
    await waitSelText(pcAdmin, '.advance-btn', '装餐完成 · 起飞', 12000);
    const toast = (await pcAdmin.locator('.el-message').allInnerTexts()).join(' | ');
    assert(toast.includes('自动派单成功') && toast.includes('DRN-001'), `自动派单成功提示异常：${toast}`);
    const o = await api('GET', `/orders/${createdId}`, apiTok.admin);
    eq(o.status, 'ASSIGNED', '派单后订单状态'); eq(o.droneId, 1, 'droneId'); eq(o.droneStatus, 'LOADING', 'droneStatus'); eq(o.taskStatus, 'LOADING', 'taskStatus');
    await sleep(900);
    await pcAdmin.evaluate(() => window.scrollTo(0, 0));
    if (business === phone) await jump(pcAdmin, '配送控制', 'control');
    await shot(pcAdmin, 'pc-04-dispatch-assigned');
    report.checks.dispatch = { droneCode: 'DRN-001', taskNo: o.task?.taskNo || '', orderStatus: o.status, droneStatus: o.droneStatus, toast };
    return `DRN-001 · ${o.task?.taskNo || ''}；订单 ASSIGNED / LOADING`;
  });

  await step('工作台「装餐完成 · 起飞」二次确认 → 三线 DELIVERING（轨迹 9/16=56%，电量约 74.45%）→ 截图；点餐平台 2s 轮询看到「无人机配送中」+ 轨迹地图', async () => {
    await pcAdmin.locator('.advance-btn').first().click();
    const box = await confirmBox(pcAdmin, '装餐完成 · 起飞');
    assert(box.includes('确认装餐完成并起飞'), `二次确认弹窗内容异常：${box}`);
    await waitSelText(pcAdmin, '.advance-btn', '到达上空 · 开始降落', 12000);
    const t = await api('GET', `/orders/${createdId}/tracking`, apiTok.admin);
    eq(t.orderStatus, 'DELIVERING', 'orderStatus'); eq(t.drone.status, 'DELIVERING', 'drone.status'); eq(t.traveled.length, 9, 'traveled'); eq(t.progressPercent, 56, 'progressPercent');
    near(t.drone.batteryPercent, 74.45, 0.06, '电量约 74.45');
    await sleep(800);
    await layout(pcAdmin, 'pc-dispatch-delivering-1440');
    if (business === phone) await jump(pcAdmin, '地图', 'map');
    await shot(pcAdmin, 'pc-04-dispatch-delivering');
    const t0 = Date.now();
    await waitHero(mobile, '无人机配送中', 14000);
    const syncMs = Date.now() - t0;
    await sleep(550);
    const map = await mobile.evaluate(() => ({
      route: document.querySelectorAll('.dmap__route').length, traveled: document.querySelectorAll('.dmap__traveled').length,
      current: document.querySelectorAll('.dmap__current').length, markers: document.querySelectorAll('.dmap__marker-glyph').length,
      legend: document.querySelectorAll('.dmap__legend-item').length,
      hero: document.querySelector('.track-hero__title')?.textContent?.trim() || '',
      progress: document.querySelector('.track-hero__ring-value')?.textContent?.trim() || '',
      battery: document.querySelector('.drone-card__battery-head strong')?.textContent?.trim() || '',
    }));
    eq(map.route, 1, '点餐地图完整航线'); eq(map.traveled, 1, '点餐地图已走路迹'); eq(map.current, 1, '点餐地图当前位置'); eq(map.markers, 3, '点餐地图标记数'); eq(map.legend, 6, '点餐地图图例数');
    assert(map.hero.includes('无人机配送中'), `点餐平台 hero 未更新：${map.hero}`);
    await mobile.evaluate(() => window.scrollTo(0, 0));
    await layout(mobile, 'mobile-tracking-delivering-375');
    await shot(mobile, 'mobile-03-tracking-delivering', { fullPage: true });
    report.checks.deliveringSync = { mobileSyncMs: syncMs, ...map, apiProgress: t.progressPercent, battery: t.drone.batteryPercent };
    return `工作台 DELIVERING 9/16=56%；点餐平台 ${syncMs}ms 内看到配送中/地图（航线1 航迹1 当前位置1 标记3 图例6）`;
  });

  await step('工作台 打开「轨迹与时间线」抽屉：2 秒实时轮询、航迹进度 56%（9/16）、DRN-001、电量/任务/时间线可见 → 截图并关闭', async () => {
    await pcAdmin.getByRole('button', { name: '轨迹与时间线', exact: false }).click();
    const drawer = pcAdmin.locator('.el-drawer').filter({ hasText: '轨迹追踪' }).last();
    await drawer.waitFor({ state: 'visible', timeout: 8000 });
    await drawer.getByText(orderNo).first().waitFor({ timeout: 8000 });
    await sleep(1300);
    const dt = (await drawer.innerText()).replace(/\s+/g, ' ');
    for (const kw of ['2 秒实时轮询', '航迹进度', '56%', 'DRN-001', '执飞无人机', '配送任务', '教学模拟']) assert(dt.includes(kw), `轨迹抽屉缺「${kw}」：${dt.slice(0, 260)}`);
    await shot(pcAdmin, 'pc-05-tracking-drawer');
    report.checks.trackingDrawer = { has2sPolling: true, progress: '56%', drone: 'DRN-001', textSnippet: dt.slice(0, 500) };
    await pcAdmin.keyboard.press('Escape');
    await pcAdmin.locator('.el-drawer').filter({ hasText: '轨迹追踪' }).last().waitFor({ state: 'hidden', timeout: 6000 }).catch(() => {});
    await sleep(500);
    return '抽屉含 2 秒轮询 / 56%（9/16）/ DRN-001 / 任务 / 时间线 / 模拟声明';
  });

  await step('工作台「到达上空 · 开始降落」→ 无人机/任务 LANDING、订单仍 DELIVERING（轨迹 11/16=69%）；再「确认送达」→ 订单 DELIVERED、无人机 RETURNING', async () => {
    await pcAdmin.locator('.advance-btn').first().click();
    await confirmBox(pcAdmin, '到达上空 · 开始降落');
    await waitSelText(pcAdmin, '.advance-btn', '确认送达', 12000);
    const t1 = await api('GET', `/orders/${createdId}/tracking`, apiTok.admin);
    eq(t1.orderStatus, 'DELIVERING', '降落阶段 orderStatus'); eq(t1.drone.status, 'LANDING', 'drone.status'); eq(t1.traveled.length, 11, 'traveled=11'); eq(t1.progressPercent, 69, 'progress 69');
    near(t1.drone.batteryPercent, 72.95, 0.06, '电量约 72.95');
    await pcAdmin.locator('.advance-btn').first().click();
    await confirmBox(pcAdmin, '确认送达');
    await waitSelText(pcAdmin, '.advance-btn', '确认返航到位', 12000);
    const t2 = await api('GET', `/orders/${createdId}/tracking`, apiTok.admin);
    eq(t2.orderStatus, 'DELIVERED', '送达后 orderStatus'); eq(t2.drone.status, 'RETURNING', '送达后 drone.status'); eq(t2.traveled.length, 11, '送达不追加轨迹点');
    await waitHero(mobile, '无人机返航中', 14000);
    await mobile.locator('.od-bar').getByRole('button', { name: /确认收货/ }).waitFor({ timeout: 8000 });
    report.checks.landingAndDelivered = { landing: { drone: 'LANDING', traveled: 11, progress: 69, battery: t1.drone.batteryPercent }, delivered: { order: 'DELIVERED', drone: 'RETURNING' }, mobileHero: '无人机返航中' };
    return 'LANDING 11/16=69%（电量约 72.95%）→ DELIVERED/RETURNING；点餐平台看到返航中与确认收货';
  });

  /* ======================= [4] 点餐平台：确认收货 → 评价 ======================= */
  await step('点餐平台点击「确认收货」→ 弹窗确认 → 订单 COMPLETED、出现「去评价」；截图已送达/完成态', async () => {
    await mobile.locator('.od-bar').getByRole('button', { name: /确认收货/ }).click();
    const dlg = mobile.locator('.van-dialog');
    await dlg.waitFor({ state: 'visible', timeout: 6000 });
    await dlg.locator('.van-dialog__confirm').click();
    await dlg.waitFor({ state: 'hidden', timeout: 8000 });
    await waitHero(mobile, '订单已完成', 12000);
    await mobile.locator('.od-bar').getByText('去评价').waitFor({ timeout: 8000 });
    const o = await api('GET', `/orders/${createdId}`, apiTok.customer1);
    eq(o.status, 'COMPLETED', '确认收货后状态'); assert(o.completedAt, 'completedAt 缺失'); eq(o.reviewed, false, '未评价');
    await mobile.evaluate(() => window.scrollTo(0, 0));
    await layout(mobile, 'mobile-order-completed-375');
    report.checks.confirmReceipt = { status: o.status, completedAt: o.completedAt, reviewButton: '去评价' };
    return `COMPLETED @${o.completedAt}；出现「去评价」`;
  });

  await step('点餐平台评价：5 星 + 标签（餐品美味/无人机很酷/配送准时）+ 文字 → 提交 → 已评价；API 复核 rating=5 / tags / reviewed=true；详情出现 5.0 评价卡', async () => {
    await mobile.locator('.od-bar .wg-btn--accent').click();
    await mobile.waitForURL(new RegExp(`/m/review/${createdId}`), { timeout: 10000 });
    await mobile.locator('.review-form').waitFor();
    await layout(mobile, 'mobile-review-375');
    await mobile.locator('.stars__btn').nth(4).click();
    for (const tag of ['餐品美味', '无人机很酷', '配送准时']) await mobile.locator('.review-tag', { hasText: tag }).click();
    const reviewText = 'UI 验收：无人机准时送达，餐品完好，低空配送体验很棒！';
    await mobile.locator('textarea[aria-label="文字评价（选填）"]').fill(reviewText);
    await shot(mobile, 'mobile-04-review-form');
    await mobile.locator('.review-bar__cta').click();
    await mobile.locator('.review-done').waitFor({ timeout: 12000 });
    const o = await api('GET', `/orders/${createdId}`, apiTok.customer1);
    eq(o.reviewed, true, 'reviewed'); assert(o.review && o.review.rating === 5, '评价 rating 应为 5');
    eq((o.review.tags || []).join(','), '餐品美味,无人机很酷,配送准时', '评价 tags');
    eq(o.review.content, reviewText, '评价文字');
    report.checks.review = { id: o.review.id, rating: o.review.rating, tags: o.review.tags, orderId: o.review.orderId, content: o.review.content };
    await sleep(600);
    await shot(mobile, 'mobile-05-review-done');
    await mobile.getByRole('button', { name: /查看订单详情/ }).click();
    await mobile.waitForURL(new RegExp(`/m/orders/${createdId}`), { timeout: 10000 });
    await mobile.locator('.review-card').waitFor({ timeout: 10000 });
    assert((await mobile.locator('.review-card').innerText()).includes('5.0'), '订单详情评价卡未显示 5.0');
    await mobile.evaluate(() => window.scrollTo(0, 0));
    await layout(mobile, 'mobile-order-reviewed-375');
    await shot(mobile, 'mobile-06-order-completed');
    return `Review #${o.review.id} 5★ + 3 标签；已评价订单详情展示 5.0`;
  });

  /* ======================= [5] PC：返航 → 充电完成；机队终态一致 ======================= */
  await step('工作台「确认返航到位」→ CHARGING（16/16=100%，电量约 57.35%）；「充电完成 · 恢复待命」→ 无人机 STANDBY/100%/载重 0/任务 COMPLETED；无合法推进按钮', async () => {
    await waitSelText(pcAdmin, '.advance-btn', '确认返航到位', 12000);
    await pcAdmin.locator('.advance-btn').first().click();
    await confirmBox(pcAdmin, '确认返航到位');
    await waitSelText(pcAdmin, '.advance-btn', '充电完成 · 恢复待命', 12000);
    const t = await api('GET', `/orders/${createdId}/tracking`, apiTok.admin);
    eq(t.drone.status, 'CHARGING', '返航后 drone'); eq(t.task.status, 'CHARGING', '返航后 task'); eq(t.traveled.length, 16, 'traveled=16'); eq(t.progressPercent, 100, 'progress=100');
    near(t.drone.batteryPercent, 57.35, 0.06, '电量约 57.35');
    await pcAdmin.locator('.advance-btn').first().click();
    await confirmBox(pcAdmin, '充电完成 · 恢复待命');
    await pcAdmin.waitForFunction(() => document.querySelectorAll('.advance-btn').length === 0, { timeout: 12000 });
    const t2 = await api('GET', `/orders/${createdId}/tracking`, apiTok.admin);
    eq(t2.drone.status, 'STANDBY', '充电完成后 drone'); eq(t2.drone.batteryPercent, 100, '电量恢复 100'); eq(t2.task.status, 'COMPLETED', '任务 COMPLETED'); eq(t2.allowedEvents.length, 0, '终态 allowedEvents');
    const d = await api('GET', '/admin/drones/1', apiTok.admin);
    eq(d.status, 'STANDBY', 'DRN-001'); eq(d.currentLoadGrams, 0, '载重清零'); assert(d.currentTaskId === null, 'currentTaskId 清空');
    report.checks.returnAndCharge = { chargingBattery: t.drone.batteryPercent, finalDrone: d.status, finalBattery: d.batteryPercent, finalTask: t2.task.status };
    return `CHARGING 16/16 电量 ${t.drone.batteryPercent}% → STANDBY 100% / 任务 COMPLETED / 无推进按钮`;
  });

  /* ======================= [6] PC：异常登记 → 恢复 → 再登记 → 关闭 ======================= */
  await step('工作台 调度中心异常闭环：待派订单登记异常（必填原因）→ EXCEPTION 可恢复 →「恢复为待派单」→ READY 重新出现候选 → 再次登记异常 →「关闭异常并取消订单」→ CANCELLED + 模拟退款', async () => {
    const pending = await api('GET', '/admin/dispatch/pending', apiTok.admin);
    assert(pending.length >= 1, '待派队列为空，无法执行异常闭环');
    excId = pending[0].id; excNo = pending[0].orderNo;
    await pcAdmin.locator('.qp-tab').filter({ hasText: '待派订单' }).click();
    await sleep(500);
    const item = pcAdmin.locator('.queue-item').filter({ hasText: excNo }).first();
    await item.waitFor({ timeout: 10000 });
    await item.click();
    await pcAdmin.locator('.cand-panel').waitFor();
    await sleep(700);
    // 第一次登记异常（READY → EXCEPTION，可恢复）
    await pcAdmin.getByRole('button', { name: '登记异常', exact: false }).click();
    const dlg = pcAdmin.locator('.el-dialog').filter({ hasText: '登记配送异常' }).last();
    await dlg.waitFor({ state: 'visible', timeout: 6000 });
    await pcAdmin.locator('#exception-reason').fill('UI 验收：天气突变，暂停飞行');
    await dlg.getByRole('button', { name: '确认登记异常', exact: false }).click();
    await pcAdmin.locator('.exc-panel').waitFor({ state: 'visible', timeout: 10000 });
    await waitSelText(pcAdmin, '.exc-panel', '当前阶段可恢复为待派单', 8000);
    const ex = await api('GET', `/orders/${excId}`, apiTok.admin);
    eq(ex.status, 'EXCEPTION', '登记异常后状态'); eq(ex.exceptionRecoverable, true, 'READY 异常应可恢复');
    await sleep(500);
    await pcAdmin.evaluate(() => window.scrollTo(0, 0));
    await layout(pcAdmin, 'pc-dispatch-exception-1440');
    await shot(pcAdmin, 'pc-10-exception');
    // 恢复为待派单
    await pcAdmin.getByRole('button', { name: '恢复为待派单', exact: false }).click();
    await confirmBox(pcAdmin, '确认恢复');
    await pcAdmin.waitForFunction(() => (document.querySelector('.map-order-strip')?.innerText || '').includes('已出餐/待派单'), { timeout: 12000 });
    await pcAdmin.locator('.cand-panel .cand-card').first().waitFor({ timeout: 12000 });
    const re = await api('GET', `/orders/${excId}`, apiTok.admin);
    eq(re.status, 'READY', '恢复后状态');
    // 第二次登记异常（READY → EXCEPTION）→ 关闭
    await pcAdmin.getByRole('button', { name: '登记异常', exact: false }).click();
    const dlg2 = pcAdmin.locator('.el-dialog').filter({ hasText: '登记配送异常' }).last();
    await dlg2.waitFor({ state: 'visible', timeout: 6000 });
    await pcAdmin.locator('#exception-reason').fill('UI 验收：再次异常，关闭取消');
    await dlg2.getByRole('button', { name: '确认登记异常', exact: false }).click();
    await pcAdmin.locator('.exc-panel').waitFor({ state: 'visible', timeout: 10000 });
    await waitSelText(pcAdmin, '.exc-panel', '当前阶段可恢复为待派单', 8000);
    await pcAdmin.getByRole('button', { name: '关闭异常并取消订单', exact: false }).click();
    await confirmBox(pcAdmin, '确认关闭并取消');
    await pcAdmin.waitForFunction(() => (document.querySelector('.map-order-strip')?.innerText || '').includes('已取消'), { timeout: 12000 });
    await sleep(500);
    const closed = await api('GET', `/orders/${excId}`, apiTok.admin);
    eq(closed.status, 'CANCELLED', '关闭异常后状态'); assert(closed.refundNo && closed.refundNo.startsWith('REFUND-'), '关闭异常应有模拟退款编号');
    const exRow = await api('GET', `/orders/${excId}/tracking`, apiTok.admin);
    assert(exRow.timeline.some((e) => e.event === 'ORDER_EXCEPTION'), '异常时间线缺 ORDER_EXCEPTION');
    report.checks.exceptionFlow = { orderId: excId, orderNo: excNo, stage1: ex.status, recoverable: ex.exceptionRecoverable, reopened: re.status, closed: closed.status, refundNo: closed.refundNo };
    return `#${excId} EXCEPTION(可恢复) → READY → 再异常 → CANCELLED ${closed.refundNo}`;
  });

  /* ======================= [7] PC：审核 / 机队 / 看板 ======================= */
  await step('工作台 商家审核：打开 merchant2「巷口热卤·西区店」待审核抽屉 → 选择通过 + 审核意见 → 提交 → 已通过；API=APPROVED', async () => {
    await openNavigation(pcAdmin);
    await pcAdmin.locator('.app-sidebar a[href="/admin/merchants"]').click();
    await pcAdmin.waitForURL(/\/admin\/merchants/, { timeout: 10000 });
    await pcAdmin.locator('.el-table__body tbody tr').first().waitFor();
    await pcAdmin.locator('.text-action.is-primary').first().waitFor({ timeout: 10000 });
    await pcAdmin.locator('.text-action.is-primary').first().click();
    await pcAdmin.locator('.audit-panel').waitFor({ timeout: 12000 });
    const dt = (await pcAdmin.locator('.el-drawer').innerText()).replace(/\s+/g, ' ');
    assert(dt.includes('巷口热卤·西区店') && dt.includes('通过入驻申请'), '商家审核抽屉内容异常');
    await sleep(400);
    await shot(pcAdmin, 'pc-06-merchant-audit');
    await pcAdmin.locator('.audit-panel .ap-option.is-approve').click();
    await pcAdmin.locator('.audit-panel textarea').fill('UI 验收：资料齐全，同意入驻');
    await pcAdmin.locator('.audit-panel button.el-button--primary').click();
    await pcAdmin.locator('.ad-result.is-approved').waitFor({ timeout: 12000 });
    const m = await api('GET', '/admin/merchants/2', apiTok.admin);
    eq(m.status, 'APPROVED', 'merchant2 审核后状态');
    report.checks.merchantAudit = { merchantId: 2, status: m.status, remark: m.auditRemark || '' };
    await closeAuditDrawer(pcAdmin); // 审核抽屉遮罩会拦截侧栏点击，关闭后再导航
    return `merchant2 → APPROVED（${m.auditRemark || ''}）`;
  });

  await step('工作台 菜品审核：打开「酸梅汤」待审核抽屉 → 通过 + 审核意见 → 提交 → 已通过；API=APPROVED', async () => {
    await openNavigation(pcAdmin);
    await pcAdmin.locator('.app-sidebar a[href="/admin/dishes"]').click();
    await pcAdmin.waitForURL(/\/admin\/dishes/, { timeout: 10000 });
    await pcAdmin.locator('.el-table__body tbody tr').first().waitFor();
    await waitText(pcAdmin, '酸梅汤', 10000);
    const row = pcAdmin.locator('.el-table__body tbody tr').filter({ hasText: '酸梅汤' }).first();
    await row.locator('.text-action.is-primary').click();
    await pcAdmin.locator('.audit-panel').waitFor({ timeout: 12000 });
    const dt = (await pcAdmin.locator('.el-drawer').innerText()).replace(/\s+/g, ' ');
    assert(dt.includes('酸梅汤') && dt.includes('通过菜品审核'), '菜品审核抽屉内容异常');
    await sleep(400);
    await shot(pcAdmin, 'pc-07-dish-audit');
    await pcAdmin.locator('.audit-panel .ap-option.is-approve').click();
    await pcAdmin.locator('.audit-panel textarea').fill('UI 验收：菜品信息完整，同意上架');
    await pcAdmin.locator('.audit-panel button.el-button--primary').click();
    await pcAdmin.locator('.ad-result.is-approved').waitFor({ timeout: 12000 });
    const dl = await api('GET', '/admin/dishes?page=1&size=10&keyword=' + encodeURIComponent('酸梅汤'), apiTok.admin);
    const dish = dl.items.find((x) => x.name === '酸梅汤');
    assert(dish, '未找到酸梅汤'); eq(dish.auditStatus, 'APPROVED', '酸梅汤审核后状态');
    report.checks.dishAudit = { dishId: dish.id, name: dish.name, auditStatus: dish.auditStatus };
    await closeAuditDrawer(pcAdmin);
    return `酸梅汤 #${dish.id} → APPROVED`;
  });

  await step('工作台 机队与机巢：3 座机巢 / 7 架无人机；机巢表与无人机页签真实渲染；截图', async () => {
    await openNavigation(pcAdmin);
    await pcAdmin.locator('.app-sidebar a[href="/admin/fleet"]').click();
    await pcAdmin.waitForURL(/\/admin\/fleet/, { timeout: 10000 });
    await pcAdmin.locator('.fleet-tab').first().waitFor();
    // Wait for the API result, not just the headings rendered before it.
    await pcAdmin.waitForFunction(() => {
      const summary = document.querySelector('main')?.innerText.replace(/\s+/g, ' ') || ''
      return summary.includes('机巢总数 3') && summary.includes('无人机总数 7')
    }, null, { timeout: 10000 });
    const t = (await pcAdmin.locator('main').innerText()).replace(/\s+/g, ' ');
    assert(t.includes('机巢总数 3') && t.includes('无人机总数 7'), `机队汇总异常：${t.slice(0, 200)}`);
    await layout(pcAdmin, 'pc-fleet-1440');
    await shot(pcAdmin, 'pc-08-fleet');
    await pcAdmin.locator('.fleet-tab').filter({ hasText: '无人机机队' }).click();
    await pcAdmin.waitForFunction(() => document.body.innerText.includes('DRN-001') && document.body.innerText.includes('DRN-007'), { timeout: 10000 });
    const t2 = (await pcAdmin.locator('main').innerText()).replace(/\s+/g, ' ');
    assert(t2.includes('DRN-001') && t2.includes('DRN-006'), '无人机列表未展示 DRN-001/DRN-006');
    report.checks.fleet = { nests: 3, drones: 7, droneTabVisible: ['DRN-001', 'DRN-006', 'DRN-007'] };
    return '机巢 3 座 / 无人机 7 架；无人机页签含 DRN-001/006/007';
  });

  await step('工作台 数据看板：5 个 ECharts 画布；指标与 API 一致（18 单 / 完成 7 / 取消 3 / 异常 1）；手动刷新可用；截图', async () => {
    await openNavigation(pcAdmin);
    await pcAdmin.locator('.app-sidebar a[href="/admin/dashboard"]').click();
    await pcAdmin.waitForURL(/\/admin\/dashboard/, { timeout: 10000 });
    await pcAdmin.waitForFunction(() => document.querySelectorAll('canvas').length >= 5, { timeout: 15000 });
    await waitText(pcAdmin, '订单总数', 10000);
    await sleep(1400);
    const d = await api('GET', '/admin/dashboard/overview', apiTok.admin);
    eq(d.overview.totalOrders, 18, 'dashboard totalOrders'); eq(d.overview.completedOrders, 7, 'completedOrders'); eq(d.overview.cancelledOrders, 3, 'cancelledOrders'); eq(d.overview.exceptionOrders, 1, 'exceptionOrders'); eq(d.overview.todayOrders, 10, 'todayOrders');
    const canv = await pcAdmin.locator('canvas').count();
    assert(canv >= 5, `ECharts 画布数 ${canv} < 5`);
    const t = (await pcAdmin.locator('main').innerText()).replace(/\s+/g, ' ');
    assert(t.includes('订单总数 18'), `看板未显示订单总数 18：${t.slice(0, 220)}`);
    assert(t.includes('已完成 7') && t.includes('已取消 3') && t.includes('异常 1'), '看板副标题计数与 API 不一致');
    await layout(pcAdmin, 'pc-dashboard-1440');
    await shot(pcAdmin, 'pc-09-dashboard');
    const before = Date.now();
    await pcAdmin.getByRole('button', { name: '手动刷新', exact: false }).click();
    await sleep(1200);
    const after = await api('GET', '/admin/dashboard/overview', apiTok.admin);
    eq(after.overview.totalOrders, 18, '手动刷新后');
    report.checks.dashboard = { totalOrders: d.overview.totalOrders, completedOrders: d.overview.completedOrders, cancelledOrders: d.overview.cancelledOrders, exceptionOrders: d.overview.exceptionOrders, todayOrders: d.overview.todayOrders, completionRate: d.overview.completionRate, todaySimulatedTurnover: d.overview.todaySimulatedTurnover, averageDeliveryMinutes: d.overview.averageDeliveryMinutes, canvases: canv, refreshWaitMs: Date.now() - before };
    return `画布 ${canv} 个；18/7/3/1，今日 10 单；已完成率 ${d.overview.completionRate}%`;
  });

  await step('控制台与布局终检：工作台页面无横向溢出；点餐页面均无横向溢出/无破图；pageerror=0；console error=0；无 4xx/5xx 响应', async () => {
    const pcBad = report.layouts.filter((x) => x.label.startsWith('pc-') && x.scrollWidth > x.innerWidth + 1);
    const mBad = report.layouts.filter((x) => x.label.startsWith('mobile-') && x.scrollWidth > x.innerWidth + 1);
    eq(pcBad.length, 0, '工作台 横向溢出页面数'); eq(mBad.length, 0, '点餐横向溢出页面数');
    const mobileLayouts = report.layouts.filter((x) => x.label.startsWith('mobile-'));
    assert(mobileLayouts.length >= 6, '点餐布局检查不足 6 页');
    assert(report.console.pageErrors.length === 0, `pageerror: ${JSON.stringify(report.console.pageErrors)}`);
    assert(report.console.consoleErrors.length === 0, `console error: ${JSON.stringify(report.console.consoleErrors)}`);
    assert(report.console.badResponses.length === 0, `HTTP≥400 响应: ${JSON.stringify(report.console.badResponses)}`);
    report.checks.layouts = report.layouts.map((x) => ({ label: x.label, innerWidth: x.innerWidth, scrollWidth: x.scrollWidth }));
    report.checks.console = { pageErrors: 0, consoleErrors: 0, badResponses: 0 };
    report.checks.screenshots = report.screenshots.map((s) => s.file);
    return `工作台 ${report.layouts.filter((x) => x.label.startsWith('pc-')).length} 页 + 点餐 ${mobileLayouts.length} 页 无溢出；0 pageerror / 0 console error / 0 坏响应`;
  });

  report.result = 'PASS';
  console.log(`\n════════════════════════════════════════════════════════════`);
  console.log(`UI SMOKE RESULT: ${report.steps.filter((s) => s.ok).length}/${report.steps.length} steps PASS, 0 failed; screenshots=${report.screenshots.length}; pageErrors=${report.console.pageErrors.length}; consoleErrors=${report.console.consoleErrors.length}; badResponses=${report.console.badResponses.length}`);
  console.log(`JSON: ${JSON_OUT}`);
  console.log(`截图目录：${SHOT_DIR}`);
} catch (e) {
  report.result = 'FAIL';
  try { if (browser) { for (const p of browser.contexts().flatMap((c) => c.pages())) { await p.screenshot({ path: join(SHOT_DIR, `FAIL-${STAMP}-ui-smoke.png`), fullPage: false }).catch(() => {}); } } } catch { /* ignore */ }
  console.error(`\nUI SMOKE FAILED: ${e.message}`);
} finally {
  try { if (browser) await browser.close(); } catch { /* ignore */ }
  saveReport();
}
if (report.result !== 'PASS') process.exit(1);
