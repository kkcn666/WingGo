import type { OrderStatus, TimelineItemVO } from '@/types/api'
import { formatClock } from '@/utils/format'

/** 订单状态中文标签（与契约 §2 冻结枚举保持一致）。 */
export const ORDER_STATUS_LABEL: Record<OrderStatus, string> = {
  WAIT_ACCEPT: '待接单',
  ACCEPTED: '已接单',
  READY: '已出餐',
  ASSIGNED: '已派单',
  DELIVERING: '配送中',
  DELIVERED: '已送达',
  COMPLETED: '已完成',
  CANCELLED: '已取消',
  EXCEPTION: '异常',
}

export type StatusTone = 'waiting' | 'progress' | 'done' | 'muted' | 'danger'

/** 订单状态色调（供标签 / 步骤条 / 追踪头部使用）。 */
export const ORDER_STATUS_TONE: Record<OrderStatus, StatusTone> = {
  WAIT_ACCEPT: 'waiting',
  ACCEPTED: 'waiting',
  READY: 'waiting',
  ASSIGNED: 'progress',
  DELIVERING: 'progress',
  DELIVERED: 'progress',
  COMPLETED: 'done',
  CANCELLED: 'muted',
  EXCEPTION: 'danger',
}

/** 进行中：WAIT_ACCEPT ~ DELIVERED（契约 statusGroup=ACTIVE）。 */
export const ACTIVE_ORDER_STATUSES: OrderStatus[] = [
  'WAIT_ACCEPT',
  'ACCEPTED',
  'READY',
  'ASSIGNED',
  'DELIVERING',
  'DELIVERED',
]

/** 消费者可取消状态（最终仍以 availableActions.cancel 为准）。 */
export const CANCELABLE_ORDER_STATUSES: OrderStatus[] = ['WAIT_ACCEPT', 'ACCEPTED', 'READY', 'ASSIGNED']

/**
 * 轮询「终态」：COMPLETED 与 CANCELLED 后订单不会再变化，停止轮询；
 * EXCEPTION 仍可能被管理员恢复（READY）或关闭（CANCELLED），故保持轮询。
 */
export const TERMINAL_ORDER_STATUSES: OrderStatus[] = ['COMPLETED', 'CANCELLED']

export function isActiveOrderStatus(status: string | null | undefined): boolean {
  return Boolean(status && (ACTIVE_ORDER_STATUSES as string[]).includes(status))
}

export function isTerminalOrderStatus(status: string | null | undefined): boolean {
  return Boolean(status && (TERMINAL_ORDER_STATUSES as string[]).includes(status))
}

export function orderStatusLabel(status?: string | null, fallback?: string | null): string {
  if (status && status in ORDER_STATUS_LABEL) return ORDER_STATUS_LABEL[status as OrderStatus]
  return fallback || status || '未知状态'
}

export function orderStatusTone(status?: string | null): StatusTone {
  if (status && status in ORDER_STATUS_TONE) return ORDER_STATUS_TONE[status as OrderStatus]
  return 'muted'
}

/** 消费者端状态说明（仅文案提示，不参与状态机流转）。 */
export function orderStatusHint(status?: string | null): string {
  switch (status) {
    case 'WAIT_ACCEPT':
      return '等待商家接单，起飞前可取消订单'
    case 'ACCEPTED':
      return '商家已接单，正在备餐，起飞前可取消订单'
    case 'READY':
      return '餐品已出餐，等待调度中心派单，起飞前可取消订单'
    case 'ASSIGNED':
      return '无人机已就位装餐，起飞前仍可取消订单'
    case 'DELIVERING':
      return '无人机正在飞行配送，此时不可取消订单'
    case 'DELIVERED':
      return '餐品已送达，请确认收货'
    case 'COMPLETED':
      return '订单已完成'
    case 'CANCELLED':
      return '订单已取消'
    case 'EXCEPTION':
      return '订单出现异常，平台正在处理'
    default:
      return '订单状态更新中'
  }
}

/* ------------------------------ 步骤条 ------------------------------ */

export interface OrderStep {
  key: OrderStatus
  label: string
  state: 'done' | 'current' | 'todo'
  time: string | null
}

export const ORDER_STEP_DEFS: ReadonlyArray<{ key: OrderStatus; label: string }> = [
  { key: 'WAIT_ACCEPT', label: '下单' },
  { key: 'ACCEPTED', label: '接单' },
  { key: 'READY', label: '出餐' },
  { key: 'ASSIGNED', label: '派单' },
  { key: 'DELIVERING', label: '配送' },
  { key: 'DELIVERED', label: '送达' },
  { key: 'COMPLETED', label: '完成' },
]

const NORMAL_FLOW: OrderStatus[] = ORDER_STEP_DEFS.map((item) => item.key)

/**
 * 依据后端 timeline（time 升序）与当前订单状态计算 7 步进度。
 * - 已到达步骤：done；当前最高到达步骤：current；其余：todo。
 * - CANCELLED / EXCEPTION 没有对应的正常步骤，按 timeline 中已出现的正常状态高亮到最后一步。
 */
export function buildOrderSteps(orderStatus: string | null | undefined, timeline?: TimelineItemVO[] | null): OrderStep[] {
  const items = Array.isArray(timeline) ? timeline : []
  const timeByStatus: Partial<Record<OrderStatus, string>> = {}

  for (const item of items) {
    if (!item || !item.status || !item.time) continue
    const key = item.status as OrderStatus
    if (key in ORDER_STATUS_LABEL && timeByStatus[key] === undefined) {
      timeByStatus[key] = item.time
    }
  }

  const flowIndex = new Map<OrderStatus, number>(NORMAL_FLOW.map((status, index) => [status, index]))
  let highest = -1
  for (const status of NORMAL_FLOW) {
    if (timeByStatus[status] !== undefined) highest = Math.max(highest, flowIndex.get(status) ?? -1)
  }
  const statusIndex = orderStatus ? flowIndex.get(orderStatus as OrderStatus) : undefined
  if (statusIndex !== undefined && statusIndex !== null) highest = Math.max(highest, statusIndex)
  if (highest < 0) highest = 0

  return ORDER_STEP_DEFS.map((def, index) => {
    let state: OrderStep['state'] = 'todo'
    if (index < highest) state = 'done'
    else if (index === highest) state = 'current'
    return {
      key: def.key,
      label: def.label,
      state,
      time: timeByStatus[def.key] ?? null,
    }
  })
}

/* ------------------------------ 阶段文案 ------------------------------ */

export interface PhaseCopy {
  title: string
  subtitle: string
  tone: StatusTone
}

/**
 * 追踪头部阶段文案：优先尊重订单特殊状态（取消 / 异常 / 已完成），
 * 其余按 tracking.phase（任务状态优先）展示。文案仅用于解释，不推动任何状态。
 */
export function getPhaseCopy(phase: string | null | undefined, orderStatus?: string | null): PhaseCopy {
  if (orderStatus === 'CANCELLED') {
    return {
      title: '订单已取消',
      subtitle: '订单已取消；如已模拟支付，模拟退款信息已记录在订单详情中。',
      tone: 'muted',
    }
  }
  if (orderStatus === 'EXCEPTION') {
    return {
      title: '订单异常处理中',
      subtitle:
        phase === 'RETURNING'
          ? '无人机正在安全返航，平台正在处理异常，请留意订单状态更新。'
          : '平台正在处理异常，请留意订单状态更新。',
      tone: 'danger',
    }
  }
  if (orderStatus === 'COMPLETED') {
    if (phase === 'RETURNING') {
      return { title: '订单已完成', subtitle: '餐品已送达，无人机正在返航。', tone: 'done' }
    }
    if (phase === 'CHARGING') {
      return { title: '订单已完成', subtitle: '餐品已送达，无人机已返回机巢充电。', tone: 'done' }
    }
    return { title: '订单已完成', subtitle: '感谢使用翼递WingGo，期待再次为你起飞。', tone: 'done' }
  }

  switch (phase) {
    case 'WAIT_ACCEPT':
      return { title: '等待商家接单', subtitle: '订单已提交，等待商家确认接单。', tone: 'waiting' }
    case 'ACCEPTED':
      return { title: '商家备餐中', subtitle: '商家已接单，正在准备你的餐品。', tone: 'waiting' }
    case 'READY':
      return { title: '等待无人机派单', subtitle: '餐品已出餐，调度中心正在匹配无人机。', tone: 'waiting' }
    case 'LOADING':
      return { title: '无人机装载中', subtitle: '无人机已到达取餐点，正在装载餐品，即将起飞。', tone: 'progress' }
    case 'DELIVERING':
      return { title: '无人机配送中', subtitle: '无人机正在飞往收货点，请留意取餐通知。', tone: 'progress' }
    case 'LANDING':
      return { title: '无人机降落中', subtitle: '即将抵达收货点，请前往取餐。', tone: 'progress' }
    case 'DELIVERED':
      return { title: '餐品已送达', subtitle: '请确认收到餐品；无人机正在返航。', tone: 'progress' }
    case 'RETURNING':
      return { title: '无人机返航中', subtitle: '餐品已送达，请确认收货；无人机正在返航。', tone: 'progress' }
    case 'CHARGING':
      return { title: '无人机充电中', subtitle: '餐品已送达，无人机已返回机巢充电。', tone: 'progress' }
    case 'COMPLETED':
      return { title: '配送已完成', subtitle: '感谢使用翼递WingGo，期待再次为你起飞。', tone: 'done' }
    default:
      return { title: '订单处理中', subtitle: '请稍候，订单状态正在更新。', tone: 'waiting' }
  }
}

/**
 * 预计时间文案：
 * - 去程阶段：送达时间；返航阶段：返回机巢时间；充电阶段：充电完成时间。
 * - 所有数值直接来自 tracking（estimatedMinutesRemaining / estimatedArrivalAt），前端不推算。
 */
export function getEtaCopy(
  phase: string | null | undefined,
  orderStatus: string | null | undefined,
  minutes: number | null | undefined,
  arrivalAt?: string | null,
): string {
  if (orderStatus === 'CANCELLED' || orderStatus === 'EXCEPTION') return ''
  if (minutes === null || minutes === undefined || !Number.isFinite(Number(minutes))) return ''
  const mins = Math.max(0, Math.round(Number(minutes)))
  const clock = arrivalAt ? formatClock(arrivalAt, false, '') : ''
  const suffix = clock ? `预计 ${clock} 送达 · 约 ${mins} 分钟` : `预计约 ${mins} 分钟送达`

  switch (phase) {
    case 'LOADING':
    case 'DELIVERING':
    case 'LANDING':
      return suffix
    case 'RETURNING':
      return clock ? `预计 ${clock} 返回机巢 · 约 ${mins} 分钟` : `预计约 ${mins} 分钟返回机巢`
    case 'CHARGING':
      return clock ? `预计 ${clock} 充电完成 · 约 ${mins} 分钟` : `预计约 ${mins} 分钟充电完成`
    default:
      return ''
  }
}

/* ------------------------------ 其它标签 ------------------------------ */

export function payStatusLabel(status?: string | null): string {
  if (!status) return '—'
  const map: Record<string, string> = {
    SIMULATED_PAID: '模拟支付成功',
    SIMULATED_REFUNDED: '模拟退款完成',
    REFUNDED: '模拟退款完成',
    UNPAID: '待支付',
  }
  return map[status] ?? status
}

export function operatorRoleLabel(role?: string | null): string {
  switch (role) {
    case 'CUSTOMER':
      return '消费者'
    case 'MERCHANT':
      return '商家'
    case 'ADMIN':
      return '平台'
    case 'SYSTEM':
      return '系统'
    default:
      return role || ''
  }
}

/** 时间线事件中文（优先用于展示事件语义；未知事件回退后端 statusLabel）。 */
export const TIMELINE_EVENT_LABEL: Record<string, string> = {
  ORDER_CREATED: '提交订单',
  ORDER_ACCEPTED: '商家已接单',
  ORDER_REJECTED: '商家拒单',
  ORDER_READY: '商家已出餐',
  ORDER_DISPATCHED: '无人机已派单',
  DELIVERY_STARTED: '无人机起飞配送',
  ORDER_DELIVERED: '餐品已送达',
  ORDER_CONFIRMED: '已确认收货',
  ORDER_CANCELLED: '订单已取消',
  ORDER_EXCEPTION: '订单异常',
  EXCEPTION_CLOSED: '异常已关闭',
  ORDER_REOPENED: '恢复待派单',
}

export function timelineEventLabel(event?: string | null, fallback?: string | null): string {
  if (event && event in TIMELINE_EVENT_LABEL) return TIMELINE_EVENT_LABEL[event]
  return fallback || event || '状态更新'
}

/**
 * 依据 availableActions 判定动作是否允许；仅当后端未提供该布尔字段时回退到状态判断。
 * 取消订单严格要求使用 availableActions.cancel（缺失时才回退）。
 */
export function isActionAllowed(
  actions: { cancel?: unknown; confirmReceipt?: unknown; review?: unknown } | null | undefined,
  key: 'cancel' | 'confirmReceipt' | 'review',
  fallback: boolean,
): boolean {
  const value = actions?.[key]
  if (typeof value === 'boolean') return value
  return fallback
}
