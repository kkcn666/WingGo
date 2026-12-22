/**
 * 翼递 WingGo · 状态中文映射与业务常量（与契约 §2 冻结枚举保持一致）
 * 页面禁止直接展示英文枚举；所有状态统一通过 StatusTag / 本文件映射为中文。
 */
import type {
  AdvanceEvent,
  AuditStatus,
  DishSaleStatus,
  DroneStatus,
  ExceptionDecision,
  NestStatus,
  OrderStatus,
  Role,
  TaskStatus,
} from '@/api/types'

export type StatusTone =
  | 'neutral'
  | 'teal'
  | 'cyan'
  | 'emerald'
  | 'blue'
  | 'sky'
  | 'amber'
  | 'orange'
  | 'rose'
  | 'indigo'
  | 'violet'

export interface StatusMeta {
  label: string
  tone: StatusTone
}

export type StatusKind = 'order' | 'drone' | 'task' | 'audit' | 'dish' | 'nest' | 'role'

export const ROLE_LABELS: Record<Role, string> = {
  ADMIN: '平台管理员',
  MERCHANT: '商家',
  CUSTOMER: '消费者',
}

export const ROLE_TONES: Record<Role, StatusTone> = {
  ADMIN: 'indigo',
  MERCHANT: 'teal',
  CUSTOMER: 'neutral',
}

export const OPERATOR_ROLE_LABELS: Record<string, string> = {
  ADMIN: '管理员',
  MERCHANT: '商家',
  CUSTOMER: '消费者',
  SYSTEM: '系统',
}

export const ORDER_STATUS_META: Record<OrderStatus, StatusMeta> = {
  WAIT_ACCEPT: { label: '待接单', tone: 'amber' },
  ACCEPTED: { label: '已接单', tone: 'sky' },
  READY: { label: '已出餐 · 待派单', tone: 'teal' },
  ASSIGNED: { label: '已派单', tone: 'indigo' },
  DELIVERING: { label: '配送中', tone: 'blue' },
  DELIVERED: { label: '已送达', tone: 'cyan' },
  COMPLETED: { label: '已完成', tone: 'emerald' },
  CANCELLED: { label: '已取消', tone: 'neutral' },
  EXCEPTION: { label: '异常', tone: 'rose' },
}

export const DRONE_STATUS_META: Record<DroneStatus, StatusMeta> = {
  STANDBY: { label: '待命', tone: 'teal' },
  LOADING: { label: '待装', tone: 'amber' },
  DELIVERING: { label: '配送中', tone: 'blue' },
  LANDING: { label: '降落中', tone: 'violet' },
  RETURNING: { label: '返航中', tone: 'sky' },
  CHARGING: { label: '充电中', tone: 'orange' },
}

export const TASK_STATUS_META: Record<TaskStatus, StatusMeta> = {
  LOADING: { label: '待装', tone: 'amber' },
  DELIVERING: { label: '配送中', tone: 'blue' },
  LANDING: { label: '降落中', tone: 'violet' },
  RETURNING: { label: '返航中', tone: 'sky' },
  CHARGING: { label: '充电中', tone: 'orange' },
  COMPLETED: { label: '已完成', tone: 'emerald' },
  CANCELLED: { label: '已取消', tone: 'neutral' },
  EXCEPTION: { label: '异常', tone: 'rose' },
}

export const AUDIT_STATUS_META: Record<AuditStatus, StatusMeta> = {
  PENDING: { label: '待审核', tone: 'amber' },
  APPROVED: { label: '已通过', tone: 'emerald' },
  REJECTED: { label: '已驳回', tone: 'rose' },
}

export const DISH_STATUS_META: Record<DishSaleStatus, StatusMeta> = {
  ON_SALE: { label: '已上架', tone: 'teal' },
  OFF_SALE: { label: '已下架', tone: 'neutral' },
}

export const NEST_STATUS_META: Record<NestStatus, StatusMeta> = {
  ENABLED: { label: '启用中', tone: 'teal' },
  DISABLED: { label: '已停用', tone: 'neutral' },
}

const STATUS_MAPS: Record<StatusKind, Record<string, StatusMeta>> = {
  order: ORDER_STATUS_META,
  drone: DRONE_STATUS_META,
  task: TASK_STATUS_META,
  audit: AUDIT_STATUS_META,
  dish: DISH_STATUS_META,
  nest: NEST_STATUS_META,
  role: { ADMIN: { label: ROLE_LABELS.ADMIN, tone: ROLE_TONES.ADMIN }, MERCHANT: { label: ROLE_LABELS.MERCHANT, tone: ROLE_TONES.MERCHANT }, CUSTOMER: { label: ROLE_LABELS.CUSTOMER, tone: ROLE_TONES.CUSTOMER } },
}

/** 解析状态中文与色调；未知值兜底为“未知状态”，不裸露英文枚举 */
export function resolveStatus(kind: StatusKind, value: string | null | undefined): StatusMeta {
  if (!value) return { label: '—', tone: 'neutral' }
  return STATUS_MAPS[kind][value] ?? { label: value, tone: 'neutral' }
}

export const ORDER_STATUS_OPTIONS: Array<{ value: OrderStatus; label: string }> = (
  Object.keys(ORDER_STATUS_META) as OrderStatus[]
).map((value) => ({ value, label: ORDER_STATUS_META[value].label }))

export const DRONE_STATUS_OPTIONS: Array<{ value: DroneStatus; label: string }> = (
  Object.keys(DRONE_STATUS_META) as DroneStatus[]
).map((value) => ({ value, label: DRONE_STATUS_META[value].label }))

export const AUDIT_STATUS_OPTIONS: Array<{ value: AuditStatus; label: string }> = (
  Object.keys(AUDIT_STATUS_META) as AuditStatus[]
).map((value) => ({ value, label: AUDIT_STATUS_META[value].label }))

export const DISH_STATUS_OPTIONS: Array<{ value: DishSaleStatus; label: string }> = (
  Object.keys(DISH_STATUS_META) as DishSaleStatus[]
).map((value) => ({ value, label: DISH_STATUS_META[value].label }))

export const NEST_STATUS_OPTIONS: Array<{ value: NestStatus; label: string }> = (
  Object.keys(NEST_STATUS_META) as NestStatus[]
).map((value) => ({ value, label: NEST_STATUS_META[value].label }))

/** 调度中心队列 Tab */
export type DispatchQueueTab = 'pending' | 'active' | 'exception'

/** 无人机状态在机队面板中的固定展示顺序 */
export const DRONE_STATUS_ORDER: DroneStatus[] = [
  'STANDBY',
  'LOADING',
  'DELIVERING',
  'LANDING',
  'RETURNING',
  'CHARGING',
]

/** 配送手动推进事件（严格来自 tracking.allowedEvents，前端不自行判断跳转） */
export interface AdvanceEventMeta {
  event: AdvanceEvent
  /** 控制按钮标题 */
  title: string
  /** 简短动作名 */
  short: string
  /** 一句话解释 */
  description: string
  /** 二次确认标题 */
  confirmTitle: string
  /** 二次确认说明 */
  confirmDescription: string
  tone: 'teal' | 'sky' | 'indigo' | 'amber' | 'emerald'
}

export const ADVANCE_EVENT_META: Record<AdvanceEvent, AdvanceEventMeta> = {
  START_DELIVERY: {
    event: 'START_DELIVERY',
    title: '装餐完成 · 起飞',
    short: '起飞',
    description: '确认餐品已装载，无人机从机巢起飞，前往收货点。',
    confirmTitle: '确认装餐完成并起飞？',
    confirmDescription: '订单将进入「配送中」，无人机与配送任务同步推进，电量将按去程能耗扣减并追加去程轨迹点。该动作不可回退。',
    tone: 'teal',
  },
  BEGIN_LANDING: {
    event: 'BEGIN_LANDING',
    title: '到达上空 · 开始降落',
    short: '开始降落',
    description: '无人机抵达收货点上空，进入降落阶段（订单仍为配送中）。',
    confirmTitle: '确认无人机已到达收货点上空并开始降落？',
    confirmDescription: '无人机与配送任务将进入「降落中」，系统扣减降落能耗并补全至收货点的轨迹；订单状态保持「配送中」。',
    tone: 'sky',
  },
  CONFIRM_DELIVERED: {
    event: 'CONFIRM_DELIVERED',
    title: '确认送达',
    short: '确认送达',
    description: '餐品已交付收货人，无人机开始返航，等待消费者确认收货。',
    confirmTitle: '确认餐品已送达收货人？',
    confirmDescription: '订单将进入「已送达」，无人机与任务转入「返航中」并清空当前载重；消费者可在移动端确认收货。',
    tone: 'indigo',
  },
  CONFIRM_RETURNED: {
    event: 'CONFIRM_RETURNED',
    title: '确认返航到位',
    short: '返航到位',
    description: '无人机已回到机巢，开始充电。',
    confirmTitle: '确认无人机已返航回到机巢？',
    confirmDescription: '无人机与任务进入「充电中」，系统扣减返航能耗并追加返航轨迹；随后可执行「充电完成」。',
    tone: 'amber',
  },
  COMPLETE_CHARGING: {
    event: 'COMPLETE_CHARGING',
    title: '充电完成 · 恢复待命',
    short: '充电完成',
    description: '电量恢复满电，无人机重新待命，配送任务结束。',
    confirmTitle: '确认无人机充电完成并恢复待命？',
    confirmDescription: '无人机电量将恢复至配置的目标电量并回到「待命」，配送任务标记「已完成」，本次配送链路结束。',
    tone: 'emerald',
  },
}

export const ADVANCE_EVENT_ORDER: AdvanceEvent[] = [
  'START_DELIVERY',
  'BEGIN_LANDING',
  'CONFIRM_DELIVERED',
  'CONFIRM_RETURNED',
  'COMPLETE_CHARGING',
]

export const EXCEPTION_DECISION_META: Record<ExceptionDecision, { label: string; confirmTitle: string; confirmDescription: string; confirmButton: string }> = {
  REOPEN: {
    label: '恢复为待派单',
    confirmTitle: '确认将异常订单恢复为待派单？',
    confirmDescription: '仅 READY / 装餐阶段登记的异常且无人机已释放时可恢复。恢复后订单回到「已出餐 · 待派单」，原任务取消、异常记录置为已重新打开，可重新自动或人工派单。',
    confirmButton: '确认恢复',
  },
  CLOSE: {
    label: '关闭异常并取消订单',
    confirmTitle: '确认关闭异常并取消订单？',
    confirmDescription: '关闭后订单将变为「已取消」并生成模拟退款编号；若仍绑定无人机或任务将一并回收至待命/取消，异常记录关闭。该操作不可恢复。',
    confirmButton: '确认关闭并取消',
  },
}

/** 异常登记快捷原因（仅作输入辅助，最终以管理员填写内容为准） */
export const EXCEPTION_QUICK_REASONS: string[] = [
  '天气突变，暂停飞行',
  '无人机状态异常，无法继续配送',
  '收货点不具备安全降落条件',
  '餐品撒漏，无法正常交付',
]

/** 商家拒单快捷原因 */
export const REJECT_QUICK_REASONS: string[] = [
  '食材售罄，无法出餐',
  '门店临时忙碌，无法及时备餐',
  '顾客备注需求无法满足',
  '菜品暂时下架',
]

/** 审核快捷意见（通过 / 驳回均可选填，驳回时必填） */
export const AUDIT_QUICK_REMARKS: string[] = ['资料齐全，符合入驻要求', '证照信息不清晰，请补充后重新提交', '菜品图片与描述不完整，请修改后重提']

export const PAGE_SIZE_OPTIONS: number[] = [10, 20, 50]

/** 订单/任务时间线事件中文（用于时间线辅助展示，后端 statusLabel 优先） */
export const ORDER_EVENT_LABELS: Record<string, string> = {
  ORDER_CREATED: '订单创建并完成模拟支付',
  ORDER_ACCEPTED: '商家接单',
  ORDER_REJECTED: '商家拒单',
  ORDER_READY: '商家上报出餐',
  ORDER_DISPATCHED: '调度派单',
  ORDER_REASSIGNED: '人工选择无人机派单',
  DELIVERY_STARTED: '装餐完成并起飞',
  LANDING_STARTED: '开始降落',
  ORDER_DELIVERED: '确认送达',
  ORDER_CONFIRMED: '消费者确认收货',
  ORDER_COMPLETED: '订单完成',
  ORDER_CANCELLED: '订单取消',
  ORDER_EXCEPTION: '登记配送异常',
  EXCEPTION_CLOSED: '关闭异常并取消订单',
  ORDER_REOPENED: '异常恢复为待派单',
}

/** 默认示意图（本地静态资源，加载失败会由 SmartImage 兜底） */
export const FALLBACK_DISH_IMAGE = '/images/placeholder-dish.svg'
export const FALLBACK_LOGO_IMAGE = '/images/placeholder-shop.svg'
