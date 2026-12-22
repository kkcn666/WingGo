/* eslint-disable no-console */
/**
 * 翼递 WingGo 移动端 · 真实后端联调脚本（不拦截任何 API）
 *
 * 前置：
 * - winggo-server 新包运行于 8081（Base=http://127.0.0.1:8081/api/v1），演示库为干净 seed；
 * - 开发服务（VITE_API_TARGET=http://127.0.0.1:8081）运行于 5174；
 * - 本机 Chrome；脚本会真实写库（下单/接单/派单/推进/评价/取消/地址 CRUD/入驻申请/注册）。
 *   完成后请重置 winggo 演示库与 Redis winggo:* 缓存（见 BUILD_RESULTS.md §5）。
 *
 * 状态推进由脚本直接调用真实的后端接口（merchant/admin token）完成，模拟商家/管理员在 PC 端的操作；
 * 移动端页面仅通过其自身轮询感知变化，不由脚本注入任何状态。
 */
const path = require('node:path')
const fs = require('node:fs')
const assert = require('node:assert/strict')
const { chromium } = require('playwright-core')

const BASE = process.env.QA_BASE || 'http://127.0.0.1:5174'
const API = process.env.QA_API || 'http://127.0.0.1:8081/api/v1'
const CHROME = process.env.CHROME_PATH || 'C:/Program Files/Google/Chrome/Application/chrome.exe'
const OUT = path.join(__dirname, '..', 'qa-artifacts', 'real')
fs.rmSync(OUT, { recursive: true, force: true })
fs.mkdirSync(OUT, { recursive: true })

const report = {
  kind: 'REAL backend integration (no route interception; writes demo DB)',
  startedAt: new Date().toISOString(),
  base: BASE,
  api: API,
  steps: [],
  screenshots: [],
  checks: {},
  pageErrors: [],
  consoleErrors: [],
  realApi: [],
  failure: null,
}
function writeReport() {
  report.finishedAt = new Date().toISOString()
  fs.writeFileSync(path.join(OUT, 'report.json'), JSON.stringify(report, null, 2), 'utf8')
}

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms))

async function api(method, apiPath, token, body) {
  const headers = {}
  if (body !== undefined) headers['Content-Type'] = 'application/json'
  if (token) headers.Authorization = `Bearer ${token}`
  const res = await fetch(API + apiPath, {
    method,
    headers,
    body: body !== undefined ? JSON.stringify(body) : undefined,
  })
  let json = null
  try { json = await res.json() } catch { /* ignore */ }
  return { http: res.status, code: json?.code, message: json?.message, data: json?.data }
}
function must(res, label) {
  if (!res || res.code !== 0) {
    throw new Error(`${label} 失败: HTTP ${res?.http} code=${res?.code} message=${res?.message}`)
  }
  return res.data
}
async function apiLogin(account) {
  const data = must(await api('POST', '/auth/login', null, { account, password: 'WingGo@2026' }), `${account} 登录`)
  return data.token
}

let browser
let page
let adminToken = ''
let merchantToken = ''
let customerToken = ''
const net = { tracking: {}, list: 0 }
let createPayload = null

function writeHead() {
  fs.mkdirSync(path.join(OUT, '..', 'logs'), { recursive: true })
}

async function shot(name) {
  await page.waitForTimeout(220)
  await page.screenshot({ path: path.join(OUT, `${name}.png`) })
  report.screenshots.push(`${name}.png`)
}

async function checkLayout(label) {
  const result = await page.evaluate(() => {
    const doc = document.documentElement
    const imgs = [...document.images]
    return {
      innerWidth: window.innerWidth,
      scrollWidth: Math.max(doc.scrollWidth, document.body.scrollWidth),
      appWidth: Math.round(document.getElementById('app')?.getBoundingClientRect().width || 0),
      imageCount: imgs.length,
      brokenImages: imgs.filter((i) => i.complete && i.naturalWidth === 0).map((i) => i.getAttribute('src')),
      title: document.title,
    }
  })
  report.checks[label] = result
  assert.ok(result.scrollWidth <= result.innerWidth + 1, `${label}: 横向溢出 ${JSON.stringify(result)}`)
  assert.equal(result.brokenImages.length, 0, `${label}: 图片加载失败 ${JSON.stringify(result.brokenImages)}`)
  return result
}

async function waitHeroTitle(text, timeout = 10000) {
  await page.waitForFunction(
    (target) => document.querySelector('.track-hero__title')?.textContent?.includes(target),
    text,
    { timeout },
  )
}

async function step(name, fn) {
  const started = Date.now()
  try {
    await fn()
    report.steps.push({ name, ok: true, ms: Date.now() - started })
    console.log(`  ✓ ${name}`)
  } catch (error) {
    report.steps.push({ name, ok: false, ms: Date.now() - started, error: String(error.message || error).slice(0, 800) })
    console.error(`  ✗ ${name}: ${error.message || error}`)
    throw error
  }
}

async function run() {
  writeHead()
  adminToken = await apiLogin('admin')
  merchantToken = await apiLogin('merchant1')
  customerToken = await apiLogin('customer1')
  assert.ok(adminToken && merchantToken && customerToken, '演示账号 admin / merchant1 / customer1 登录失败')

  browser = await chromium.launch({ executablePath: CHROME, headless: true })
  const context = await browser.newContext({
    viewport: { width: 375, height: 812 },
    deviceScaleFactor: 2,
    isMobile: true,
    hasTouch: true,
    locale: 'zh-CN',
    timezoneId: 'Asia/Shanghai',
  })
  page = await context.newPage()
  page.setDefaultTimeout(15000)
  page.setDefaultNavigationTimeout(25000)

  page.on('console', (msg) => {
    if (msg.type() === 'error') report.consoleErrors.push(msg.text().slice(0, 500))
  })
  page.on('pageerror', (err) => report.pageErrors.push(String(err.message || err).slice(0, 800)))
  page.on('request', (req) => {
    const u = new URL(req.url())
    if (!u.pathname.startsWith('/api/v1/')) return
    report.realApi.push(`${req.method()} ${u.pathname}${u.search}`)
    if (req.method() === 'POST' && u.pathname === '/api/v1/orders') {
      try { createPayload = JSON.parse(req.postData() || '{}') } catch { /* ignore */ }
    }
    const m = /^\/api\/v1\/orders\/(\d+)\/tracking$/.exec(u.pathname)
    if (m) net.tracking[m[1]] = (net.tracking[m[1]] || 0) + 1
    if (req.method() === 'GET' && u.pathname === '/api/v1/orders') net.list += 1
  })

  let createdId = 0
  let cancelId = 0

  console.log('\n[1] 真实登录 / 路由守卫 redirect')
  await step('未登录访问 /orders → /login?redirect → 演示账号登录 → 回 /orders（真实鉴权）', async () => {
    await page.goto(`${BASE}/orders`, { waitUntil: 'domcontentloaded' })
    await page.waitForURL(/\/login\?redirect=(%2F|\/)orders/, { timeout: 12000 })
    await page.locator('#login-account').waitFor()
    await page.getByRole('button', { name: /一键填入/ }).click()
    await page.locator('button[type="submit"]').click()
    await page.waitForURL('**/orders', { timeout: 15000 })
    await page.locator('.order-card').first().waitFor()
    const text = await page.locator('.orders-page').innerText()
    assert.ok(text.includes('我的订单'))
    assert.ok((await page.locator('.order-card').count()) >= 5, '真实订单应加载（customer1 有 8 单）')
    assert.ok(text.includes('云栈轻食·东区店'))
    const token = await page.evaluate(() => localStorage.getItem('winggo_mobile_token'))
    assert.ok(token && token.split('.').length === 3, '真实 JWT 应已保存')
    report.checks.login = { tokenSegments: token.split('.').length, orderCards: await page.locator('.order-card').count() }
  })

  console.log('\n[2] 真实首页 / 搜索 / 分类')
  await step('真实首页（1 商家 7 菜）加载、图片与无溢出；搜索卷饼→3；分类鲜榨饮品→2', async () => {
    await page.goto(`${BASE}/home`, { waitUntil: 'domcontentloaded' })
    await page.locator('.dish-card').first().waitFor()
    assert.equal(await page.locator('.merchant-pill').count(), 2) // 全部 + 1 家已审核
    assert.equal(await page.locator('.dish-card').count(), 7)
    const layout = await checkLayout('real-home-375')
    assert.ok(layout.imageCount > 0)
    assert.ok((await page.locator('.home-page, .home').first().innerText()).includes('云栈轻食·东区店'))
    await shot('01-home-375')

    const search = page.locator('.search-box input')
    await search.fill('卷饼')
    await page.waitForFunction(() => document.querySelectorAll('.dish-card').length === 3)
    assert.ok((await page.locator('.dish-list').innerText()).includes('黑椒牛肉卷饼'))
    assert.ok((await page.locator('.dish-list').innerText()).includes('双人轻食拼盘'))
    await page.locator('.search-box__clear').click()
    await page.waitForFunction(() => document.querySelectorAll('.dish-card').length === 7)
    await page.locator('.cat-chip', { hasText: '鲜榨饮品' }).click()
    await page.waitForFunction(() => document.querySelectorAll('.dish-card').length === 2)
    assert.ok((await page.locator('.dish-list').innerText()).includes('羽衣甘蓝青柠汁'))
    await page.locator('.cat-chip', { hasText: '全部' }).click()
    await page.waitForFunction(() => document.querySelectorAll('.dish-card').length === 7)
  })

  console.log('\n[3] 真实加购 + 结算 + requestId 下单')
  await step('菜品详情加购 2 份 → 购物车 → 结算选地址/备注 → 真实创建订单', async () => {
    await page.goto(`${BASE}/dish/1`, { waitUntil: 'domcontentloaded' })
    await page.locator('.dish-title').waitFor()
    assert.equal((await page.locator('.dish-title').innerText()).trim(), '香煎鸡胸能量碗')
    await checkLayout('real-dish-375')
    await shot('02-dish-detail-375')
    await page.locator('button[aria-label="增加购买数量"]').click()
    await page.locator('.dish-bar__cta').click()
    await page.waitForFunction(() => document.querySelector('.dish-cart-btn .wg-badge')?.textContent?.trim() === '2')
    await page.locator('.dish-cart-btn').click()
    await page.waitForURL('**/cart')
    await page.locator('.cart-item').first().waitFor()
    await checkLayout('real-cart-375')
    await page.waitForTimeout(2100)
    await shot('03-cart-375')
    await page.locator('.cart-bar__cta').click()
    await page.waitForURL('**/checkout')
    await page.locator('.address-card').waitFor()

    assert.ok((await page.locator('.address-card').innerText()).includes('东区 3 号学生公寓 412 室'))
    await page.locator('.address-card').click()
    await page.locator('.picker-address').first().waitFor()
    await page.locator('.picker-address', { hasText: '图书馆南门 1 号取餐点' }).click()
    await page.locator('.sheet').waitFor({ state: 'hidden' })
    assert.ok((await page.locator('.address-card').innerText()).includes('图书馆南门 1 号取餐点'))
    await page.locator('#checkout-remark').fill('真实联调：少辣，谢谢！')
    await checkLayout('real-checkout-375')
    await shot('04-checkout-375')

    createPayload = null
    await page.locator('.checkout-bar__cta').click()
    await page.waitForURL(/\/orders\/\d+(\?.*)?$/, { timeout: 15000 })
    createdId = Number(/\/orders\/(\d+)/.exec(page.url())[1])
    report.checks.createdOrderId = createdId
    await page.locator('.track-hero').waitFor()
    await page.locator('.od-created').waitFor()
    assert.ok((await page.locator('.od-created').innerText()).includes('下单成功 · 模拟支付已完成'))
    assert.ok((await page.locator('.track-hero__title').innerText()).includes('等待商家接单'))

    assert.ok(createPayload, '应捕获到真实的 POST /orders 请求体')
    report.checks.createPayload = createPayload
    assert.deepEqual(createPayload.items, [{ dishId: 1, quantity: 2 }])
    assert.equal(createPayload.addressId, 2)
    assert.equal(createPayload.remark, '真实联调：少辣，谢谢！')
    assert.ok(createPayload.requestId && createPayload.requestId.length <= 64 && createPayload.requestId.startsWith('wg-'))

    const detail = must(await api('GET', `/orders/${createdId}`, customerToken), '读取新订单')
    report.checks.createdOrder = {
      id: detail.id, orderNo: detail.orderNo, status: detail.status, totalAmount: detail.totalAmount,
      productAmount: detail.productAmount, deliveryFee: detail.deliveryFee, itemCount: detail.itemCount,
      receiverAddress: detail.receiverAddress, remark: detail.remark, payStatus: detail.payStatus,
      paymentNo: detail.paymentNo, availableActions: detail.availableActions,
    }
    assert.equal(detail.status, 'WAIT_ACCEPT')
    assert.equal(detail.totalAmount, 53.6)
    assert.equal(detail.productAmount, 53.6)
    assert.equal(detail.deliveryFee, 0)
    assert.equal(detail.receiverAddress, '图书馆南门 1 号取餐点')
    assert.equal(detail.remark, '真实联调：少辣，谢谢！')
    assert.equal(detail.payStatus, 'SIMULATED_PAID')
    assert.equal(detail.availableActions.cancel, true)
    assert.equal(detail.items[0].quantity, 2)
    await checkLayout('real-order-created-375')
    await page.waitForTimeout(2300)
    await shot('05-order-created-375')
  })

  console.log('\n[4] 真实状态推进 → 移动端页面轮询感知 + 追踪地图 + hidden 暂停/终态停止')
  await step('商家接单+出餐 → 管理员派单 → START_DELIVERY → BEGIN_LANDING → CONFIRM_DELIVERED，页面逐阶段更新', async () => {
    // 先单独验证「商家接单」阶段能被移动端轮询看到
    const accepted = must(await api('POST', `/merchant/orders/${createdId}/accept`, merchantToken), '商家接单')
    assert.equal(accepted.status, 'ACCEPTED')
    await waitHeroTitle('商家备餐中')
    const ready = must(await api('POST', `/merchant/orders/${createdId}/ready`, merchantToken), '商家出餐')
    assert.equal(ready.status, 'READY')
    await waitHeroTitle('等待无人机派单')

    const dispatch = must(await api('POST', `/admin/dispatch/orders/${createdId}/auto`, adminToken, {}), '自动派单')
    report.checks.dispatch = { success: dispatch.success, idempotent: dispatch.idempotent, droneCode: dispatch.droneCode, taskNo: dispatch.taskNo }
    assert.equal(dispatch.success, true)
    await waitHeroTitle('无人机装载中')
    await page.locator('.drone-card__code').waitFor()
    assert.ok((await page.locator('.drone-card__code').innerText()).trim().startsWith('DRN-'))
    assert.ok((await page.locator('.od-bar').innerText()).includes('取消订单'), 'ASSIGNED/LOADING 阶段应仍可取消')

    const started = must(await api('POST', `/admin/orders/${createdId}/delivery/advance`, adminToken, { event: 'START_DELIVERY' }), 'START_DELIVERY')
    assert.equal(started.status, 'DELIVERING')
    await waitHeroTitle('无人机配送中')
    await page.waitForTimeout(600)
    const mapState = await page.evaluate(() => ({
      route: document.querySelectorAll('.dmap__route').length,
      traveled: document.querySelectorAll('.dmap__traveled').length,
      current: document.querySelectorAll('.dmap__current').length,
      markers: document.querySelectorAll('.dmap__marker-glyph').length,
      legend: [...document.querySelectorAll('.dmap__legend-item')].map((e) => e.textContent.trim()),
      progress: document.querySelector('.track-hero__ring-value')?.textContent?.trim() || '',
      battery: document.querySelector('.drone-card__battery-head strong')?.textContent?.trim() || '',
      cancelVisible: Boolean(document.querySelector('.od-bar .wg-btn--danger')),
    }))
    report.checks.deliveringMap = mapState
    assert.equal(mapState.route, 1)
    assert.equal(mapState.traveled, 1)
    assert.equal(mapState.current, 1)
    assert.equal(mapState.markers, 3)
    assert.equal(mapState.legend.length, 6)
    assert.equal(mapState.cancelVisible, false, 'DELIVERING 后不应显示取消按钮')
    const tracking = must(await api('GET', `/orders/${createdId}/tracking`, customerToken), '读取 tracking')
    report.checks.trackingAtDelivering = {
      phase: tracking.phase, phaseLabel: tracking.phaseLabel, routePoints: tracking.route.length,
      traveledPoints: tracking.traveled.length, progressPercent: tracking.progressPercent,
      currentPosition: tracking.currentPosition, estimatedMinutesRemaining: tracking.estimatedMinutesRemaining,
      droneCode: tracking.drone?.code, droneStatus: tracking.drone?.status, batteryPercent: tracking.drone?.batteryPercent,
      taskStatus: tracking.task?.status,
    }
    assert.equal(tracking.route.length, 16)
    assert.ok(tracking.traveled.length > 0)
    assert.ok(tracking.currentPosition && typeof tracking.currentPosition.x === 'number')
    await page.evaluate(() => window.scrollTo(0, 0))
    await checkLayout('real-order-delivering-375')
    await shot('06-order-delivering-top-375')
    await page.locator('.od-map-card').scrollIntoViewIfNeeded()
    await page.waitForTimeout(350)
    await shot('06-order-map-375')

    // 真实 2 秒轮询：跟踪请求计数应增长
    const beforePoll = net.tracking[createdId] || 0
    await page.waitForTimeout(2500)
    const afterPoll = net.tracking[createdId] || 0
    assert.ok(afterPoll > beforePoll, `真实 tracking 轮询应增长（${beforePoll} → ${afterPoll}）`)

    // 真实页面隐藏暂停 / 恢复
    await page.evaluate(() => {
      Object.defineProperty(document, 'hidden', { configurable: true, get: () => true })
      document.dispatchEvent(new Event('visibilitychange'))
    })
    await page.waitForTimeout(400)
    const hiddenStart = net.tracking[createdId] || 0
    await page.waitForTimeout(2500)
    const hiddenEnd = net.tracking[createdId] || 0
    assert.equal(hiddenEnd, hiddenStart, `hidden 期间不应轮询（${hiddenStart} → ${hiddenEnd}）`)
    await page.evaluate(() => {
      delete document.hidden
      document.dispatchEvent(new Event('visibilitychange'))
    })
    await page.waitForTimeout(1100)
    const visibleAgain = net.tracking[createdId] || 0
    assert.ok(visibleAgain > hiddenEnd, `恢复可见后应立即刷新（${hiddenEnd} → ${visibleAgain}）`)
    report.checks.realPolling = { beforePoll, afterPoll, hiddenStart, hiddenEnd, visibleAgain }

    // BEGIN_LANDING（订单仍 DELIVERING，phase 变为 LANDING）
    must(await api('POST', `/admin/orders/${createdId}/delivery/advance`, adminToken, { event: 'BEGIN_LANDING' }), 'BEGIN_LANDING')
    await waitHeroTitle('无人机降落中')

    // CONFIRM_DELIVERED → DELIVERED / RETURNING，底部出现确认收货
    must(await api('POST', `/admin/orders/${createdId}/delivery/advance`, adminToken, { event: 'CONFIRM_DELIVERED' }), 'CONFIRM_DELIVERED')
    await waitHeroTitle('无人机返航中')
    await page.locator('.od-bar').getByRole('button', { name: /确认收货/ }).waitFor()
    const delivered = must(await api('GET', `/orders/${createdId}`, customerToken), '读取 DELIVERED 订单')
    assert.equal(delivered.status, 'DELIVERED')
    assert.equal(delivered.drone.status, 'RETURNING')
    await page.evaluate(() => window.scrollTo(0, 0))
    await shot('06-order-delivered-375')
  })

  await step('真实确认收货 → COMPLETED → 轮询停止 → 真实评价提交 → 已评价', async () => {
    await page.locator('.od-bar').getByRole('button', { name: /确认收货/ }).click()
    const dialog = page.locator('.van-dialog')
    await dialog.waitFor()
    await dialog.locator('.van-dialog__confirm').click()
    await dialog.waitFor({ state: 'hidden' })
    await waitHeroTitle('订单已完成')
    await page.locator('.od-bar').getByText('去评价').waitFor()
    const completed = must(await api('GET', `/orders/${createdId}`, customerToken), '读取 COMPLETED 订单')
    assert.equal(completed.status, 'COMPLETED')
    assert.ok(completed.completedAt)
    assert.equal(completed.availableActions.review, true)

    // 终态停止轮询：等确认后一次额外刷新结束，再观察 2.6 秒
    await page.waitForTimeout(700)
    const settled = net.tracking[createdId] || 0
    await page.waitForTimeout(2600)
    const afterStop = net.tracking[createdId] || 0
    assert.equal(afterStop, settled, `COMPLETED 后不应继续轮询（${settled} → ${afterStop}）`)
    report.checks.terminalStop = { settled, afterStop }
    await page.evaluate(() => window.scrollTo(0, 0))
    await shot('06-order-completed-375')

    await page.locator('.od-bar .wg-btn--accent').click()
    await page.waitForURL(`**/review/${createdId}`)
    await page.locator('.review-form').waitFor()
    await checkLayout('real-review-form-375')
    await shot('07-review-form-375')
    await page.locator('.stars__btn').nth(3).click()
    await page.locator('.review-tag', { hasText: '餐品美味' }).click()
    await page.locator('.review-tag', { hasText: '无人机很酷' }).click()
    await page.locator('.review-tag', { hasText: '配送准时' }).click()
    await page.locator('textarea[aria-label="文字评价（选填）"]').fill('真实后端联调：轻食新鲜，无人机准时送到宿舍楼下，体验很酷！')
    await page.locator('.review-bar__cta').click()
    await page.locator('.review-done').waitFor({ timeout: 12000 })
    const reviewed = must(await api('GET', `/orders/${createdId}`, customerToken), '读取已评价订单')
    assert.ok(reviewed.review, '真实订单应包含 review')
    assert.equal(reviewed.review.rating, 4)
    assert.deepEqual(reviewed.review.tags, ['餐品美味', '无人机很酷', '配送准时'])
    assert.equal(reviewed.reviewed, true)
    report.checks.review = { id: reviewed.review.id, rating: reviewed.review.rating, tags: reviewed.review.tags, orderId: reviewed.review.orderId }
    await page.waitForTimeout(2300)
    await checkLayout('real-review-done-375')
    await shot('07-review-done-375')
    await page.getByRole('button', { name: /查看订单详情/ }).click()
    await page.waitForURL(`**/orders/${createdId}`)
    await page.locator('.review-card').waitFor()
    assert.ok((await page.locator('.review-card').innerText()).includes('4.0'))
    await page.waitForTimeout(400)
    await shot('07-order-reviewed-375')
  })

  console.log('\n[5] 真实取消订单（第二单）')
  await step('再下真实订单（青柠汁 ×1）→ 取消（原因）→ CANCELLED + 模拟退款编号', async () => {
    await page.goto(`${BASE}/dish/5`, { waitUntil: 'domcontentloaded' })
    await page.locator('.dish-title').waitFor()
    assert.equal((await page.locator('.dish-title').innerText()).trim(), '羽衣甘蓝青柠汁')
    await page.locator('.dish-bar__cta').click()
    await page.waitForFunction(() => document.querySelector('.dish-cart-btn .wg-badge')?.textContent?.trim() === '1')
    await page.locator('.dish-cart-btn').click()
    await page.waitForURL('**/cart')
    await page.locator('.cart-bar__cta').click()
    await page.waitForURL('**/checkout')
    await page.locator('.address-card').waitFor()
    await page.locator('.checkout-bar__cta').click()
    await page.waitForURL(/\/orders\/\d+(\?.*)?$/, { timeout: 15000 })
    cancelId = Number(/\/orders\/(\d+)/.exec(page.url())[1])
    report.checks.cancelOrderId = cancelId
    await waitHeroTitle('等待商家接单')
    await page.locator('.od-bar').getByRole('button', { name: /取消订单/ }).click()
    await page.locator('.sheet').waitFor()
    await shot('08-cancel-sheet-375')
    await page.locator('.cancel-chip', { hasText: '临时有事' }).click()
    await page.locator('.sheet__foot .wg-btn--danger-solid').click()
    await waitHeroTitle('订单已取消')
    const cancelled = must(await api('GET', `/orders/${cancelId}`, customerToken), '读取已取消订单')
    assert.equal(cancelled.status, 'CANCELLED')
    assert.ok(cancelled.cancelReason && cancelled.cancelReason.includes('临时有事'), `取消原因: ${cancelled.cancelReason}`)
    assert.ok(cancelled.refundNo, '应生成模拟退款编号')
    assert.ok((await page.locator('.od-page').innerText()).includes('模拟退款编号'))
    report.checks.cancelledOrder = { id: cancelId, status: cancelled.status, cancelReason: cancelled.cancelReason, refundNo: cancelled.refundNo, cancelledAt: cancelled.cancelledAt }
    await page.waitForTimeout(2200)
    await page.evaluate(() => window.scrollTo(0, 0))
    await shot('08-order-cancelled-375')
  })

  console.log('\n[6] 真实订单列表 / Tab / 轮询')
  await step('真实订单列表：全部/进行中/已完成/已取消/异常筛选；进行中 2 秒轮询，已完成不轮询', async () => {
    await page.goto(`${BASE}/orders`, { waitUntil: 'domcontentloaded' })
    await page.locator('.order-card').first().waitFor()
    await checkLayout('real-orders-375')
    const allText = await page.locator('.orders-page').innerText()
    assert.ok(allText.includes('云栈轻食·东区店'))
    assert.ok(allText.includes('每 2 秒自动刷新'))
    await shot('09-orders-all-375')

    await page.waitForTimeout(500)
    const before = net.list
    await page.waitForTimeout(2600)
    const after = net.list
    assert.ok(after > before, `真实列表进行中应轮询（${before} → ${after}）`)

    await page.locator('.orders-tab', { hasText: '已完成' }).click()
    await page.locator('.order-card').first().waitFor()
    await page.waitForTimeout(900)
    const c1 = net.list
    await page.waitForTimeout(2500)
    const c2 = net.list
    assert.equal(c2, c1, `已完成 Tab 不应轮询（${c1} → ${c2}）`)
    assert.ok((await page.locator('.order-card').first().innerText()).includes('已完成'))
    await shot('09-orders-completed-375')

    await page.locator('.orders-tab', { hasText: '已取消' }).click()
    await page.locator('.order-card').first().waitFor()
    assert.ok((await page.locator('.order-card').first().innerText()).includes('已取消'))
    assert.equal(await page.locator('.order-card').count(), 1)

    await page.locator('.orders-tab', { hasText: '异常' }).click()
    await page.locator('.order-card').first().waitFor()
    assert.ok((await page.locator('.order-card').first().innerText()).includes('异常'))
    assert.ok((await page.locator('.order-card').first().innerText()).includes('WG202612190011'))

    await page.locator('.orders-tab', { hasText: '进行中' }).click()
    await page.locator('.order-card').first().waitFor()
    assert.ok((await page.locator('.orders-page').innerText()).includes('每 2 秒自动刷新'))
    report.checks.ordersListPolling = { allBefore: before, allAfter: after, completedC1: c1, completedC2: c2 }
  })

  console.log('\n[7] 真实种子订单：DELIVERED+充电 / EXCEPTION')
  await step('真实订单 #8（DELIVERED + 充电中 + 确认收货按钮）与 #11（EXCEPTION）详情', async () => {
    await page.goto(`${BASE}/orders/8`, { waitUntil: 'domcontentloaded' })
    await page.locator('.track-hero').waitFor()
    await page.locator('.dmap').waitFor()
    const t8 = await page.locator('.track-hero').innerText()
    report.checks.order8 = { hero: t8.replace(/\s+/g, ' ').slice(0, 160) }
    assert.ok(t8.includes('已送达'))
    assert.ok(t8.includes('无人机充电中'), `#8 hero 应为充电中: ${t8.replace(/\s+/g, ' ')}`)
    await page.locator('.od-bar').getByRole('button', { name: /确认收货/ }).waitFor()
    assert.ok((await page.locator('.drone-card').innerText()).includes('DRN-005'))
    await checkLayout('real-order8-375')
    await shot('12-order8-delivered-charging-375')

    await page.goto(`${BASE}/orders/11`, { waitUntil: 'domcontentloaded' })
    await page.locator('.track-hero').waitFor()
    const t11 = await page.locator('.track-hero').innerText()
    report.checks.order11 = { hero: t11.replace(/\s+/g, ' ').slice(0, 160) }
    assert.ok(t11.includes('订单异常处理中'), `#11 hero 应为异常: ${t11.replace(/\s+/g, ' ')}`)
    await page.locator('.od-stepper').waitFor()
    await shot('12-order11-exception-375')
  })

  console.log('\n[8] 真实地址 CRUD / 个人中心 / 商家入驻申请')
  await step('真实地址：新增（北门驿站）→ 设为默认 → 编辑 → 删除', async () => {
    await page.goto(`${BASE}/address`, { waitUntil: 'domcontentloaded' })
    await page.locator('.address-card').first().waitFor()
    assert.equal(await page.locator('.address-card').count(), 3)
    await checkLayout('real-address-375')
    await shot('10-address-list-375')

    await page.locator('.address-bar .wg-btn').click()
    await page.locator('.sheet').waitFor()
    await shot('10-address-form-375')
    await page.locator('input[placeholder="请输入收货人姓名"]').fill('联调测试')
    await page.locator('input[placeholder="请输入 11 位手机号"]').fill('13800000009')
    await page.locator('textarea[placeholder^="如：东区"]').fill('联调测试地址 1 号')
    await page.locator('.loc-chip', { hasText: '北门驿站' }).click()
    await page.locator('.sheet__foot .wg-btn--primary').click()
    await page.locator('.sheet').waitFor({ state: 'hidden' })
    const newCard = page.locator('.address-card', { hasText: '联调测试' })
    await newCard.waitFor()
    assert.equal(await page.locator('.address-card').count(), 4)

    await newCard.getByRole('button', { name: /设为默认/ }).click()
    await page.waitForFunction(() =>
      [...document.querySelectorAll('.address-card')].some((el) => el.textContent.includes('联调测试') && el.classList.contains('is-default')),
    )
    let list = must(await api('GET', '/addresses', customerToken), '读取地址列表')
    // 后端按 docs/04 约定 isDefault 返回 1/0（非 boolean）；移动端已在 src/api/addresses.ts 归一化，
    // 这里直接走真实 API 的断言按真值判断并记录原始类型。
    const testAddr = list.find((a) => a.receiverName === '联调测试')
    assert.ok(testAddr, '新增地址应出现在真实地址列表中')
    assert.equal(Boolean(testAddr.isDefault), true)
    report.checks.addressIsDefaultRaw = { value: testAddr.isDefault, type: typeof testAddr.isDefault }

    await newCard.getByRole('button', { name: /编辑/ }).click()
    await page.locator('.sheet').waitFor()
    await page.locator('textarea[placeholder^="如：东区"]').fill('联调测试地址 2 号')
    await page.locator('.sheet__foot .wg-btn--primary').click()
    await page.locator('.sheet').waitFor({ state: 'hidden' })
    await page.locator('.address-card', { hasText: '联调测试地址 2 号' }).waitFor()

    const edited = page.locator('.address-card', { hasText: '联调测试' })
    await edited.getByRole('button', { name: /删除/ }).click()
    const dialog = page.locator('.van-dialog')
    await dialog.waitFor()
    await dialog.locator('.van-dialog__confirm').click()
    await dialog.waitFor({ state: 'hidden' })
    await page.waitForFunction(() => document.querySelectorAll('.address-card').length === 3)
    list = must(await api('GET', '/addresses', customerToken), '删除后读取地址列表')
    assert.equal(list.some((a) => a.receiverName === '联调测试'), false)
    assert.equal(list.length, 3)
    report.checks.addressCrud = { afterDelete: list.map((a) => `${a.id}:${a.receiverName}:${a.isDefault ? 'D' : '-'}`) }
  })

  await step('真实个人中心 + 商家入驻申请（PENDING）', async () => {
    await page.goto(`${BASE}/profile`, { waitUntil: 'domcontentloaded' })
    await page.locator('.profile-user__name').waitFor()
    await checkLayout('real-profile-375')
    const pt = await page.locator('.profile-page').innerText()
    assert.ok(pt.includes('林小满'))
    assert.ok(pt.includes('138****0001'))
    assert.ok(pt.includes('消费者'))
    assert.ok(pt.includes('模拟说明'))
    await shot('11-profile-375')

    await page.locator('.profile-tile', { hasText: '商家入驻申请' }).click()
    await page.waitForURL('**/merchant-apply')
    await page.locator('#apply-shop-name').waitFor()
    await shot('11-merchant-apply-form-375')
    await page.locator('#apply-shop-name').fill('联调测试小店')
    await page.locator('#apply-contact-name').fill('周小翼')
    await page.locator('#apply-phone').fill('13900000009')
    await page.locator('#apply-hours').fill('09:00-20:00')
    await page.locator('textarea[placeholder^="例如：东区食堂"]').fill('北门驿站 A 座')
    await page.locator('.loc-chip', { hasText: '北门驿站' }).click()
    await page.locator('#apply-desc').fill('真实联调测试店铺，请忽略。')
    await page.locator('.apply-bar__cta').click()
    await page.locator('.apply-status').waitFor()
    assert.ok((await page.locator('.apply-status').innerText()).includes('等待平台审核'))
    const mine = must(await api('GET', '/merchant-applications/mine', customerToken), '读取入驻申请')
    assert.equal(mine.status, 'PENDING')
    assert.equal(mine.shopName, '联调测试小店')
    report.checks.merchantApplication = { id: mine.id, shopName: mine.shopName, status: mine.status, pickupX: mine.pickupX, pickupY: mine.pickupY }
    await page.waitForTimeout(2300)
    await shot('11-merchant-apply-pending-375')

    await page.goto(`${BASE}/profile`, { waitUntil: 'domcontentloaded' })
    await page.locator('.profile-logout').waitFor()
    await page.locator('.profile-logout').click()
    const dialog = page.locator('.van-dialog')
    await dialog.waitFor()
    await dialog.locator('.van-dialog__confirm').click()
    await page.waitForURL('**/login', { timeout: 12000 })
    assert.equal(await page.evaluate(() => localStorage.getItem('winggo_mobile_token')), null)
  })

  console.log('\n[9] 真实注册（新消费者，自动登录）')
  await step('新浏览器上下文注册 qamobile01 → 自动登录进入首页', async () => {
    const ctx = await browser.newContext({ viewport: { width: 375, height: 812 }, deviceScaleFactor: 2, isMobile: true, hasTouch: true, locale: 'zh-CN' })
    const p = await ctx.newPage()
    p.setDefaultTimeout(15000)
    await p.goto(`${BASE}/register`, { waitUntil: 'domcontentloaded' })
    await p.locator('#reg-username').waitFor()
    await p.locator('#reg-username').fill('qamobile01')
    await p.locator('#reg-nickname').fill('联调小翼')
    await p.locator('#reg-phone').fill('13800000099')
    await p.locator('#reg-password').fill('WingGo@2026')
    await p.locator('#reg-confirm').fill('WingGo@2026')
    await p.locator('button[type="submit"]').click()
    await p.waitForURL('**/home', { timeout: 15000 })
    await p.locator('.home-avatar').waitFor()
    const token = await p.evaluate(() => localStorage.getItem('winggo_mobile_token'))
    assert.ok(token && token.split('.').length === 3, '注册后应写入真实 JWT')
    const me = await fetch(`${API}/auth/me`, { headers: { Authorization: `Bearer ${token}` } }).then((r) => r.json())
    assert.equal(me.code, 0)
    assert.equal(me.data.username, 'qamobile01')
    assert.equal(me.data.nickname, '联调小翼')
    assert.equal(me.data.role, 'CUSTOMER')
    await p.screenshot({ path: path.join(OUT, '13-register-success-375.png') })
    report.screenshots.push('13-register-success-375.png')
    report.checks.registeredUser = { id: me.data.id, username: me.data.username, nickname: me.data.nickname, maskedPhone: me.data.maskedPhone }
    await ctx.close()
  })

  console.log('\n[10] 控制台与收尾')
  await step('真实运行期间无 pageerror；仅允许可解释的 console error', async () => {
    assert.equal(report.pageErrors.length, 0, `pageErrors: ${JSON.stringify(report.pageErrors)}`)
    const unexpected = report.consoleErrors.filter((t) => !/Failed to load resource.*(404|409|401)/.test(t))
    assert.equal(unexpected.length, 0, `consoleErrors: ${JSON.stringify(unexpected)}`)
    report.consoleErrorsAll = [...report.consoleErrors]
  })

  await context.close()
}

;(async () => {
  try {
    await run()
  } catch (error) {
    report.failure = String(error.stack || error.message || error).slice(0, 2500)
    console.error('\nREAL E2E FAILED:', error.message || error)
    if (browser) {
      try {
        const pages = browser.contexts().flatMap((c) => c.pages())
        if (pages[0]) {
          await pages[0].screenshot({ path: path.join(OUT, 'failure.png') })
          report.screenshots.push('failure.png')
        }
      } catch { /* ignore */ }
    }
    process.exitCode = 1
  } finally {
    writeReport()
    if (browser) await browser.close().catch(() => {})
    const passed = report.steps.filter((s) => s.ok).length
    console.log(`\nREAL E2E summary: ${passed}/${report.steps.length} steps passed; createdId=${(report.checks || {}).createdOrderId || 'n/a'}; screenshots=${report.screenshots.length}; report=${path.join(OUT, 'report.json')}`)
  }
})()
