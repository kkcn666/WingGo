/** 订单详情与配送追踪公共接口（契约 §5.5 E-03 / E-04，按归属对 ADMIN / MERCHANT / CUSTOMER 开放） */
import { request, type CallConfig } from './http'
import type { OrderDetailVO, TrackingVO } from './types'

/** E-03 订单详情（管理员 / 本店商家 / 本人消费者） */
export function getOrderDetail(orderId: number, config?: CallConfig): Promise<OrderDetailVO> {
  return request.get<OrderDetailVO>(`/orders/${orderId}`, config)
}

/** E-04 订单追踪（route / traveled / currentPosition / allowedEvents，读库不返回缓存陈迹） */
export function getOrderTracking(orderId: number, config?: CallConfig): Promise<TrackingVO> {
  return request.get<TrackingVO>(`/orders/${orderId}/tracking`, config)
}
