/* eslint-disable no-console */
/**
 * 翼递 WingGo 移动端 · 自动化视觉 / 交互 QA（仅 QA 脚本，不参与应用运行时）
 *
 * 说明（如实标注）：
 * - 本脚本用 Playwright 在真实 Chrome 中打开 Vite 开发服务，并用 route 拦截 `/api/v1/**`
 *   返回**契约形状的样例数据**，用于在真实后端未就绪时验证页面视觉、布局（375 / 430 / 桌面居中）、
 *   横向溢出、图片加载、单商家切换、结算 requestId、评价防重、2 秒轮询 / hidden 暂停 / 终态停止等前端行为。
 * - 它不是「真实后端联调」证据；真实后端联调结果单独记录在 BUILD_RESULTS.md。
 * - 样例数据只存在于本 QA 脚本中，应用源码不包含任何写死的 mock 数据。
 *
 * 运行：node scripts/qa-visual.cjs   （需先启动 npm run dev，端口 5174；本机 Chrome）
 */
const path = require('node:path')
const fs = require('node:fs')
const assert = require('node:assert/strict')
const { chromium } = require('playwright-core')

const BASE = process.env.QA_BASE || 'http://127.0.0.1:5174'
const CHROME =
  process.env.CHROME_PATH || 'C:/Program Files/Google/Chrome/Application/chrome.exe'
const OUT = path.join(__dirname, '..', 'qa-artifacts', 'mock')
const REPORT_PATH = path.join(OUT, 'report.json')
fs.rmSync(OUT, { recursive: true, force: true })
fs.mkdirSync(OUT, { recursive: true })

const report = {
  kind: 'mock-route visual/interaction QA (NOT real backend integration)',
  startedAt: new Date().toISOString(),
  base: BASE,
  steps: [],
  screenshots: [],
  checks: {},
  consoleErrors: [],
  pageErrors: [],
  apiLog: [],
  failure: null,
}
function writeReport() {
  report.finishedAt = new Date().toISOString()
  fs.writeFileSync(REPORT_PATH, JSON.stringify(report, null, 2), 'utf8')
}

/* ============================== 样例数据（仅 QA） ============================== */
const ACTIVE = ['WAIT_ACCEPT', 'ACCEPTED', 'READY', 'ASSIGNED', 'DELIVERING', 'DELIVERED']
const LABEL = {
  WAIT_ACCEPT: '待接单', ACCEPTED: '已接单', READY: '已出餐', ASSIGNED: '已派单', DELIVERING: '配送中',
  DELIVERED: '已送达', COMPLETED: '已完成', CANCELLED: '已取消', EXCEPTION: '异常',
}
const ID_LABEL = {
  WAIT_ACCEPT: '待接单', ACCEPTED: '已接单', READY: '已出餐', ASSIGNED: '已派单', DELIVERING: '配送中',
  DELIVERED: '已送达', COMPLETED: '已完成', CANCELLED: '已取消', EXCEPTION: '异常',
}
const pad = (n) => String(n).padStart(2, '0')
const fmtMin = (totalMin) => {
  const day = 24 * 60
  const m = ((totalMin % day) + day) % day
  return `2026-12-20 ${pad(Math.floor(m / 60))}:${pad(m % 60)}:00`
}
const round2 = (n) => Math.round((n + Number.EPSILON) * 100) / 100

const CUSTOMER = {
  id: 5, username: 'customer1', phone: '13800000001', maskedPhone: '138****0001', nickname: '林小满',
  role: 'CUSTOMER', roleLabel: '消费者', merchantId: null, merchantStatus: null, merchantName: null,
}

function makeMerchant(id, data) {
  return {
    id, ownerUserId: id + 1, contactName: data.contactName, contactPhone: data.contactPhone,
    description: data.description, addressDetail: data.addressDetail, pickupX: data.pickupX, pickupY: data.pickupY,
    businessHours: data.businessHours, logoUrl: data.logoUrl, status: 'APPROVED', statusLabel: '已通过',
    auditRemark: '资料齐全，同意入驻', auditedAt: '2026-12-08 10:00:00',
    createdAt: '2026-12-06 10:00:00', updatedAt: '2026-12-08 10:00:00',
    rating: data.rating, reviewCount: data.reviewCount, dishCount: data.dishCount,
    ...data,
  }
}
const MERCHANTS = [
  makeMerchant(1, {
    shopName: '云栈轻食·东区店', contactName: '林悦', contactPhone: '13900000001',
    description: '现做轻食碗与手作卷饼，校园东区无人机直达。', addressDetail: '东区食堂一层 A12 档口',
    pickupX: 260, pickupY: 430, businessHours: '10:00-21:30', logoUrl: '/images/merchant-01.svg',
    rating: 4.8, reviewCount: 2, dishCount: 7,
  }),
  makeMerchant(2, {
    shopName: '巷口热卤·西区店', contactName: '周叔', contactPhone: '13900000002',
    description: '热卤现拌，香辣过瘾，西区无人机直达。', addressDetail: '西区生活广场 B3 摊位',
    pickupX: 610, pickupY: 720, businessHours: '11:00-22:00', logoUrl: '/images/merchant-02.svg',
    rating: 4.6, reviewCount: 1, dishCount: 5,
  }),
]
const CATEGORIES = [
  { id: 1, merchantId: 1, name: '能量碗', sortOrder: 1, dishCount: 2, createdAt: '2026-12-10 10:00:00' },
  { id: 2, merchantId: 1, name: '手作卷饼', sortOrder: 2, dishCount: 2, createdAt: '2026-12-10 10:00:00' },
  { id: 3, merchantId: 1, name: '鲜榨饮品', sortOrder: 3, dishCount: 2, createdAt: '2026-12-10 10:00:00' },
  { id: 4, merchantId: 1, name: '双人拼盘', sortOrder: 4, dishCount: 1, createdAt: '2026-12-10 10:00:00' },
  { id: 5, merchantId: 2, name: '招牌热卤', sortOrder: 1, dishCount: 3, createdAt: '2026-12-10 10:00:00' },
  { id: 6, merchantId: 2, name: '主食', sortOrder: 2, dishCount: 1, createdAt: '2026-12-10 10:00:00' },
  { id: 7, merchantId: 2, name: '解辣饮品', sortOrder: 3, dishCount: 1, createdAt: '2026-12-10 10:00:00' },
]
const DISH_ROWS = [
  [1, 1, '能量碗', '香煎鸡胸能量碗', '嫩煎鸡胸、糙米、时蔬与溏心蛋，高蛋白轻负担。', 26.8, 650, 128, 'dish-01.svg'],
  [2, 1, '能量碗', '牛油果三文鱼碗', '三文鱼丁配牛油果、玉米与藜麦，清爽饱腹。', 38.0, 620, 76, 'dish-02.svg'],
  [3, 1, '手作卷饼', '黑椒牛肉卷饼', '现炒黑椒牛肉与彩椒卷入全麦饼，肉香十足。', 22.5, 520, 95, 'dish-03.svg'],
  [4, 1, '手作卷饼', '藤椒鸡丝卷饼', '微麻藤椒鸡丝配生菜，清新不腻。', 19.8, 480, 67, 'dish-04.svg'],
  [5, 1, '鲜榨饮品', '羽衣甘蓝青柠汁', '羽衣甘蓝、青柠与苹果冷压，酸甜解腻。', 12.0, 350, 44, 'dish-05.svg'],
  [6, 1, '鲜榨饮品', '厚切牛油果奶昔', '牛油果与酸奶现打，绵密香浓。', 16.8, 400, 39, 'dish-06.svg'],
  [7, 1, '双人拼盘', '双人轻食拼盘', '双拼轻食碗与卷饼组合，适合两人分享。', 52.0, 1800, 12, 'dish-07.svg'],
  [10, 2, '招牌热卤', '招牌卤鸡腿', '老卤慢炖鸡腿，卤香入骨。', 15.0, 500, 45, 'dish-10.svg'],
  [11, 2, '招牌热卤', '香辣卤鸭翅', '香辣入味，越啃越香。', 16.0, 420, 30, 'dish-11.svg'],
  [12, 2, '主食', '卤肉饭', '软糯卤肉配米饭与时蔬。', 21.0, 620, 60, 'dish-12.svg'],
  [13, 2, '解辣饮品', '酸梅汤', '古法熬制，冰镇解辣。', 8.0, 350, 25, 'dish-13.svg'],
  [14, 2, '招牌热卤', '卤味拼盘', '鸡腿、鸭翅、豆干与卤蛋拼盘。', 32.0, 900, 18, 'dish-14.svg'],
]
const categoryById = new Map(CATEGORIES.map((c) => [c.id, c]))
const DISHES = DISH_ROWS.map(([id, merchantId, categoryName, name, description, price, weightGrams, salesCount, image]) => {
  const merchant = MERCHANTS.find((m) => m.id === merchantId)
  const cat = CATEGORIES.find((c) => c.merchantId === merchantId && c.name === categoryName)
  return {
    id, merchantId, merchantName: merchant.shopName, categoryId: cat.id, categoryName, name, description, price,
    weightGrams, imageUrl: `/images/${image}`, status: 'ON_SALE', statusLabel: '已上架', auditStatus: 'APPROVED',
    auditLabel: '已通过', auditRemark: null, salesCount, createdAt: '2026-12-10 10:00:00', updatedAt: '2026-12-10 10:00:00',
  }
})
const dishById = new Map(DISHES.map((d) => [d.id, d]))

function routeFor(nest, pickup, receiver) {
  const lerp = (a, b, i, n) => round2(a + ((b - a) * i) / n)
  const leg = (a, b, n, skipFirst) =>
    Array.from({ length: n + 1 }, (_, i) => ({ x: lerp(a.x, b.x, i, n), y: lerp(a.y, b.y, i, n) })).slice(skipFirst ? 1 : 0)
  const pts = [...leg(nest, pickup, 4, false), ...leg(pickup, receiver, 6, true), ...leg(receiver, nest, 5, true)]
  pts.forEach((p) => { p.kind = 'WAYPOINT' })
  pts[0].kind = 'NEST'
  pts[4].kind = 'PICKUP'
  pts[10].kind = 'DELIVERY'
  return pts // 16 点
}

const state = {
  orders: new Map(),
  addresses: [
    { id: 1, receiverName: '林小满', phone: '13800000001', addressDetail: '东区 1 号宿舍楼 305 室', x: 310, y: 520, isDefault: true, createdAt: '2026-12-18 10:00:00', updatedAt: '2026-12-18 10:00:00' },
    { id: 2, receiverName: '林小满', phone: '13800000001', addressDetail: '图书馆南门取餐点', x: 500, y: 330, isDefault: false, createdAt: '2026-12-18 10:05:00', updatedAt: '2026-12-18 10:05:00' },
  ],
  nextAddressId: 3,
  application: null,
  calls: { tracking: {}, list: 0, reviewPost: 0, createPost: 0, cancelPost: 0, confirmPost: 0 },
  terminal101: false,
  forceAdjusted: false,
  requestIds: new Map(),
  nextOrderId: 201,
  nextStartMin: 20 * 60 + 20,
  lastCreatePayload: null,
  reviewDelayMs: 500,
}

function defaultActions(order) {
  const a = {
    accept: false, reject: false, ready: false, cancel: false, confirmReceipt: false, review: false,
    dispatch: false, exception: false, advanceEvents: [], resolveException: [],
  }
  if (['WAIT_ACCEPT', 'ACCEPTED', 'READY', 'ASSIGNED'].includes(order.status)) a.cancel = true
  if (order.status === 'DELIVERED') a.confirmReceipt = true
  if (order.status === 'COMPLETED' && !order.reviewed) a.review = true
  return a
}

function buildTimeline(startMin, status, opts = {}) {
  const rows = []
  const add = (st, event, delta, remark = null, operatorRole = 'CUSTOMER') =>
    rows.push({ status: st, statusLabel: LABEL[st], event, time: fmtMin(startMin + delta), remark, operatorRole })
  if (status === 'EXCEPTION') {
    add('WAIT_ACCEPT', 'ORDER_CREATED', 0)
    add('ACCEPTED', 'ORDER_ACCEPTED', 1, null, 'MERCHANT')
    add('READY', 'ORDER_READY', 5, null, 'MERCHANT')
    add('ASSIGNED', 'ORDER_DISPATCHED', 6, null, 'ADMIN')
    add('EXCEPTION', 'ORDER_EXCEPTION', 8, opts.exceptionReason || '临时空域管制，平台正在处理', 'ADMIN')
    return rows
  }
  if (status === 'CANCELLED') {
    add('WAIT_ACCEPT', 'ORDER_CREATED', 0)
    if (opts.cancelStage === 'ACCEPTED') add('ACCEPTED', 'ORDER_ACCEPTED', 1, null, 'MERCHANT')
    if (opts.cancelStage === 'READY') {
      add('ACCEPTED', 'ORDER_ACCEPTED', 1, null, 'MERCHANT')
      add('READY', 'ORDER_READY', 5, null, 'MERCHANT')
    }
    add('CANCELLED', 'ORDER_CANCELLED', 2, opts.cancelReason || '临时有事，不想要了', 'CUSTOMER')
    return rows
  }
  add('WAIT_ACCEPT', 'ORDER_CREATED', 0)
  const rank = ['WAIT_ACCEPT', 'ACCEPTED', 'READY', 'ASSIGNED', 'DELIVERING', 'DELIVERED', 'COMPLETED']
  const idx = rank.indexOf(status)
  if (idx >= 1) add('ACCEPTED', 'ORDER_ACCEPTED', 1, null, 'MERCHANT')
  if (idx >= 2) add('READY', 'ORDER_READY', 5, null, 'MERCHANT')
  if (idx >= 3) add('ASSIGNED', 'ORDER_DISPATCHED', 6, null, 'ADMIN')
  if (idx >= 4) add('DELIVERING', 'DELIVERY_STARTED', 8, null, 'ADMIN')
  if (idx >= 5) add('DELIVERED', 'ORDER_DELIVERED', 15, null, 'ADMIN')
  if (idx >= 6) add('COMPLETED', 'ORDER_CONFIRMED', 18, null, 'CUSTOMER')
  return rows
}

function makeTracking(order) {
  const status = order.status
  const base = {
    orderId: order.id, orderNo: order.orderNo, orderStatus: status, orderStatusLabel: LABEL[status],
    phase: status, phaseLabel: LABEL[status], timeline: order.timeline,
    drone: null, task: null, route: [], traveled: [], currentPosition: null, progressPercent: 0,
    estimatedMinutesRemaining: null, estimatedArrivalAt: null, allowedEvents: [],
    simulationNotice: '飞行轨迹、位置、电量与预计送达时间均为教学模拟数据，不代表真实飞行。',
  }
  if (['WAIT_ACCEPT', 'ACCEPTED', 'READY', 'CANCELLED'].includes(status)) return base

  const nest = { x: 90, y: 760 }
  const pickup = { x: order.pickupX, y: order.pickupY }
  const receiver = { x: order.receiverX, y: order.receiverY }
  const route = routeFor(nest, pickup, receiver)
  const droneBase = {
    id: 1, code: 'DRN-001', model: '翼递 X1 轻载型', nestId: 1, nestName: '东区无人机机巢',
    currentTaskId: 11, currentOrderNo: order.orderNo, maxPayloadGrams: 1500,
  }
  const taskBase = {
    id: 11, taskNo: `DT-DEMO-${String(order.id).padStart(4, '0')}`, droneId: 1, droneCode: 'DRN-001',
    nestId: 1, nestName: '东区无人机机巢',
  }
  let droneStatus = 'LOADING', taskStatus = 'LOADING', phase = 'LOADING', phaseLabel = '待装'
  let used = 5, battery = 82.5, minutes = 12, arrivalOffset = 12
  if (status === 'ASSIGNED') { /* defaults */ }
  if (status === 'DELIVERING') { droneStatus = 'DELIVERING'; taskStatus = 'DELIVERING'; phase = 'DELIVERING'; phaseLabel = '配送中'; used = 9; battery = 72.5; minutes = 7; arrivalOffset = 7 }
  if (status === 'DELIVERED') { droneStatus = 'RETURNING'; taskStatus = 'RETURNING'; phase = 'RETURNING'; phaseLabel = '返航中'; used = 11; battery = 66; minutes = 4; arrivalOffset = 4 }
  if (status === 'COMPLETED') { droneStatus = 'STANDBY'; taskStatus = 'COMPLETED'; phase = 'COMPLETED'; phaseLabel = '已完成'; used = 16; battery = 100; minutes = 0; arrivalOffset = 0 }
  if (status === 'EXCEPTION') { droneStatus = 'RETURNING'; taskStatus = 'EXCEPTION'; phase = 'EXCEPTION'; phaseLabel = '异常'; used = 7; battery = 54; minutes = null; arrivalOffset = null }

  const traveled = route.slice(0, used).map((p, i) => ({ seq: i + 1, x: p.x, y: p.y, kind: p.kind, recordedAt: fmtMin(order._startMin + i) }))
  const currentPosition = used > 0 ? { x: traveled[traveled.length - 1].x, y: traveled[traveled.length - 1].y } : null
  const timelineMap = Object.fromEntries(order.timeline.map((t) => [t.status, t.time]))

  base.phase = phase
  base.phaseLabel = phaseLabel
  base.route = route
  base.traveled = traveled
  base.currentPosition = currentPosition
  base.progressPercent = Math.round((used / route.length) * 100)
  base.estimatedMinutesRemaining = minutes
  base.estimatedArrivalAt = arrivalOffset === null ? null : fmtMin(order._startMin + 25 + arrivalOffset)
  base.drone = {
    id: 1, code: 'DRN-001', model: '翼递 X1 轻载型', status: droneStatus, statusLabel: { LOADING: '待装', DELIVERING: '配送中', RETURNING: '返航', STANDBY: '待命' }[droneStatus] || droneStatus,
    batteryPercent: battery, nestId: 1, nestName: '东区无人机机巢', currentLoadGrams: status === 'DELIVERED' || status === 'COMPLETED' ? 0 : order.totalWeightGrams,
    maxPayloadGrams: 1500, currentTaskId: status === 'COMPLETED' ? null : 11, currentOrderNo: status === 'COMPLETED' ? null : order.orderNo,
  }
  base.task = {
    ...taskBase, status: taskStatus, statusLabel: { LOADING: '待装', DELIVERING: '配送中', RETURNING: '返航中', COMPLETED: '已完成', EXCEPTION: '异常' }[taskStatus] || taskStatus,
    createdAt: timelineMap.WAIT_ACCEPT || null, startedAt: timelineMap.DELIVERING || null,
    deliveredAt: timelineMap.DELIVERED || null, returnedAt: null, completedAt: timelineMap.COMPLETED || null,
  }
  return base
}

function rebuildOrder(order) {
  order.statusLabel = LABEL[order.status]
  order.timeline = buildTimeline(order._startMin, order.status, order._opts)
  const tm = Object.fromEntries(order.timeline.map((t) => [t.status, t.time]))
  order.acceptedAt = tm.ACCEPTED || null
  order.readyAt = tm.READY || null
  order.assignedAt = tm.ASSIGNED || null
  order.deliveringAt = tm.DELIVERING || null
  order.deliveredAt = tm.DELIVERED || null
  order.completedAt = tm.COMPLETED || null
  order.cancelledAt = tm.CANCELLED || null
  order.exceptionAt = tm.EXCEPTION || null
  const tr = makeTracking(order)
  order.drone = tr.drone ? { id: tr.drone.id, code: tr.drone.code, model: tr.drone.model, status: tr.drone.status, statusLabel: tr.drone.statusLabel, batteryPercent: tr.drone.batteryPercent, nestId: tr.drone.nestId, nestName: tr.drone.nestName } : null
  order.task = tr.task ? { id: tr.task.id, taskNo: tr.task.taskNo, status: tr.task.status, statusLabel: tr.task.statusLabel, droneId: tr.task.droneId, nestId: tr.task.nestId, createdAt: tr.task.createdAt, startedAt: tr.task.startedAt, deliveredAt: tr.task.deliveredAt, returnedAt: tr.task.returnedAt, completedAt: tr.task.completedAt } : null
  order.droneId = tr.drone ? tr.drone.id : null
  order.droneCode = tr.drone ? tr.drone.code : null
  order.droneStatus = tr.drone ? tr.drone.status : null
  order.taskId = tr.task ? tr.task.id : null
  order.taskStatus = tr.task ? tr.task.status : null
  order.availableActions = defaultActions(order)
  order.review = order.review || null
  order.reviewed = Boolean(order.reviewed || order.review)
}

const SUMMARY_KEYS = [
  'id', 'orderNo', 'customerId', 'customerNickname', 'merchantId', 'merchantName', 'totalAmount', 'productAmount',
  'deliveryFee', 'totalWeightGrams', 'status', 'statusLabel', 'itemCount', 'coverImage', 'itemSummary',
  'receiverAddress', 'receiverName', 'createdAt', 'acceptedAt', 'readyAt', 'assignedAt', 'deliveringAt', 'deliveredAt',
  'completedAt', 'cancelledAt', 'exceptionAt', 'reviewed', 'droneId', 'droneCode', 'droneStatus', 'taskId', 'taskStatus',
]
const toSummary = (order) => Object.fromEntries(SUMMARY_KEYS.map((k) => [k, order[k] ?? null]))

let nextItemId = 1
function makeOrder(opts) {
  const merchant = MERCHANTS.find((m) => m.id === opts.merchantId)
  const specs = opts.items || [[1, 1]]
  const items = specs.map(([dishId, quantity]) => {
    const d = dishById.get(dishId)
    return {
      id: nextItemId++, dishId, dishName: d.name, dishImage: d.imageUrl, unitPrice: d.price, quantity,
      weightGrams: d.weightGrams, subtotal: round2(d.price * quantity),
    }
  })
  const productAmount = round2(items.reduce((s, i) => s + i.subtotal, 0))
  const totalQty = items.reduce((s, i) => s + i.quantity, 0)
  const addr = state.addresses.find((a) => a.id === (opts.addressId || 1)) || state.addresses[0]
  const order = {
    id: opts.id,
    orderNo: opts.orderNo || `WG20261220${String(opts.id).padStart(4, '0')}`,
    customerId: CUSTOMER.id, customerNickname: CUSTOMER.nickname,
    merchantId: merchant.id, merchantName: merchant.shopName,
    totalAmount: productAmount, productAmount, deliveryFee: 0,
    totalWeightGrams: items.reduce((s, i) => s + i.weightGrams * i.quantity, 0),
    status: opts.status, statusLabel: LABEL[opts.status],
    itemCount: totalQty, coverImage: items[0].dishImage,
    itemSummary: totalQty > 1 ? `${items[0].dishName} ×${items[0].quantity} 等 ${totalQty} 件` : `${items[0].dishName} ×${items[0].quantity}`,
    receiverAddress: opts.receiverAddress || addr.addressDetail, receiverName: addr.receiverName,
    createdAt: fmtMin(opts.startMin), acceptedAt: null, readyAt: null, assignedAt: null, deliveringAt: null,
    deliveredAt: null, completedAt: null, cancelledAt: null, exceptionAt: null,
    reviewed: Boolean(opts.reviewed), droneId: null, droneCode: null, droneStatus: null, taskId: null, taskStatus: null,
    remark: opts.remark || null, payStatus: 'SIMULATED_PAID', paymentNo: `PAY-DEMO-${opts.id}`, paidAt: fmtMin(opts.startMin),
    refundNo: opts.refundNo || null, cancelReason: opts.cancelReason || null,
    exceptionReason: opts.exceptionReason || null, exceptionRecoverable: opts.status === 'EXCEPTION' ? false : null,
    receiverPhone: addr.phone, receiverX: addr.x, receiverY: addr.y,
    pickupName: merchant.addressDetail, pickupAddress: `${merchant.shopName} · ${merchant.addressDetail}`,
    pickupX: merchant.pickupX, pickupY: merchant.pickupY,
    items, review: opts.review || null, timeline: [], drone: null, task: null, availableActions: null,
    _startMin: opts.startMin, _opts: {
      ...(opts.cancelStage ? { cancelStage: opts.cancelStage } : {}),
      ...(opts.cancelReason ? { cancelReason: opts.cancelReason } : {}),
      ...(opts.exceptionReason ? { exceptionReason: opts.exceptionReason } : {}),
    },
  }
  if (opts.review) order.reviewed = true
  rebuildOrder(order)
  return order
}

const REVIEW_104 = {
  id: 1, orderId: 104, orderNo: 'WG202612200104', userId: CUSTOMER.id, userNickname: '林小满',
  merchantId: 1, merchantName: '云栈轻食·东区店', rating: 5,
  content: '鸡胸很嫩，糙米也香，无人机准点送到，下次还点！', tags: ['餐品美味', '配送准时', '无人机很酷'],
  createdAt: '2026-12-20 16:30:00',
}

const initialOrderDefs = [
  { id: 101, merchantId: 1, status: 'DELIVERING', items: [[1, 1], [3, 1]], startMin: 19 * 60, remark: '少辣，谢谢！' },
  { id: 102, merchantId: 1, status: 'DELIVERED', items: [[2, 1]], startMin: 18 * 60 + 40 },
  { id: 103, merchantId: 1, status: 'COMPLETED', items: [[7, 1]], startMin: 17 * 60 + 30 },
  { id: 104, merchantId: 1, status: 'COMPLETED', items: [[1, 1], [5, 1]], startMin: 16 * 60, reviewed: true, review: REVIEW_104 },
  { id: 105, merchantId: 1, status: 'CANCELLED', items: [[3, 1]], startMin: 15 * 60 + 10, cancelReason: '临时有事，不想要了', refundNo: 'RF-DEMO-0105' },
  { id: 106, merchantId: 1, status: 'EXCEPTION', items: [[6, 1]], startMin: 14 * 60 + 20 },
  { id: 107, merchantId: 1, status: 'WAIT_ACCEPT', items: [[4, 1]], startMin: 20 * 60 + 10 },
  { id: 108, merchantId: 2, status: 'ACCEPTED', items: [[10, 1], [13, 1]], startMin: 20 * 60 + 5 },
  { id: 109, merchantId: 2, status: 'READY', items: [[12, 1]], startMin: 20 * 60 },
  { id: 110, merchantId: 1, status: 'ASSIGNED', items: [[2, 1], [6, 1]], startMin: 19 * 60 + 50 },
]
for (const def of initialOrderDefs) state.orders.set(def.id, makeOrder(def))

/* ============================== 工具 ============================== */
const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms))

function envelope(data, code = 0, message = 'success') {
  return JSON.stringify({ code, message, data, timestamp: '2026-12-20 20:20:00' })
}
function parseBody(req) {
  try { return JSON.parse(req.postData() || '{}') } catch { return {} }
}
function getAddressList() {
  return [...state.addresses].sort((a, b) => Number(b.isDefault) - Number(a.isDefault) || b.id - a.id)
}
function resetOtherDefaults(exceptId) {
  for (const a of state.addresses) if (a.id !== exceptId) a.isDefault = false
}
function ensureOnlyOneDefault() {
  if (state.addresses.length && !state.addresses.some((a) => a.isDefault)) {
    const first = getAddressList()[0]
    if (first) first.isDefault = true
  }
}

async function apiHandler(route) {
  const req = route.request()
  const url = new URL(req.url())
  const p = url.pathname.replace(/^\/api\/v1/, '') || '/'
  const method = req.method()
  const auth = req.headers()['authorization'] || ''
  const authed = auth === 'Bearer qa-token-customer'
  report.apiLog.push(`${method} ${p}${url.search}`)
  const ok = (data, code = 0, message = 'success', http = 200) =>
    route.fulfill({ status: http, contentType: 'application/json', body: envelope(data, code, message) })
  const fail = (code, message, http) => route.fulfill({ status: http, contentType: 'application/json', body: envelope(null, code, message) })

  try {
    // ---- 认证 ----
    if (p === '/auth/login' && method === 'POST') {
      const body = parseBody(req)
      if (body.account === 'customer1' && body.password === 'WingGo@2026') {
        return ok({ token: 'qa-token-customer', tokenType: 'Bearer', expiresInSeconds: 86400, user: CUSTOMER })
      }
      return fail(20003, '账号或密码错误', 401)
    }
    if (p === '/auth/me' && method === 'GET') {
      return authed ? ok(CUSTOMER) : fail(20001, 'Token 无效，请重新登录', 401)
    }
    if (p === '/auth/logout' && method === 'POST') return ok(null)
    if (p === '/auth/register' && method === 'POST') {
      return ok({ token: 'qa-token-customer', tokenType: 'Bearer', expiresInSeconds: 86400, user: CUSTOMER })
    }

    // ---- 公开菜单 ----
    if (p === '/public/merchants' && method === 'GET') return ok(MERCHANTS)
    let m = /^\/public\/merchants\/(\d+)\/menu$/.exec(p)
    if (m && method === 'GET') {
      const merchant = MERCHANTS.find((x) => x.id === Number(m[1]))
      if (!merchant) return fail(40000, '商家不存在', 404)
      return ok({
        merchant,
        categories: CATEGORIES.filter((c) => c.merchantId === merchant.id),
        dishes: DISHES.filter((d) => d.merchantId === merchant.id),
      })
    }
    m = /^\/public\/dishes\/(\d+)$/.exec(p)
    if (m && method === 'GET') {
      const dish = dishById.get(Number(m[1]))
      return dish ? ok(dish) : fail(40008, '菜品不存在或已下架', 404)
    }

    // ---- 需要登录的接口 ----
    if (!authed && !p.startsWith('/public/')) return fail(20001, 'Token 无效，请重新登录', 401)

    // ---- 地址 ----
    if (p === '/addresses' && method === 'GET') return ok(getAddressList())
    if (p === '/addresses' && method === 'POST') {
      const body = parseBody(req)
      const addr = {
        id: state.nextAddressId++, receiverName: body.receiverName, phone: body.phone, addressDetail: body.addressDetail,
        x: body.x, y: body.y, isDefault: Boolean(body.isDefault) || state.addresses.length === 0,
        createdAt: '2026-12-20 20:20:00', updatedAt: '2026-12-20 20:20:00',
      }
      if (addr.isDefault) resetOtherDefaults(addr.id)
      state.addresses.push(addr)
      ensureOnlyOneDefault()
      return ok(addr)
    }
    m = /^\/addresses\/(\d+)\/default$/.exec(p)
    if (m && method === 'PUT') {
      const addr = state.addresses.find((a) => a.id === Number(m[1]))
      if (!addr) return fail(41000, '地址不存在', 404)
      resetOtherDefaults(addr.id)
      addr.isDefault = true
      return ok(addr)
    }
    m = /^\/addresses\/(\d+)$/.exec(p)
    if (m && method === 'PUT') {
      const addr = state.addresses.find((a) => a.id === Number(m[1]))
      if (!addr) return fail(41000, '地址不存在', 404)
      const body = parseBody(req)
      Object.assign(addr, {
        receiverName: body.receiverName, phone: body.phone, addressDetail: body.addressDetail, x: body.x, y: body.y,
        isDefault: Boolean(body.isDefault), updatedAt: '2026-12-20 20:20:00',
      })
      if (addr.isDefault) resetOtherDefaults(addr.id)
      ensureOnlyOneDefault()
      return ok(addr)
    }
    if (m && method === 'DELETE') {
      const id = Number(m[1])
      const addr = state.addresses.find((a) => a.id === id)
      if (!addr) return fail(41000, '地址不存在', 404)
      state.addresses = state.addresses.filter((a) => a.id !== id)
      ensureOnlyOneDefault()
      return ok(null)
    }

    // ---- 订单列表 / 创建 ----
    if (p === '/orders' && method === 'GET') {
      state.calls.list += 1
      const status = url.searchParams.get('status')
      const group = url.searchParams.get('statusGroup')
      const page = Math.max(1, Number(url.searchParams.get('page') || 1))
      const size = Math.max(1, Number(url.searchParams.get('size') || 10))
      let rows = [...state.orders.values()]
      if (status) rows = rows.filter((o) => o.status === status)
      else if (group === 'ACTIVE') rows = rows.filter((o) => ACTIVE.includes(o.status))
      else if (group === 'COMPLETED') rows = rows.filter((o) => o.status === 'COMPLETED')
      else if (group === 'CLOSED') rows = rows.filter((o) => ['CANCELLED', 'EXCEPTION'].includes(o.status))
      rows.sort((a, b) => b.createdAt.localeCompare(a.createdAt) || b.id - a.id)
      const total = rows.length
      const pages = Math.ceil(total / size)
      return ok({ items: rows.slice((page - 1) * size, page * size).map(toSummary), total, page, size, pages })
    }
    if (p === '/orders' && method === 'POST') {
      state.calls.createPost += 1
      const body = parseBody(req)
      state.lastCreatePayload = body
      assert.ok(typeof body.requestId === 'string' && body.requestId.length > 0 && body.requestId.length <= 64, 'requestId 必须为 1–64 字符')
      if (state.requestIds.has(body.requestId)) {
        const existing = state.orders.get(state.requestIds.get(body.requestId))
        return ok(existing)
      }
      const ordered = [...(body.items || [])].sort((a, b) => a.dishId - b.dishId)
      const merchantId = dishById.get(ordered[0].dishId).merchantId
      const id = state.nextOrderId++
      const startMin = state.nextStartMin
      state.nextStartMin += 5
      const order = makeOrder({
        id, merchantId, status: 'WAIT_ACCEPT', items: ordered.map((i) => [i.dishId, i.quantity]), startMin,
        addressId: body.addressId, remark: body.remark || null,
      })
      if (state.forceAdjusted) {
        state.forceAdjusted = false
        order.productAmount = round2(order.productAmount + 2.2)
        order.totalAmount = order.productAmount
        state.adjustedOrderId = id
      }
      state.orders.set(id, order)
      state.requestIds.set(body.requestId, id)
      return ok(order)
    }

    m = /^\/orders\/(\d+)$/.exec(p)
    if (m && method === 'GET') {
      const order = state.orders.get(Number(m[1]))
      return order ? ok(order) : fail(50000, '订单不存在', 404)
    }
    m = /^\/orders\/(\d+)\/tracking$/.exec(p)
    if (m && method === 'GET') {
      const id = Number(m[1])
      const order = state.orders.get(id)
      if (!order) return fail(50000, '订单不存在', 404)
      state.calls.tracking[id] = (state.calls.tracking[id] || 0) + 1
      if (id === 101 && state.terminal101 && order.status !== 'COMPLETED') {
        order.status = 'COMPLETED'
        rebuildOrder(order)
      }
      if (id === 101 && order.status === 'DELIVERING') {
        const extra = Math.max(0, (state.calls.tracking[101] || 1) - 1)
        const tr = makeTracking(order)
        tr.drone.batteryPercent = round2(Math.max(40, 72.5 - extra * 1.2))
        tr.estimatedMinutesRemaining = Math.max(3, 7 - Math.floor(extra / 2))
        return ok(tr)
      }
      return ok(makeTracking(order))
    }
    m = /^\/orders\/(\d+)\/confirm$/.exec(p)
    if (m && method === 'POST') {
      state.calls.confirmPost += 1
      const order = state.orders.get(Number(m[1]))
      if (!order) return fail(50000, '订单不存在', 404)
      if (order.status !== 'DELIVERED') return fail(50010, order.status === 'COMPLETED' ? '订单已确认收货' : '当前状态不可确认收货', 409)
      order.status = 'COMPLETED'
      rebuildOrder(order)
      return ok(order)
    }
    m = /^\/orders\/(\d+)\/cancel$/.exec(p)
    if (m && method === 'POST') {
      state.calls.cancelPost += 1
      const order = state.orders.get(Number(m[1]))
      if (!order) return fail(50000, '订单不存在', 404)
      if (!['WAIT_ACCEPT', 'ACCEPTED', 'READY', 'ASSIGNED'].includes(order.status)) return fail(50006, '当前状态不可取消', 409)
      const body = parseBody(req)
      order.status = 'CANCELLED'
      order.cancelReason = body.reason || '用户取消'
      order.refundNo = `RF-DEMO-${String(order.id).padStart(4, '0')}`
      order._opts = { ...order._opts, cancelReason: order.cancelReason, cancelStage: order.status === 'ASSIGNED' ? 'READY' : undefined }
      rebuildOrder(order)
      return ok(order)
    }
    m = /^\/orders\/(\d+)\/review$/.exec(p)
    if (m && method === 'POST') {
      state.calls.reviewPost += 1
      const order = state.orders.get(Number(m[1]))
      if (!order) return fail(50000, '订单不存在', 404)
      if (order.status !== 'COMPLETED') return fail(90001, '仅已完成订单可评价', 409)
      if (order.review || order.reviewed) return fail(90000, '订单已评价', 409)
      const body = parseBody(req)
      await sleep(state.reviewDelayMs)
      const review = {
        id: 2, orderId: order.id, orderNo: order.orderNo, userId: CUSTOMER.id, userNickname: CUSTOMER.nickname,
        merchantId: order.merchantId, merchantName: order.merchantName, rating: body.rating,
        content: body.content || null, tags: body.tags || [], createdAt: '2026-12-20 20:32:00',
      }
      order.review = review
      order.reviewed = true
      rebuildOrder(order)
      return ok(review)
    }

    // ---- 商家入驻申请 ----
    if (p === '/merchant-applications/mine' && method === 'GET') return ok(state.application)
    if (p === '/merchant-applications' && method === 'POST') {
      const body = parseBody(req)
      if (state.application && ['PENDING', 'APPROVED'].includes(state.application.status)) {
        return fail(40002, '已有待审核或已通过的入驻申请', 409)
      }
      state.application = {
        id: state.application?.id || 1, ownerUserId: CUSTOMER.id, shopName: body.shopName, contactName: body.contactName,
        contactPhone: body.contactPhone, description: body.description || '', addressDetail: body.addressDetail,
        pickupX: body.pickupX, pickupY: body.pickupY, businessHours: body.businessHours, logoUrl: body.logoUrl || null,
        status: 'PENDING', statusLabel: '待审核', auditRemark: null, auditedAt: null,
        createdAt: '2026-12-20 20:35:00', updatedAt: '2026-12-20 20:35:00', rating: 0, reviewCount: 0, dishCount: 0,
      }
      return ok(state.application)
    }

    report.apiLog.push(`UNHANDLED ${method} ${p}`)
    return fail(404, `QA mock 未实现 ${method} ${p}`, 404)
  } catch (error) {
    report.apiLog.push(`HANDLER ERROR ${method} ${p}: ${error.message}`)
    console.error('API handler error', error)
    try { await route.fulfill({ status: 500, contentType: 'application/json', body: envelope(null, 10004, `QA mock error: ${error.message}`) }) } catch { /* ignore */ }
  }
}

/* ============================== 浏览器 QA ============================== */
let browser
let failureShotDone = false

async function run() {
  browser = await chromium.launch({ executablePath: CHROME, headless: true })
  const context = await browser.newContext({
    viewport: { width: 375, height: 812 },
    deviceScaleFactor: 2,
    isMobile: true,
    hasTouch: true,
    locale: 'zh-CN',
    timezoneId: 'Asia/Shanghai',
  })
  await context.route('**/api/v1/**', apiHandler)
  const page = await context.newPage()
  page.setDefaultTimeout(12000)
  page.setDefaultNavigationTimeout(20000)

  page.on('console', (msg) => {
    if (msg.type() === 'error') {
      const text = msg.text()
      if (!text.includes('favicon')) report.consoleErrors.push(text.slice(0, 500))
    }
  })
  page.on('pageerror', (err) => report.pageErrors.push(String(err.message || err).slice(0, 800)))

  const stepLog = []
  async function step(name, fn) {
    const started = Date.now()
    try {
      await fn()
      stepLog.push({ name, ok: true, ms: Date.now() - started })
      report.steps.push({ name, ok: true, ms: Date.now() - started })
      console.log(`  ✓ ${name}`)
    } catch (error) {
      stepLog.push({ name, ok: false, ms: Date.now() - started, error: String(error.message || error).slice(0, 600) })
      report.steps.push({ name, ok: false, ms: Date.now() - started, error: String(error.message || error).slice(0, 600) })
      console.error(`  ✗ ${name}: ${error.message || error}`)
      throw error
    }
  }
  async function shot(name, options = {}) {
    await page.waitForTimeout(280)
    await page.screenshot({ path: path.join(OUT, `${name}.png`), fullPage: Boolean(options.fullPage) })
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
        h1: document.querySelector('h1')?.textContent?.trim() || '',
      }
    })
    report.checks[label] = result
    assert.ok(result.scrollWidth <= result.innerWidth + 1, `${label}: 横向溢出 scrollWidth=${result.scrollWidth} > innerWidth=${result.innerWidth}`)
    assert.equal(result.brokenImages.length, 0, `${label}: 存在加载失败的图片 ${JSON.stringify(result.brokenImages)}`)
    return result
  }

  console.log('\n[1] 首页（未登录）')
  await step('公开首页加载：商家、分类、菜品、图片与无横向溢出', async () => {
    await page.goto(`${BASE}/home`, { waitUntil: 'domcontentloaded' })
    await page.locator('.dish-card').first().waitFor()
    await page.locator('.merchant-pill').first().waitFor()
    assert.equal(await page.locator('.merchant-pill').count(), 3)
    assert.ok((await page.locator('.cat-chip').count()) >= 5, '分类 chips 应包含全部 + 各分类')
    const layout = await checkLayout('home-375')
    assert.equal(layout.imageCount > 0, true)
    assert.ok(layout.scrollWidth <= 375)
    await shot('01-home-375')
    await shot('01-home-375-full', { fullPage: true })
  })

  await step('首页搜索 / 分类筛选 / 空态与清空筛选', async () => {
    const search = page.locator('.search-box input')
    await search.fill('卷饼')
    await page.waitForFunction(() => document.querySelectorAll('.dish-card').length === 3)
    assert.ok((await page.locator('.menu-head').innerText()).includes('搜索「卷饼」'))
    assert.ok((await page.locator('.dish-list').innerText()).includes('黑椒牛肉卷饼'))
    assert.ok((await page.locator('.dish-list').innerText()).includes('双人轻食拼盘'))

    await page.locator('.search-box__clear').click()
    await page.waitForFunction(() => document.querySelectorAll('.dish-card').length === 12)
    await page.locator('.cat-chip', { hasText: '鲜榨饮品' }).click()
    await page.waitForFunction(() => document.querySelectorAll('.dish-card').length === 2)
    assert.ok((await page.locator('.dish-list').innerText()).includes('羽衣甘蓝青柠汁'))
    assert.ok(!(await page.locator('.dish-list').innerText()).includes('香煎鸡胸能量碗'))
    await page.locator('.cat-chip', { hasText: '全部' }).click()
    await page.waitForFunction(() => document.querySelectorAll('.dish-card').length === 12)

    await search.fill('不存在的菜')
    await page.locator('.empty-state').waitFor()
    assert.ok((await page.locator('.empty-state').innerText()).includes('没有找到'))
    await shot('01-home-search-empty')
    await page.getByRole('button', { name: '清空筛选' }).click()
    await page.waitForFunction(() => document.querySelectorAll('.dish-card').length === 12)
  })

  console.log('\n[2] 登录 + 演示账号快捷填充')
  await step('登录页视觉与快捷填充；登录后回到首页', async () => {
    await page.goto(`${BASE}/login`, { waitUntil: 'domcontentloaded' })
    await page.locator('#login-account').waitFor()
    await checkLayout('login-375')
    await shot('02-login-375')
    await page.getByRole('button', { name: /一键填入/ }).click()
    assert.equal(await page.locator('#login-account').inputValue(), 'customer1')
    assert.equal(await page.locator('#login-password').inputValue(), 'WingGo@2026')
    await page.locator('button[type="submit"]').click()
    await page.waitForURL('**/home', { timeout: 12000 })
    await page.locator('.home-avatar').waitFor()
    await checkLayout('home-auth-375')
  })

  console.log('\n[3] 首页商家切换 / 单商家加购确认 / 角标')
  await step('切换商家、快速加购、跨商家加购弹确认并清空切换', async () => {
    await page.locator('.merchant-pill', { hasText: '巷口热卤' }).click()
    await page.locator('.dish-card', { hasText: '招牌卤鸡腿' }).waitFor()
    await page.locator('.dish-card__add').first().click()
    await page.locator('.cart-fab .wg-badge').filter({ hasText: '1' }).waitFor()
    assert.equal(await page.locator('.cart-fab .wg-badge').innerText(), '1')

    await page.locator('.merchant-pill', { hasText: '云栈轻食' }).click()
    await page.locator('.dish-card', { hasText: '香煎鸡胸能量碗' }).waitFor()
    await page.locator('.dish-card__add').first().click()
    const dialog = page.locator('.van-dialog')
    await dialog.waitFor()
    assert.ok((await dialog.innerText()).includes('切换商家'))
    await shot('03-switch-merchant-dialog')
    await dialog.locator('.van-dialog__confirm').click()
    await dialog.waitFor({ state: 'hidden' })
    await page.waitForFunction(() => document.querySelector('.cart-fab .wg-badge')?.textContent?.trim() === '1')
    assert.equal(await page.locator('.dish-card__add').first().isVisible(), true)
    await shot('03-home-shop-selected')
  })

  console.log('\n[4] 菜品详情 + 加购 + 购物车')
  await step('菜品详情：步进器、加入购物车、进入购物车', async () => {
    await page.goto(`${BASE}/dish/1`, { waitUntil: 'domcontentloaded' })
    await page.locator('.dish-title').waitFor()
    assert.equal((await page.locator('.dish-title').innerText()).trim(), '香煎鸡胸能量碗')
    await checkLayout('dish-375')
    await shot('04-dish-detail-375')
    await page.locator('button[aria-label="增加购买数量"]').click()
    assert.ok((await page.locator('.stepper__value').innerText()).trim() === '2')
    await page.locator('.dish-bar__cta').click()
    await page.waitForFunction(() => document.querySelector('.dish-cart-btn .wg-badge')?.textContent?.trim() === '3')
    await page.locator('.dish-cart-btn').click()
    await page.waitForURL('**/cart')
    await page.locator('.cart-item').first().waitFor()
    await page.waitForTimeout(2100) // 等「已加入购物车」Toast 消失后截图
    await checkLayout('cart-375')
    assert.ok((await page.locator('.cart-page').innerText()).includes('无人机配送（模拟）'))
    await shot('04-cart-375')
    await shot('04-cart-375-full', { fullPage: true })
  })

  await step('购物车全选 / 反选与去结算按钮禁用态', async () => {
    const all = page.locator('.cart-bar .checkbox')
    await all.click()
    assert.equal(await page.locator('.cart-bar__cta').isDisabled(), true)
    await all.click()
    assert.equal(await page.locator('.cart-bar__cta').isDisabled(), false)
    await page.locator('.cart-bar__cta').click()
    await page.waitForURL('**/checkout')
    await page.locator('#checkout-remark').waitFor()
    await page.locator('.address-card').waitFor()
    await checkLayout('checkout-375')
  })

  console.log('\n[5] 结算：地址选择 / 备注 / 提交（requestId）/ 金额一致')
  await step('结算页：选择地址、填写备注、提交订单并清空已结算购物车', async () => {
    await shot('05-checkout-375')
    await shot('05-checkout-375-full', { fullPage: true })

    await page.locator('.address-card').click()
    await page.locator('.picker-address').nth(1).waitFor()
    await shot('05-address-picker')
    await page.locator('.picker-address').nth(1).click()
    await page.locator('.sheet').waitFor({ state: 'hidden' })
    assert.ok((await page.locator('.address-card').innerText()).includes('图书馆南门'))

    await page.locator('#checkout-remark').fill('少辣，谢谢！')
    await page.locator('.checkout-bar__cta').click()
    await page.waitForURL(/\/orders\/\d+(\?.*)?$/, { timeout: 12000 })
    const createdId = Number(/\/orders\/(\d+)/.exec(page.url())[1])
    assert.equal(createdId, 201)
    await page.locator('.track-hero').waitFor()
    assert.ok((await page.locator('.od-created').innerText()).includes('下单成功'))
    const payload = state.lastCreatePayload
    assert.deepEqual(payload.items, [{ dishId: 1, quantity: 3 }])
    assert.equal(payload.addressId, 2)
    assert.equal(payload.remark, '少辣，谢谢！')
    assert.ok(typeof payload.requestId === 'string' && payload.requestId.startsWith('wg-') && payload.requestId.length <= 64)
    report.checks.createPayload = payload
    assert.equal(state.calls.createPost, 1)
    await page.waitForTimeout(2300) // 等「下单成功」Toast 消失后截图
    await checkLayout('order-created-375')
    await shot('05-order-created-375')
    await shot('05-order-created-375-full', { fullPage: true })
    // 已结算商品清空（购物车徽标消失）
    await page.goto(`${BASE}/home`, { waitUntil: 'domcontentloaded' })
    await page.locator('.dish-card').first().waitFor()
    assert.equal(await page.locator('.cart-fab__badge').count(), 0)
  })

  console.log('\n[6] 订单追踪：SVG 航线 / 2 秒轮询 / hidden 暂停 / 终态停止')
  await step('配送中订单详情与 2 秒轮询更新（电量 / 进度）', async () => {
    await page.goto(`${BASE}/orders/101`, { waitUntil: 'domcontentloaded' })
    await page.locator('.track-hero').waitFor()
    await page.locator('.dmap').waitFor()
    await page.waitForTimeout(500)
    await checkLayout('order-delivering-375')
    await shot('06-order-delivering-top-375')
    const mapCard = page.locator('.od-map-card')
    await mapCard.scrollIntoViewIfNeeded()
    await page.waitForTimeout(300)
    await shot('06-order-map-375')
    await page.evaluate(() => window.scrollTo(0, 0))
    await page.waitForTimeout(200)
    await shot('06-order-delivering-full-375', { fullPage: true })

    const before = state.calls.tracking[101] || 0
    const batteryBefore = (await page.locator('.drone-card__battery-head strong').innerText()).trim()
    await page.waitForTimeout(2500)
    const after = state.calls.tracking[101] || 0
    assert.ok(after > before, `2 秒轮询应继续请求 tracking（before=${before}, after=${after}）`)
    const batteryAfter = (await page.locator('.drone-card__battery-head strong').innerText()).trim()
    assert.notEqual(batteryBefore, batteryAfter, `轮询数据应更新电量显示（${batteryBefore} -> ${batteryAfter}）`)
    report.checks.polling = { before, after, batteryBefore, batteryAfter }
  })

  await step('页面隐藏时暂停轮询；恢复可见后立即补刷新', async () => {
    await page.evaluate(() => {
      Object.defineProperty(document, 'hidden', { configurable: true, get: () => true })
      document.dispatchEvent(new Event('visibilitychange'))
    })
    await page.waitForTimeout(350)
    const hiddenStart = state.calls.tracking[101] || 0
    await page.waitForTimeout(2500)
    const hiddenEnd = state.calls.tracking[101] || 0
    assert.equal(hiddenEnd, hiddenStart, `hidden 期间不应继续请求（${hiddenStart} -> ${hiddenEnd}）`)

    await page.evaluate(() => {
      delete document.hidden
      document.dispatchEvent(new Event('visibilitychange'))
    })
    await page.waitForTimeout(900)
    const visibleAgain = state.calls.tracking[101] || 0
    assert.ok(visibleAgain > hiddenEnd, `恢复可见后应立即刷新（${hiddenEnd} -> ${visibleAgain}）`)
    report.checks.visibilityPolling = { hiddenStart, hiddenEnd, visibleAgain }
  })

  await step('订单进入 COMPLETED 后停止轮询，并出现「去评价」', async () => {
    state.terminal101 = true
    await page.waitForFunction(() => document.querySelector('.track-hero__title')?.textContent?.includes('订单已完成'), null, { timeout: 6000 })
    await page.locator('.od-bar').getByText('去评价').waitFor()
    await page.waitForTimeout(300)
    const settled = state.calls.tracking[101] || 0
    const reviewBtn = page.locator('.od-bar .wg-btn--accent')
    assert.ok(await reviewBtn.isVisible())
    await page.waitForTimeout(2600)
    const afterStop = state.calls.tracking[101] || 0
    assert.equal(afterStop, settled, `终态后不应继续轮询（${settled} -> ${afterStop}）`)
    report.checks.terminalStop = { settled, afterStop }
    await page.evaluate(() => window.scrollTo(0, 0))
    await shot('06-order-completed-375')
  })

  console.log('\n[7] 评价：1–5 星 + 标签 + 文字 + 防重复提交 + 已评价')
  await step('提交评价（含防重复点击）并展示已评价结果', async () => {
    await page.locator('.od-bar .wg-btn--accent').click()
    await page.waitForURL('**/review/101')
    await page.locator('.review-form').waitFor()
    await checkLayout('review-375')
    await shot('07-review-form-375')

    await page.locator('.stars__btn').nth(3).click() // 4 星
    await page.locator('.review-tag', { hasText: '餐品美味' }).click()
    await page.locator('.review-tag', { hasText: '无人机很酷' }).click()
    await page.locator('textarea[aria-label="文字评价（选填）"]').fill('轻食很新鲜，无人机准时送到宿舍楼下，体验很酷！')

    const postBefore = state.calls.reviewPost
    await page.locator('.review-bar__cta').click()
    await page.waitForTimeout(120)
    assert.equal(await page.locator('.review-bar__cta').isDisabled(), true, '提交中按钮应禁用')
    await page.evaluate(() => document.querySelector('.review-bar__cta')?.click())
    await page.locator('.review-done').waitFor({ timeout: 8000 })
    assert.equal(state.calls.reviewPost - postBefore, 1, '防重复提交：只应发出 1 次评价请求')
    const review = state.orders.get(101).review
    assert.equal(review.rating, 4)
    assert.deepEqual(review.tags, ['餐品美味', '无人机很酷'])
    assert.ok(review.content.includes('无人机准时'))
    await page.waitForTimeout(2300) // 等提交成功 Toast 消失后截图
    await checkLayout('review-done-375')
    await shot('07-review-done-375')
    await page.getByRole('button', { name: /查看订单详情/ }).click()
    await page.waitForURL('**/orders/101')
    await page.locator('.review-card').waitFor()
    assert.ok((await page.locator('.review-card').innerText()).includes('4.0'))
    await shot('07-order-reviewed-375')
  })

  console.log('\n[8] 确认收货 / 取消订单')
  await step('DELIVERED 订单确认收货 → COMPLETED → 出现去评价', async () => {
    await page.goto(`${BASE}/orders/102`, { waitUntil: 'domcontentloaded' })
    await page.locator('.track-hero').waitFor()
    await page.locator('.od-bar').waitFor()
    assert.ok((await page.locator('.od-bar').innerText()).includes('确认收货'))
    await shot('08-order-delivered-375')
    await page.locator('.od-bar').getByRole('button', { name: /确认收货/ }).click()
    const dialog = page.locator('.van-dialog')
    await dialog.waitFor()
    await dialog.locator('.van-dialog__confirm').click()
    await dialog.waitFor({ state: 'hidden' })
    await page.waitForFunction(() => document.querySelector('.track-hero__title')?.textContent?.includes('订单已完成'))
    await page.locator('.od-bar').getByText('去评价').waitFor()
    assert.equal(state.orders.get(102).status, 'COMPLETED')
    assert.equal(state.calls.confirmPost, 1)
    await page.waitForTimeout(2200) // 等 Toast 消失
    await page.evaluate(() => window.scrollTo(0, 0))
    await shot('08-order-confirmed-375')
  })

  await step('WAIT_ACCEPT 订单取消：原因弹层 → CANCELLED + 模拟退款编号', async () => {
    await page.goto(`${BASE}/orders/107`, { waitUntil: 'domcontentloaded' })
    await page.locator('.track-hero').waitFor()
    await page.locator('.od-bar').getByRole('button', { name: /取消订单/ }).click()
    await page.locator('.sheet').waitFor()
    await shot('08-cancel-sheet-375')
    await page.locator('.cancel-chip', { hasText: '临时有事' }).click()
    await page.locator('.sheet__foot .wg-btn--danger-solid').click()
    await page.waitForFunction(() => document.querySelector('.track-hero__title')?.textContent?.includes('订单已取消'))
    assert.equal(state.orders.get(107).status, 'CANCELLED')
    assert.ok((await page.locator('.od-page').innerText()).includes('模拟退款编号'))
    assert.equal(state.calls.cancelPost, 1)
    await page.waitForTimeout(2200) // 等 Toast 消失
    await page.evaluate(() => window.scrollTo(0, 0))
    await shot('08-order-cancelled-375')
  })

  await step('EXCEPTION 订单详情：异常态 Hero 正常展示', async () => {
    await page.goto(`${BASE}/orders/106`, { waitUntil: 'domcontentloaded' })
    await page.locator('.track-hero').waitFor()
    assert.ok((await page.locator('.track-hero').innerText()).includes('订单异常处理中'))
    await checkLayout('order-exception-375')
    await page.evaluate(() => window.scrollTo(0, 0))
    await shot('08-order-exception-375')
  })

  console.log('\n[9] 订单列表：Tab 筛选 / 进行中轮询 / 非进行中不轮询')
  await step('订单列表渲染、进行中每 2 秒轮询，已完成 Tab 不轮询', async () => {
    await page.goto(`${BASE}/orders`, { waitUntil: 'domcontentloaded' })
    await page.locator('.order-card').first().waitFor()
    await checkLayout('orders-375')
    assert.ok((await page.locator('.orders-page').innerText()).includes('每 2 秒自动刷新'))
    await shot('09-orders-all-375')
    await shot('09-orders-all-375-full', { fullPage: true })

    const before = state.calls.list
    await page.waitForTimeout(2500)
    const after = state.calls.list
    assert.ok(after > before, `进行中订单列表应轮询（${before} -> ${after}）`)

    await page.locator('.orders-tab', { hasText: '已完成' }).click()
    await page.locator('.order-card').first().waitFor()
    await page.waitForTimeout(400)
    const c1 = state.calls.list
    await page.waitForTimeout(2400)
    const c2 = state.calls.list
    assert.equal(c2, c1, `非进行中 Tab 不应轮询（${c1} -> ${c2}）`)
    assert.ok((await page.locator('.order-card').first().innerText()).includes('已完成'))
    await shot('09-orders-completed-375')
    report.checks.ordersListPolling = { allBefore: before, allAfter: after, completedC1: c1, completedC2: c2 }

    await page.locator('.orders-tab', { hasText: '已取消' }).click()
    await page.locator('.order-card').first().waitFor()
    assert.ok((await page.locator('.order-card').first().innerText()).includes('已取消'))
  })

  console.log('\n[10] 地址管理：新增 / 设默认 / 编辑 / 删除')
  await step('地址 CRUD 与默认地址', async () => {
    await page.goto(`${BASE}/address`, { waitUntil: 'domcontentloaded' })
    await page.locator('.address-card').first().waitFor()
    await checkLayout('address-375')
    assert.equal(await page.locator('.address-card').count(), 2)
    await shot('10-address-list-375')

    await page.locator('.address-bar .wg-btn').click()
    await page.locator('.sheet').waitFor()
    await shot('10-address-form-375')
    await page.locator('input[placeholder="请输入收货人姓名"]').fill('陈一航')
    await page.locator('input[placeholder="请输入 11 位手机号"]').fill('13800000002')
    await page.locator('textarea[placeholder^="如：东区"]').fill('西区生活广场 2 号楼 101')
    await page.locator('.loc-chip', { hasText: '西区生活广场' }).click()
    await page.locator('.sheet__foot .wg-btn--primary').click()
    await page.locator('.sheet').waitFor({ state: 'hidden' })
    await page.locator('.address-card', { hasText: '陈一航' }).waitFor()
    assert.equal(await page.locator('.address-card').count(), 3)

    const card = page.locator('.address-card', { hasText: '陈一航' })
    await card.getByRole('button', { name: /设为默认/ }).click()
    await page.waitForFunction(() => [...document.querySelectorAll('.address-card')].some((el) => el.textContent.includes('陈一航') && el.classList.contains('is-default')))
    assert.equal(state.addresses.find((a) => a.receiverName === '陈一航').isDefault, true)

    await card.getByRole('button', { name: /编辑/ }).click()
    await page.locator('.sheet').waitFor()
    await page.locator('textarea[placeholder^="如：东区"]').fill('西区生活广场 2 号楼 102')
    await page.locator('.sheet__foot .wg-btn--primary').click()
    await page.locator('.sheet').waitFor({ state: 'hidden' })
    await page.locator('.address-card', { hasText: '2 号楼 102' }).waitFor()
    await shot('10-address-after-edit-375')

    const edited = page.locator('.address-card', { hasText: '陈一航' })
    await edited.getByRole('button', { name: /删除/ }).click()
    const dialog = page.locator('.van-dialog')
    await dialog.waitFor()
    await dialog.locator('.van-dialog__confirm').click()
    await dialog.waitFor({ state: 'hidden' })
    await page.waitForFunction(() => document.querySelectorAll('.address-card').length === 2)
    assert.equal(state.addresses.some((a) => a.receiverName === '陈一航'), false)
  })

  console.log('\n[11] 个人中心 / 商家入驻申请')
  await step('个人中心信息、脱敏手机号、模拟说明、入驻申请提交', async () => {
    await page.goto(`${BASE}/profile`, { waitUntil: 'domcontentloaded' })
    await page.locator('.profile-user__name').waitFor()
    await checkLayout('profile-375')
    const profileText = await page.locator('.profile-page').innerText()
    assert.ok(profileText.includes('林小满'))
    assert.ok(profileText.includes('138****0001'))
    assert.ok(profileText.includes('消费者'))
    assert.ok(profileText.includes('模拟说明'))
    assert.ok(profileText.includes('不连接真实无人机'))
    await shot('11-profile-375')
    await shot('11-profile-375-full', { fullPage: true })

    await page.locator('.profile-tile', { hasText: '商家入驻申请' }).click()
    await page.waitForURL('**/merchant-apply')
    await page.locator('#apply-shop-name').waitFor()
    await checkLayout('merchant-apply-375')
    await shot('11-merchant-apply-form-375')
    await page.locator('#apply-shop-name').fill('巷口热卤·西区店')
    await page.locator('#apply-contact-name').fill('周叔')
    await page.locator('#apply-phone').fill('13900000002')
    await page.locator('#apply-hours').fill('11:00-22:00')
    await page.locator('textarea[placeholder^="例如：东区食堂"]').fill('西区生活广场 B3 摊位')
    await page.locator('.loc-chip', { hasText: '西区生活广场' }).click()
    await page.locator('#apply-desc').fill('热卤现拌，香辣过瘾，西区无人机直达。')
    await page.locator('.apply-bar__cta').click()
    await page.locator('.apply-status').waitFor()
    assert.ok((await page.locator('.apply-status').innerText()).includes('等待平台审核'))
    assert.equal(state.application.status, 'PENDING')
    await page.waitForTimeout(2300) // 等提交成功 Toast 消失后截图
    await shot('11-merchant-apply-pending-375')
    await page.getByRole('button', { name: /返回个人中心/ }).click()
    await page.waitForURL('**/profile')
  })

  console.log('\n[12] 注册 / 404 / 金额变化提示 / 退出登录')
  await step('服务端金额与前端显示不一致 → 弹窗提示并按服务端金额展示', async () => {
    await page.goto(`${BASE}/dish/1`, { waitUntil: 'domcontentloaded' })
    await page.locator('.dish-title').waitFor()
    await page.locator('.dish-bar__cta').click()
    await page.waitForFunction(() => document.querySelector('.dish-cart-btn .wg-badge')?.textContent?.trim() === '1')
    await page.locator('.dish-cart-btn').click()
    await page.waitForURL('**/cart')
    await page.locator('.cart-bar__cta').click()
    await page.waitForURL('**/checkout')
    await page.locator('.address-card').waitFor()
    await page.locator('#checkout-remark').fill('价格校验')
    state.forceAdjusted = true
    await page.locator('.checkout-bar__cta').click()
    const dialog = page.locator('.van-dialog')
    await dialog.waitFor()
    assert.ok((await dialog.innerText()).includes('金额已按服务端更新'))
    await shot('12-price-adjusted-dialog')
    await dialog.locator('.van-dialog__confirm').click()
    await page.waitForURL(/\/orders\/\d+.*adjusted=1/)
    await page.locator('.od-created').waitFor()
    assert.ok((await page.locator('.od-created').innerText()).includes('金额已按服务端更新'))
    const adjustedId = Number(/\/orders\/(\d+)/.exec(page.url())[1])
    assert.equal(adjustedId, 202)
    assert.equal(state.orders.get(202).totalAmount, round2(26.8 + 2.2))
    await page.waitForTimeout(2300) // 等 Toast 消失后截图
    await shot('12-order-adjusted-375')
  })

  await step('退出登录清理会话；未登录访问订单被守卫带到登录并回原页', async () => {
    await page.goto(`${BASE}/profile`, { waitUntil: 'domcontentloaded' })
    await page.locator('.profile-logout').waitFor()
    await page.locator('.profile-logout').click()
    const dialog = page.locator('.van-dialog')
    await dialog.waitFor()
    await dialog.locator('.van-dialog__confirm').click()
    await page.waitForURL('**/login', { timeout: 10000 })
    const token = await page.evaluate(() => localStorage.getItem('winggo_mobile_token'))
    assert.equal(token, null)
    await page.goto(`${BASE}/orders`, { waitUntil: 'domcontentloaded' })
    await page.waitForURL(/\/login\?redirect=(%2F|\/)orders/)
    await shot('12-login-redirect')
  })

  await step('注册页与 404 视觉检查、无横向溢出（退出登录后）', async () => {
    await page.goto(`${BASE}/register`, { waitUntil: 'domcontentloaded' })
    await page.locator('#reg-username').waitFor()
    await checkLayout('register-375')
    await shot('12-register-375')
    await page.goto(`${BASE}/no-such-route`, { waitUntil: 'domcontentloaded' })
    await page.getByText('这片空域暂时没有航线').waitFor()
    await checkLayout('not-found-375')
    await shot('12-not-found-375')
  })

  await step('结算页新增收货地址：选择弹层 → 新增表单 → 保存后自动选中', async () => {
    await page.goto(`${BASE}/login`, { waitUntil: 'domcontentloaded' })
    await page.locator('#login-account').waitFor()
    await page.getByRole('button', { name: /一键填入/ }).click()
    await page.locator('button[type="submit"]').click()
    await page.waitForURL('**/home', { timeout: 12000 })
    await page.locator('.dish-card').first().waitFor()
    await page.goto(`${BASE}/dish/1`, { waitUntil: 'domcontentloaded' })
    await page.locator('.dish-title').waitFor()
    await page.locator('.dish-bar__cta').click()
    await page.waitForFunction(() => document.querySelector('.dish-cart-btn .wg-badge')?.textContent?.trim() === '1')
    await page.goto(`${BASE}/cart`, { waitUntil: 'domcontentloaded' })
    await page.locator('.cart-bar__cta').click()
    await page.waitForURL('**/checkout')
    await page.locator('.address-card').waitFor()
    await page.locator('.address-card').click()
    await page.locator('.picker-address').first().waitFor()
    await page.locator('.sheet__foot .wg-btn--soft').click()
    await page.locator('input[placeholder="请输入收货人姓名"]').waitFor()
    await page.locator('input[placeholder="请输入收货人姓名"]').fill('新地址测试')
    await page.locator('input[placeholder="请输入 11 位手机号"]').fill('13800000003')
    await page.locator('textarea[placeholder^="如：东区"]').fill('北门驿站 1 号柜')
    await page.locator('.loc-chip', { hasText: '北门驿站' }).click()
    await page.locator('.sheet__foot .wg-btn--primary').click()
    await page.getByRole('dialog', { name: '新增收货地址' }).waitFor({ state: 'hidden' })
    await page.waitForFunction(() => document.querySelector('.address-card')?.textContent?.includes('新地址测试'))
    assert.ok(state.addresses.some((a) => a.receiverName === '新地址测试' && a.addressDetail === '北门驿站 1 号柜'))
    assert.ok((await page.locator('.address-card').innerText()).includes('北门驿站 1 号柜'))
    await shot('12-checkout-new-address')
  })

  console.log('\n[13] 登录回原页（守卫 redirect）')
  await step('未登录访问 /orders → 登录 → 自动回到 /orders', async () => {
    const ctx = await browser.newContext({ viewport: { width: 375, height: 812 }, deviceScaleFactor: 2, locale: 'zh-CN' })
    await ctx.route('**/api/v1/**', apiHandler)
    const p = await ctx.newPage()
    p.setDefaultTimeout(12000)
    await p.goto(`${BASE}/orders`, { waitUntil: 'domcontentloaded' })
    await p.waitForURL(/\/login\?redirect=/)
    await p.locator('#login-account').waitFor()
    await p.getByRole('button', { name: /一键填入/ }).click()
    await p.locator('button[type="submit"]').click()
    await p.waitForURL('**/orders', { timeout: 12000 })
    await p.locator('.order-card').first().waitFor()
    assert.ok((await p.locator('.orders-title').innerText()).includes('我的订单'))
    await p.evaluate(() => window.scrollTo(0, 0))
    await p.screenshot({ path: path.join(OUT, '13-login-back-to-orders.png') })
    report.screenshots.push('13-login-back-to-orders.png')
    await ctx.close()
  })

  console.log('\n[14] 430px 与桌面居中检查')
  await step('430px 视口无横向溢出；桌面 1280px 下保持 430px 手机宽度居中', async () => {
    const wideCtx = await browser.newContext({ viewport: { width: 430, height: 932 }, deviceScaleFactor: 2, isMobile: true, hasTouch: true, locale: 'zh-CN' })
    await wideCtx.route('**/api/v1/**', apiHandler)
    const wide = await wideCtx.newPage()
    wide.setDefaultTimeout(12000)
    await wide.goto(`${BASE}/home`, { waitUntil: 'domcontentloaded' })
    await wide.locator('.dish-card').first().waitFor()
    const wideMetrics = await wide.evaluate(() => ({
      innerWidth: window.innerWidth,
      scrollWidth: document.documentElement.scrollWidth,
      appWidth: Math.round(document.getElementById('app').getBoundingClientRect().width),
    }))
    assert.ok(wideMetrics.scrollWidth <= wideMetrics.innerWidth + 1, `430px 溢出: ${JSON.stringify(wideMetrics)}`)
    assert.ok(wideMetrics.appWidth <= 430)
    await wide.screenshot({ path: path.join(OUT, '14-home-430.png') })
    report.screenshots.push('14-home-430.png')
    report.checks.wide430 = wideMetrics
    await wideCtx.close()

    const deskCtx = await browser.newContext({ viewport: { width: 1280, height: 900 }, deviceScaleFactor: 1, locale: 'zh-CN' })
    await deskCtx.route('**/api/v1/**', apiHandler)
    const desk = await deskCtx.newPage()
    await desk.goto(`${BASE}/home`, { waitUntil: 'domcontentloaded' })
    await desk.locator('.dish-card').first().waitFor()
    const deskMetrics = await desk.evaluate(() => {
      const rect = document.getElementById('app').getBoundingClientRect()
      return {
        innerWidth: window.innerWidth,
        scrollWidth: document.documentElement.scrollWidth,
        appWidth: Math.round(rect.width),
        appLeft: Math.round(rect.left),
        appRight: Math.round(rect.right),
      }
    })
    assert.equal(deskMetrics.appWidth, 430)
    assert.ok(Math.abs(deskMetrics.appLeft - (1280 - 430) / 2) <= 2, `桌面未居中: ${JSON.stringify(deskMetrics)}`)
    await desk.screenshot({ path: path.join(OUT, '14-home-desktop-1280.png') })
    report.screenshots.push('14-home-desktop-1280.png')
    report.checks.desktop1280 = deskMetrics
    await deskCtx.close()
  })

  console.log('\n[15] 控制台错误汇总')
  await step('页面运行期间无 pageerror；console error 仅为可解释项', async () => {
    assert.equal(report.pageErrors.length, 0, `pageErrors: ${JSON.stringify(report.pageErrors)}`)
    const unexpected = report.consoleErrors.filter((t) => !/Failed to load resource.*(404|409|401)/.test(t))
    assert.equal(unexpected.length, 0, `consoleErrors: ${JSON.stringify(unexpected)}`)
    report.consoleErrorsAll = report.consoleErrors
  })

  await context.close()
}

;(async () => {
  try {
    await run()
  } catch (error) {
    report.failure = String(error.stack || error.message || error).slice(0, 2000)
    console.error('\nQA FAILED:', error.message || error)
    if (browser && !failureShotDone) {
      try {
        const pages = browser.contexts().flatMap((c) => c.pages())
        if (pages[0]) {
          await pages[0].screenshot({ path: path.join(OUT, 'failure.png'), fullPage: false })
          report.screenshots.push('failure.png')
        }
      } catch { /* ignore */ }
      failureShotDone = true
    }
    process.exitCode = 1
  } finally {
    writeReport()
    if (browser) await browser.close().catch(() => {})
    const passed = report.steps.filter((s) => s.ok).length
    console.log(`\nQA summary: ${passed}/${report.steps.length} steps passed; screenshots=${report.screenshots.length}; report=${REPORT_PATH}`)
  }
})()
