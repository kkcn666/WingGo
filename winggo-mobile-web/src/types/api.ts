/**
 * 翼递WingGo 移动端 API 类型定义。
 * 严格对应 docs/接口与数据契约.md v1.1（CHG-002）§4–§7 的字段与可空性。
 * 所有时间为 Asia/Shanghai 的 `yyyy-MM-dd HH:mm:ss` 字符串，金额为 number。
 */

export type Role = 'CUSTOMER' | 'MERCHANT' | 'ADMIN'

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

export type OrderStatusGroup = 'ACTIVE' | 'COMPLETED' | 'CLOSED'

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

export type MerchantStatus = 'PENDING' | 'APPROVED' | 'REJECTED'
export type DishStatus = 'ON_SALE' | 'OFF_SALE'
export type AuditStatus = 'PENDING' | 'APPROVED' | 'REJECTED'

/** 统一响应包装（成功 code=0；失败也有统一结构） */
export interface ApiEnvelope<T> {
  code: number
  message: string
  data: T
  timestamp: string
}

/** 分页响应 */
export interface PageResult<T> {
  items: T[]
  total: number
  page: number
  size: number
  pages: number
}

/* ------------------------------ 认证与用户 ------------------------------ */

export interface UserVO {
  id: number
  username: string
  phone: string
  maskedPhone: string
  nickname: string
  role: Role
  roleLabel: string
  merchantId: number | null
  merchantStatus: MerchantStatus | null
  merchantName: string | null
}

export interface AuthVO {
  token: string
  tokenType: string
  expiresInSeconds: number
  user: UserVO
}

export interface LoginPayload {
  account: string
  password: string
}

export interface RegisterPayload {
  username: string
  phone: string
  password: string
  nickname?: string
}

/* ------------------------------ 商家与菜品 ------------------------------ */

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
  logoUrl: string | null
  status: MerchantStatus
  statusLabel: string
  auditRemark: string | null
  auditedAt: string | null
  createdAt: string
  updatedAt: string
  rating: number
  reviewCount: number
  dishCount: number
}

export interface CategoryVO {
  id: number
  merchantId: number
  name: string
  sortOrder: number
  dishCount?: number
  createdAt: string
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
  imageUrl: string | null
  status: DishStatus
  statusLabel: string
  auditStatus: AuditStatus
  auditLabel: string
  auditRemark: string | null
  salesCount: number
  createdAt: string
  updatedAt: string
}

export interface PublicMenuVO {
  merchant: MerchantVO
  categories: CategoryVO[]
  dishes: DishVO[]
}

/* ------------------------------ 地址 ------------------------------ */

export interface AddressVO {
  id: number
  receiverName: string
  phone: string
  addressDetail: string
  x: number
  y: number
  isDefault: boolean
  createdAt: string
  updatedAt: string
}

export interface AddressPayload {
  receiverName: string
  phone: string
  addressDetail: string
  x: number
  y: number
  isDefault?: boolean
}

/* ------------------------------ 订单 ------------------------------ */

export interface OrderItemVO {
  id: number
  dishId: number
  dishName: string
  dishImage: string | null
  unitPrice: number
  quantity: number
  weightGrams: number
  subtotal: number
}

export interface OrderDroneVO {
  id: number
  code: string
  model: string
  status: DroneStatus | string
  statusLabel: string
  batteryPercent: number
  nestId: number
  nestName: string
}

export interface OrderTaskVO {
  id: number
  taskNo: string
  status: TaskStatus | string
  statusLabel: string
  droneId: number
  nestId: number
  createdAt: string | null
  startedAt: string | null
  deliveredAt: string | null
  returnedAt: string | null
  completedAt: string | null
}

export interface TimelineItemVO {
  status: OrderStatus | string
  statusLabel: string
  event: string
  time: string
  remark: string | null
  operatorRole: string | null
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
  content: string | null
  tags: string[]
  createdAt: string
}

export interface AvailableActions {
  accept: boolean
  reject: boolean
  ready: boolean
  cancel: boolean
  confirmReceipt: boolean
  review: boolean
  dispatch: boolean
  exception: boolean
  advanceEvents: string[]
  resolveException: string[]
}

/** E-02 列表项 */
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
  coverImage: string | null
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
  droneStatus: DroneStatus | string | null
  taskId: number | null
  taskStatus: TaskStatus | string | null
}

/** E-01 / E-03 / E-05 / E-06 详情 */
export interface OrderDetailVO extends OrderSummaryVO {
  remark: string | null
  payStatus: string
  paymentNo: string | null
  paidAt: string | null
  refundNo: string | null
  cancelReason: string | null
  exceptionReason: string | null
  exceptionRecoverable: boolean | null
  receiverPhone: string
  receiverX: number
  receiverY: number
  pickupName: string
  pickupAddress: string
  pickupX: number
  pickupY: number
  items: OrderItemVO[]
  review: ReviewVO | null
  timeline: TimelineItemVO[]
  drone: OrderDroneVO | null
  task: OrderTaskVO | null
  availableActions: AvailableActions | null
}

export interface CreateOrderPayload {
  items: Array<{ dishId: number; quantity: number }>
  addressId: number
  remark?: string
  requestId?: string
}

export interface OrderListQuery {
  page?: number
  size?: number
  status?: OrderStatus
  statusGroup?: OrderStatusGroup
}

export interface CancelOrderPayload {
  reason?: string
}

export interface CreateReviewPayload {
  rating: number
  content?: string
  tags?: string[]
}

/* ------------------------------ 配送追踪 ------------------------------ */

export interface Position {
  x: number
  y: number
}

export type RoutePointKind = 'NEST' | 'WAYPOINT' | 'PICKUP' | 'DELIVERY'

export interface RoutePoint extends Position {
  kind: RoutePointKind | string
}

export interface TraveledPoint extends Position {
  seq: number
  kind: RoutePointKind | string
  recordedAt: string
}

export interface TrackingDroneVO {
  id: number
  code: string
  model: string
  status: DroneStatus | string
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
  status: TaskStatus | string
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

/** E-04 追踪响应（前端只展示后端数据，不自行推进状态） */
export interface TrackingVO {
  orderId: number
  orderNo: string
  orderStatus: OrderStatus | string
  orderStatusLabel: string
  phase: string
  phaseLabel: string
  timeline: TimelineItemVO[]
  drone: TrackingDroneVO | null
  task: TrackingTaskVO | null
  route: RoutePoint[]
  traveled: TraveledPoint[]
  currentPosition: Position | null
  progressPercent: number
  estimatedMinutesRemaining: number | null
  standardSpeed?: number
  automaticFlight?: boolean
  estimatedArrivalAt: string | null
  allowedEvents: string[]
  simulationNotice: string
}

/* ------------------------------ 商家入驻申请 ------------------------------ */

export interface MerchantApplicationPayload {
  shopName: string
  contactName: string
  contactPhone: string
  addressDetail: string
  pickupX: number
  pickupY: number
  businessHours: string
  description?: string
  logoUrl?: string
}
