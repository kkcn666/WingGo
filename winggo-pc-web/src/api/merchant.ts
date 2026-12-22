/** 商家工作台接口（契约 §5.4 D-06 ~ D-17、D-21 ~ D-22；§5.6 F-01 ~ F-05） */
import { pruneParams, request, type CallConfig } from './http'
import type {
  CategoryPayload,
  CategoryVO,
  DishPayload,
  DishSaleStatus,
  DishVO,
  MerchantOrderQuery,
  MerchantOrderStatsVO,
  MerchantProfilePayload,
  MerchantVO,
  OrderDetailVO,
  OrderRejectPayload,
  OrderSummaryVO,
  PageResult,
  ReviewSummaryVO,
  ReviewVO,
  MerchantDishQuery,
} from './types'

/* ------------------------------ 店铺资料 ------------------------------ */

/** D-06 本店资料（含 rating / reviewCount；仅本人） */
export function getMerchantProfile(config?: CallConfig): Promise<MerchantVO> {
  return request.get<MerchantVO>('/merchant/profile', config)
}

/** D-07 更新本店资料（不改审核状态） */
export function updateMerchantProfile(payload: MerchantProfilePayload, config?: CallConfig): Promise<MerchantVO> {
  return request.put<MerchantVO>('/merchant/profile', payload, config)
}

/* ------------------------------ 菜品分类 ------------------------------ */

/** D-08 本店分类 */
export function getMerchantCategories(config?: CallConfig): Promise<CategoryVO[]> {
  return request.get<CategoryVO[]>('/merchant/categories', config)
}

export function createMerchantCategory(payload: CategoryPayload, config?: CallConfig): Promise<CategoryVO> {
  return request.post<CategoryVO>('/merchant/categories', payload, config)
}

export function updateMerchantCategory(id: number, payload: CategoryPayload, config?: CallConfig): Promise<CategoryVO> {
  return request.put<CategoryVO>(`/merchant/categories/${id}`, payload, config)
}

/** D-11 删除分类；分类下存在未删除菜品时后端返回 40007 */
export function deleteMerchantCategory(id: number, config?: CallConfig): Promise<null> {
  return request.delete<null>(`/merchant/categories/${id}`, config)
}

/* ------------------------------ 菜品管理 ------------------------------ */

/** D-12 本店菜品分页 */
export function getMerchantDishes(query: MerchantDishQuery = {}, config?: CallConfig): Promise<PageResult<DishVO>> {
  return request.get<PageResult<DishVO>>('/merchant/dishes', { params: pruneParams(query), ...config })
}

/** D-13 本店菜品详情 */
export function getMerchantDish(id: number, config?: CallConfig): Promise<DishVO> {
  return request.get<DishVO>(`/merchant/dishes/${id}`, config)
}

/** D-14 新增菜品（新建强制 PENDING；默认下架） */
export function createMerchantDish(payload: DishPayload, config?: CallConfig): Promise<DishVO> {
  return request.post<DishVO>('/merchant/dishes', payload, config)
}

/** D-15 编辑菜品（内容更新后强制 PENDING + OFF_SALE，需重新审核） */
export function updateMerchantDish(id: number, payload: DishPayload, config?: CallConfig): Promise<DishVO> {
  return request.put<DishVO>(`/merchant/dishes/${id}`, payload, config)
}

/** D-16 上下架（仅 APPROVED 可上架，否则 40013） */
export function updateMerchantDishStatus(id: number, status: DishSaleStatus, config?: CallConfig): Promise<DishVO> {
  return request.patch<DishVO>(`/merchant/dishes/${id}/status`, { status }, config)
}

/** D-17 删除菜品（软删除） */
export function deleteMerchantDish(id: number, config?: CallConfig): Promise<null> {
  return request.delete<null>(`/merchant/dishes/${id}`, config)
}

/* ------------------------------ 评价 ------------------------------ */

/** D-21 本店评价分页 */
export function getMerchantReviews(query: { page?: number; size?: number } = {}, config?: CallConfig): Promise<PageResult<ReviewVO>> {
  return request.get<PageResult<ReviewVO>>('/merchant/reviews', { params: pruneParams(query), ...config })
}

/** D-22 评价摘要（平均分 / 总数 / 星级分布） */
export function getMerchantReviewSummary(config?: CallConfig): Promise<ReviewSummaryVO> {
  return request.get<ReviewSummaryVO>('/merchant/reviews/summary', config)
}

/* ------------------------------ 接单工作台 ------------------------------ */

/** F-01 本店订单分页 */
export function getMerchantOrders(query: MerchantOrderQuery = {}, config?: CallConfig): Promise<PageResult<OrderSummaryVO>> {
  return request.get<PageResult<OrderSummaryVO>>('/merchant/orders', { params: pruneParams(query), ...config })
}

/** F-02 本店各状态订单数量 */
export function getMerchantOrderStats(config?: CallConfig): Promise<MerchantOrderStatsVO> {
  return request.get<MerchantOrderStatsVO>('/merchant/orders/stats', config)
}

/** F-03 接单（仅本店 WAIT_ACCEPT → ACCEPTED） */
export function acceptMerchantOrder(id: number, config?: CallConfig): Promise<OrderDetailVO> {
  return request.post<OrderDetailVO>(`/merchant/orders/${id}/accept`, undefined, config)
}

/** F-04 拒单（仅本店 WAIT_ACCEPT → CANCELLED，reason 必填 1–200 字） */
export function rejectMerchantOrder(id: number, payload: OrderRejectPayload, config?: CallConfig): Promise<OrderDetailVO> {
  return request.post<OrderDetailVO>(`/merchant/orders/${id}/reject`, payload, config)
}

/** F-05 上报出餐（仅本店 ACCEPTED → READY） */
export function readyMerchantOrder(id: number, config?: CallConfig): Promise<OrderDetailVO> {
  return request.post<OrderDetailVO>(`/merchant/orders/${id}/ready`, undefined, config)
}
