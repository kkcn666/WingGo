/** 管理员端接口（契约 §5.4 D-03~D-05、D-18~D-20；§5.7 G-01~G-09；§5.8 H-01~H-11；§5.9 I-01） */
import { pruneParams, request, type CallConfig } from './http'
import type {
  AdminDishQuery,
  AdminMerchantQuery,
  AdminOrderQuery,
  AdvanceDeliveryPayload,
  AssignPayload,
  AuditStatus,
  CandidateListVO,
  DashboardVO,
  DispatchResultVO,
  DishAuditPayload,
  DishSaleStatus,
  DishVO,
  DroneCreatePayload,
  DroneQuery,
  DroneUpdatePayload,
  DroneVO,
  ExceptionRegisterPayload,
  ExceptionResolvePayload,
  MerchantAuditPayload,
  MerchantVO,
  NestPayload,
  NestQuery,
  NestStatus,
  NestVO,
  OrderDetailVO,
  OrderSummaryVO,
  PageResult,
} from './types'

/* ------------------------------ 商家审核 ------------------------------ */

/** D-03 商家列表（分页 / 状态 / 关键字） */
export function getAdminMerchants(query: AdminMerchantQuery = {}, config?: CallConfig): Promise<PageResult<MerchantVO>> {
  return request.get<PageResult<MerchantVO>>('/admin/merchants', { params: pruneParams(query), ...config })
}

/** D-04 商家详情 */
export function getAdminMerchant(id: number, config?: CallConfig): Promise<MerchantVO> {
  return request.get<MerchantVO>(`/admin/merchants/${id}`, config)
}

/** D-05 审核入驻申请（驳回必填 remark；仅 PENDING 可审） */
export function auditAdminMerchant(id: number, payload: MerchantAuditPayload, config?: CallConfig): Promise<MerchantVO> {
  return request.post<MerchantVO>(`/admin/merchants/${id}/audit`, payload, config)
}

/* ------------------------------ 菜品审核 ------------------------------ */

/** D-18 平台菜品分页（未删除） */
export function getAdminDishes(query: AdminDishQuery = {}, config?: CallConfig): Promise<PageResult<DishVO>> {
  return request.get<PageResult<DishVO>>('/admin/dishes', { params: pruneParams(query), ...config })
}

/** D-19 菜品详情 */
export function getAdminDish(id: number, config?: CallConfig): Promise<DishVO> {
  return request.get<DishVO>(`/admin/dishes/${id}`, config)
}

/** D-20 审核菜品（驳回必填 remark；通过置 APPROVED，驳回置 REJECTED + OFF_SALE） */
export function auditAdminDish(id: number, payload: DishAuditPayload, config?: CallConfig): Promise<DishVO> {
  return request.post<DishVO>(`/admin/dishes/${id}/audit`, payload, config)
}

/* ------------------------------ 订单总览 ------------------------------ */

/** G-01 订单总览（keyword / status / statusGroup / merchantId / dateFrom / dateTo） */
export function getAdminOrders(query: AdminOrderQuery = {}, config?: CallConfig): Promise<PageResult<OrderSummaryVO>> {
  return request.get<PageResult<OrderSummaryVO>>('/admin/orders', { params: pruneParams(query), ...config })
}

/* ------------------------------ 调度中心 ------------------------------ */

/** G-02 待派订单队列（READY，按 readyAt 升序，最多 100 条） */
export function getDispatchPending(config?: CallConfig): Promise<OrderSummaryVO[]> {
  return request.get<OrderSummaryVO[]>('/admin/dispatch/pending', config)
}

/** G-03 进行中订单队列（ASSIGNED / DELIVERING / DELIVERED 且存在活跃任务，按 assignedAt 升序） */
export function getDispatchActive(config?: CallConfig): Promise<OrderSummaryVO[]> {
  return request.get<OrderSummaryVO[]>('/admin/dispatch/active', config)
}

/** G-04 候选无人机列表与逐机判定解释（订单须为 READY，否则 60001） */
export function getDispatchCandidates(orderId: number, config?: CallConfig): Promise<CandidateListVO> {
  return request.get<CandidateListVO>(`/admin/dispatch/orders/${orderId}/candidates`, config)
}

/** G-05 自动派单；无候选 HTTP 409 / 60000，data 为 DispatchFailureVO（调用方 silent 后自行弹窗解释） */
export function dispatchOrderAuto(orderId: number, config?: CallConfig): Promise<DispatchResultVO> {
  return request.post<DispatchResultVO>(`/admin/dispatch/orders/${orderId}/auto`, {}, config)
}

/** G-06 人工选择 eligible 无人机派单；不满足条件 409 / 60004 */
export function dispatchOrderAssign(orderId: number, payload: AssignPayload, config?: CallConfig): Promise<DispatchResultVO> {
  return request.post<DispatchResultVO>(`/admin/dispatch/orders/${orderId}/assign`, payload, config)
}

/** G-07 手动推进配送事件（event 必须来自 tracking.allowedEvents） */
export function advanceOrderDelivery(orderId: number, payload: AdvanceDeliveryPayload, config?: CallConfig): Promise<OrderDetailVO> {
  return request.post<OrderDetailVO>(`/admin/orders/${orderId}/delivery/advance`, payload, config)
}

/** G-08 登记异常（READY / ASSIGNED(LOADING) / DELIVERING(LANDING)；reason 1–200 字） */
export function registerOrderException(orderId: number, payload: ExceptionRegisterPayload, config?: CallConfig): Promise<OrderDetailVO> {
  return request.post<OrderDetailVO>(`/admin/orders/${orderId}/exception`, payload, config)
}

/** G-09 处理异常：CLOSE 关闭并取消订单；REOPEN 恢复为待派单（仅可恢复阶段） */
export function resolveOrderException(orderId: number, payload: ExceptionResolvePayload, config?: CallConfig): Promise<OrderDetailVO> {
  return request.post<OrderDetailVO>(`/admin/orders/${orderId}/exception/resolve`, payload, config)
}

/* ------------------------------ 机巢 ------------------------------ */

/** H-01 机巢分页（含 droneCount / availableDroneCount） */
export function getAdminNests(query: NestQuery = {}, config?: CallConfig): Promise<PageResult<NestVO>> {
  return request.get<PageResult<NestVO>>('/admin/nests', { params: pruneParams(query), ...config })
}

/** H-02 机巢详情 */
export function getAdminNest(id: number, config?: CallConfig): Promise<NestVO> {
  return request.get<NestVO>(`/admin/nests/${id}`, config)
}

/** H-03 新增机巢（code / name 唯一；capacity 1–20） */
export function createAdminNest(payload: NestPayload, config?: CallConfig): Promise<NestVO> {
  return request.post<NestVO>('/admin/nests', payload, config)
}

/** H-04 编辑机巢 */
export function updateAdminNest(id: number, payload: NestPayload, config?: CallConfig): Promise<NestVO> {
  return request.put<NestVO>(`/admin/nests/${id}`, payload, config)
}

/** H-05 启停用机巢 */
export function updateAdminNestStatus(id: number, status: NestStatus, config?: CallConfig): Promise<NestVO> {
  return request.patch<NestVO>(`/admin/nests/${id}/status`, { status }, config)
}

/** H-06 删除机巢（仍有关联无人机或配送任务时 70003） */
export function deleteAdminNest(id: number, config?: CallConfig): Promise<null> {
  return request.delete<null>(`/admin/nests/${id}`, config)
}

/* ------------------------------ 无人机 ------------------------------ */

/** H-07 无人机分页 */
export function getAdminDrones(query: DroneQuery = {}, config?: CallConfig): Promise<PageResult<DroneVO>> {
  return request.get<PageResult<DroneVO>>('/admin/drones', { params: pruneParams(query), ...config })
}

/** H-08 无人机详情 */
export function getAdminDrone(id: number, config?: CallConfig): Promise<DroneVO> {
  return request.get<DroneVO>(`/admin/drones/${id}`, config)
}

/** H-09 新增无人机档案（初始 STANDBY、currentLoad=0、currentTask=null） */
export function createAdminDrone(payload: DroneCreatePayload, config?: CallConfig): Promise<DroneVO> {
  return request.post<DroneVO>('/admin/drones', payload, config)
}

/** H-10 编辑无人机档案（不接收运行态字段；非 STANDBY 改 nestId 返回 70015） */
export function updateAdminDrone(id: number, payload: DroneUpdatePayload, config?: CallConfig): Promise<DroneVO> {
  return request.put<DroneVO>(`/admin/drones/${id}`, payload, config)
}

/** H-11 删除无人机（存在任何配送任务历史时 70012） */
export function deleteAdminDrone(id: number, config?: CallConfig): Promise<null> {
  return request.delete<null>(`/admin/drones/${id}`, config)
}

/* ------------------------------ 数据看板 ------------------------------ */

/** I-01 看板聚合数据（空库返回 0 / 空数组；Redis 短缓存 30 秒） */
export function getDashboardOverview(config?: CallConfig): Promise<DashboardVO> {
  return request.get<DashboardVO>('/admin/dashboard/overview', config)
}

/* 便于视图层引用的类型重导出 */
export type { AuditStatus, DishSaleStatus }
