/**
 * 翼递WingGo · 接口与数据契约类型（v1.1，2026-12-20）
 * 所有字段名、枚举值与 docs/接口与数据契约.md §4–§7 保持一致；不额外发明后端字段。
 * 时间统一为 Asia/Shanghai，JSON 格式 yyyy-MM-dd HH:mm:ss；金额为 2 位小数数字。
 */

/* ------------------------------ 通用结构 ------------------------------ */

export interface ApiResult<T> {
  code: number
  message: string
  data: T
  timestamp: string
}

export interface PageResult<T> {
  items: T[]
  total: number
  page: number
  size: number
  pages: number
}

/** 分页查询通用参数（page 从 1 开始，size 1–100） */
export interface PageQuery {
  page?: number
  size?: number
}

/* ------------------------------ 枚举 ------------------------------ */

export type Role = 'ADMIN' | 'MERCHANT' | 'CUSTOMER'

export type OrderStatus =
  | 'WAIT_ACCEPT'
  | 'ACCEPTED'
  | 'READY'
  | 'ASSIGNED'
  | 'DELIVERING'
  | 'DELIVERED'
  | 'COMPLETED'
  | 'CANCELLED'
  | 'EXCEPTION'

export type DroneStatus = 'STANDBY' | 'LOADING' | 'DELIVERING' | 'LANDING' | 'RETURNING' | 'CHARGING'

export type TaskStatus =
  | 'LOADING'
  | 'DELIVERING'
  | 'LANDING'
  | 'RETURNING'
  | 'CHARGING'
  | 'COMPLETED'
  | 'CANCELLED'
  | 'EXCEPTION'

export type AuditStatus = 'PENDING' | 'APPROVED' | 'REJECTED'

export type DishSaleStatus = 'ON_SALE' | 'OFF_SALE'

export type NestStatus = 'ENABLED' | 'DISABLED'

export type AdvanceEvent =
  | 'START_DELIVERY'
  | 'BEGIN_LANDING'
  | 'CONFIRM_DELIVERED'
  | 'CONFIRM_RETURNED'
  | 'COMPLETE_CHARGING'

export type ExceptionDecision = 'CLOSE' | 'REOPEN'

export type OrderStatusGroup = 'ACTIVE' | 'COMPLETED' | 'CLOSED' | 'DISPATCH_ACTIVE'

/* ------------------------------ 认证与用户 ------------------------------ */

export interface LoginPayload {
  /** username 或 phone */
  account: string
  password: string
}

export interface UserVO {
  id: number
  username: string
  phone: string
  maskedPhone: string
  nickname: string
  role: Role
  roleLabel: string
  merchantId: number | null
  merchantStatus: AuditStatus | null
  merchantName: string | null
}

export interface AuthVO {
  token: string
  tokenType: 'Bearer' | string
  expiresInSeconds: number
  user: UserVO
}

/* ------------------------------ 商家 / 菜品 / 评价 ------------------------------ */

export interface MerchantVO {
  id: number
  ownerUserId: number
  shopName: string
  contactName: string
  contactPhone: string
  description: string
  addressDetail: string
  pickupX: number
  pickupY: number
  businessHours: string
  logoUrl: string
  status: AuditStatus
  statusLabel: string
  auditRemark: string | null
  auditedAt: string | null
  createdAt: string
  updatedAt: string
  rating: number
  reviewCount: number
  dishCount: number
}

export interface MerchantAuditPayload {
  approved: boolean
  remark?: string
}

export interface MerchantProfilePayload {
  shopName?: string
  contactName?: string
  contactPhone?: string
  description?: string
  addressDetail?: string
  pickupX?: number
  pickupY?: number
  businessHours?: string
  logoUrl?: string
}

export interface CategoryVO {
  id: number
  merchantId: number
  name: string
  sortOrder: number
  dishCount?: number
  createdAt?: string
}

export interface CategoryPayload {
  name: string
  sortOrder?: number
}

export interface DishVO {
  id: number
  merchantId: number
  merchantName: string
  categoryId: number
  categoryName: string
  name: string
  description: string
  price: number
  weightGrams: number
  imageUrl: string
  status: DishSaleStatus
  statusLabel: string
  auditStatus: AuditStatus
  auditLabel: string
  auditRemark: string | null
  salesCount: number
  createdAt: string
  updatedAt: string
}

/** 商家新增 / 编辑菜品（D-14 / D-15）。不传 status，上下架走独立 PATCH 接口。 */
export interface DishPayload {
  name: string
  categoryId: number
  description?: string
  price: number
  weightGrams: number
  imageUrl?: string
}

export interface DishAuditPayload {
  approved: boolean
  remark?: string
}

export interface ReviewVO {
  id: number
  orderId: number
  orderNo: string
  userId: number
  userNickname: string
  merchantId: number
  merchantName: string
  rating: number
  content: string
  tags: string[]
  createdAt: string
}

export interface ReviewSummaryVO {
  averageRating: number
  reviewCount: number
  ratingDistribution: Array<{ rating: number; count: number }>
}

/* ------------------------------ 订单 / 配送追踪 ------------------------------ */

export interface TimelineItemVO {
  status: string
  statusLabel: string
  event: string
  time: string
  remark: string | null
  operatorRole: string
}

export interface OrderSummaryVO {
  id: number
  orderNo: string
  customerId: number
  customerNickname: string
  merchantId: number
  merchantName: string
  totalAmount: number
  productAmount: number
  deliveryFee: number
  totalWeightGrams: number
  status: OrderStatus
  statusLabel: string
  itemCount: number
  coverImage: string
  itemSummary: string
  receiverAddress: string
  receiverName: string
  createdAt: string
  acceptedAt: string | null
  readyAt: string | null
  assignedAt: string | null
  deliveringAt: string | null
  deliveredAt: string | null
  completedAt: string | null
  cancelledAt: string | null
  exceptionAt: string | null
  reviewed: boolean
  droneId: number | null
  droneCode: string | null
  droneStatus: DroneStatus | null
  taskId: number | null
  taskStatus: TaskStatus | null
}

export interface OrderItemVO {
  id: number
  dishId: number
  dishName: string
  dishImage: string
  unitPrice: number
  quantity: number
  weightGrams: number
  subtotal: number
}

export interface OrderDroneVO {
  id: number
  code: string
  model: string
  status: DroneStatus
  statusLabel: string
  batteryPercent: number
  nestId: number
  nestName: string
}

export interface OrderTaskVO {
  id: number
  taskNo: string
  status: TaskStatus
  statusLabel: string
  droneId: number
  nestId: number
  createdAt: string | null
  startedAt: string | null
  deliveredAt: string | null
  returnedAt: string | null
  completedAt: string | null
}

export interface OrderAvailableActions {
  accept?: boolean
  reject?: boolean
  ready?: boolean
  cancel?: boolean
  confirmReceipt?: boolean
  review?: boolean
  dispatch?: boolean
  exception?: boolean
  advanceEvents?: AdvanceEvent[]
  resolveException?: ExceptionDecision[]
}

export interface OrderDetailVO extends OrderSummaryVO {
  remark: string | null
  payStatus: string
  paymentNo: string | null
  paidAt: string | null
  refundNo: string | null
  cancelReason: string | null
  exceptionReason: string | null
  exceptionRecoverable: boolean | null
  receiverPhone: string | null
  receiverX: number | null
  receiverY: number | null
  pickupName: string | null
  pickupAddress: string | null
  pickupX: number | null
  pickupY: number | null
  items: OrderItemVO[]
  review: ReviewVO | null
  timeline: TimelineItemVO[]
  drone: OrderDroneVO | null
  task: OrderTaskVO | null
  availableActions: OrderAvailableActions | null
}

export interface RoutePoint {
  x: number
  y: number
  kind: 'NEST' | 'WAYPOINT' | 'PICKUP' | 'DELIVERY' | string
}

export interface TraveledPoint extends RoutePoint {
  seq: number
  recordedAt: string
}

export interface CurrentPosition {
  x: number
  y: number
}

export interface TrackingDroneVO {
  id: number
  code: string
  model: string
  status: DroneStatus
  statusLabel: string
  batteryPercent: number
  nestId: number
  nestName: string
  currentLoadGrams: number
  maxPayloadGrams: number
  currentTaskId: number | null
  currentOrderNo: string | null
}

export interface TrackingTaskVO {
  id: number
  taskNo: string
  status: TaskStatus
  statusLabel: string
  droneId: number
  droneCode: string
  nestId: number
  nestName: string
  createdAt: string | null
  startedAt: string | null
  deliveredAt: string | null
  returnedAt: string | null
  completedAt: string | null
}

export interface TrackingVO {
  orderId: number
  orderNo: string
  orderStatus: OrderStatus
  orderStatusLabel: string
  phase: string
  phaseLabel: string
  timeline: TimelineItemVO[]
  drone: TrackingDroneVO | null
  task: TrackingTaskVO | null
  route: RoutePoint[]
  traveled: TraveledPoint[]
  currentPosition: CurrentPosition | null
  progressPercent: number
  estimatedMinutesRemaining: number | null
  standardSpeed?: number
  automaticFlight?: boolean
  estimatedArrivalAt: string | null
  allowedEvents: AdvanceEvent[]
  simulationNotice: string
}

/* ------------------------------ 派单 ------------------------------ */

export interface DispatchThresholdVO {
  energyPer100Units: number
  takeoffEnergyPercent: number
  landingEnergyPercent: number
  safetyMarginPercent: number
  chargingTargetPercent: number
}

export interface CandidateVO {
  droneId: number
  droneCode: string
  model: string
  nestId: number
  nestName: string
  nestStatus: NestStatus
  status: DroneStatus
  statusLabel: string
  batteryPercent: number
  maxPayloadGrams: number
  currentLoadGrams: number
  remainingPayloadGrams: number
  orderWeightGrams: number
  distanceToPickup: number
  outboundDistance: number
  returnDistance: number
  estimatedOutboundEnergy: number
  estimatedReturnEnergy: number
  requiredEnergy: number
  energyEnough: boolean
  payloadEnough: boolean
  nestAvailable: boolean
  statusReady: boolean
  eligible: boolean
  reasons: string[]
  rank: number | null
}

export interface CandidateListVO {
  orderId: number
  orderNo: string
  orderWeightGrams: number
  pickupX: number
  pickupY: number
  receiverX: number
  receiverY: number
  eligibleCount: number
  candidates: CandidateVO[]
  thresholds: DispatchThresholdVO
}

export interface DispatchResultVO {
  success: true
  idempotent: boolean
  orderId: number
  orderNo: string
  taskId: number
  taskNo: string
  droneId: number
  droneCode: string
  droneStatus: DroneStatus
  droneBatteryPercent: number
  assignedAt: string
  message: string
}

export interface DispatchFailureVO {
  success: false
  orderId: number
  orderNo: string
  reason: string
  eligibleCount: number
  candidates: CandidateVO[]
  thresholds: DispatchThresholdVO
}

export interface AssignPayload {
  droneId: number
}

/* ------------------------------ 机队 / 机巢 ------------------------------ */

export interface NestVO {
  id: number
  code: string
  name: string
  locationName: string
  x: number
  y: number
  capacity: number
  status: NestStatus
  statusLabel: string
  remark: string | null
  droneCount: number
  availableDroneCount: number
  createdAt: string
  updatedAt: string
}

export interface NestPayload {
  code: string
  name: string
  locationName: string
  x: number
  y: number
  capacity: number
  status?: NestStatus
  remark?: string
}

export interface DroneVO {
  id: number
  code: string
  model: string
  nestId: number
  nestName: string
  status: DroneStatus
  statusLabel: string
  batteryPercent: number
  maxPayloadGrams: number
  currentLoadGrams: number
  remainingPayloadGrams: number
  ratedEnduranceMinutes: number | null
  energyPer100Units: number | null
  currentTaskId: number | null
  currentOrderId: number | null
  currentOrderNo: string | null
  currentTaskStatus: TaskStatus | null
  remark: string | null
  createdAt: string
  updatedAt: string
}

export interface DroneCreatePayload {
  code: string
  model: string
  nestId: number
  maxPayloadGrams: number
  ratedEnduranceMinutes?: number
  energyPer100Units?: number
  initialBatteryPercent: number
  remark?: string
}

/** H-10 不接收 status / battery / currentLoad / currentTask / code。 */
export interface DroneUpdatePayload {
  model: string
  nestId: number
  maxPayloadGrams: number
  ratedEnduranceMinutes?: number
  energyPer100Units?: number
  remark?: string
}

/* ------------------------------ 看板 ------------------------------ */

export interface DashboardOverviewVO {
  totalOrders: number
  todayOrders: number
  completedOrders: number
  cancelledOrders: number
  exceptionOrders: number
  completionRate: number
  todaySimulatedTurnover: number
  averageDeliveryMinutes: number
}

export interface DashboardStatusCountVO {
  status: string
  label: string
  count: number
}

export interface DashboardTrendPointVO {
  date: string
  orderCount: number
  completedCount: number
}

export interface FleetSummaryVO {
  totalDrones: number
  standbyCount: number
  averageBattery: number
  lowBatteryCount: number
}

export interface TopMerchantVO {
  merchantId: number
  shopName: string
  orderCount: number
  amount: number
}

export interface TopDishVO {
  dishId: number
  dishName: string
  quantity: number
  amount: number
}

export interface DashboardVO {
  overview: DashboardOverviewVO
  statusDistribution: DashboardStatusCountVO[]
  orderTrend: DashboardTrendPointVO[]
  fleetSummary: FleetSummaryVO
  fleetStatusDistribution: DashboardStatusCountVO[]
  topMerchants: TopMerchantVO[]
  topDishes: TopDishVO[]
  generatedAt: string
}

/* ------------------------------ 商家订单工作台 ------------------------------ */

export type MerchantOrderStatsVO = {
  total: number
} & Record<OrderStatus, number>

/* ------------------------------ 查询参数 ------------------------------ */

export interface AdminOrderQuery extends PageQuery {
  keyword?: string
  status?: OrderStatus | ''
  statusGroup?: OrderStatusGroup | ''
  merchantId?: number
  dateFrom?: string
  dateTo?: string
}

export interface MerchantOrderQuery extends PageQuery {
  status?: OrderStatus | ''
  statusGroup?: OrderStatusGroup | ''
  keyword?: string
}

export interface AdminMerchantQuery extends PageQuery {
  status?: AuditStatus | ''
  keyword?: string
}

export interface AdminDishQuery extends PageQuery {
  merchantId?: number
  auditStatus?: AuditStatus | ''
  status?: DishSaleStatus | ''
  keyword?: string
}

export interface MerchantDishQuery extends PageQuery {
  keyword?: string
  categoryId?: number
  status?: DishSaleStatus | ''
  auditStatus?: AuditStatus | ''
}

export interface NestQuery extends PageQuery {
  keyword?: string
  status?: NestStatus | ''
}

export interface DroneQuery extends PageQuery {
  status?: DroneStatus | ''
  nestId?: number
  keyword?: string
}

/* ------------------------------ 请求体辅助 ------------------------------ */

export interface AdvanceDeliveryPayload {
  event: AdvanceEvent
  remark?: string
}

export interface ExceptionRegisterPayload {
  reason: string
}

export interface ExceptionResolvePayload {
  decision: ExceptionDecision
  remark?: string
}

export interface OrderRejectPayload {
  reason: string
}

export interface DishStatusPayload {
  status: DishSaleStatus
}
