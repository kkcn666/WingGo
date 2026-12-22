import type {
  CreateOrderPayload,
  CreateReviewPayload,
  OrderDetailVO,
  OrderListQuery,
  OrderSummaryVO,
  PageResult,
  ReviewVO,
  TrackingVO,
} from '@/types/api'
import { request } from './http'

/** E-01 ~ E-07：消费者订单、追踪、确认收货、取消与评价。 */
export const orderApi = {
  create(payload: CreateOrderPayload): Promise<OrderDetailVO> {
    return request.post<OrderDetailVO>('/orders', payload)
  },
  list(query: OrderListQuery = {}): Promise<PageResult<OrderSummaryVO>> {
    return request.get<PageResult<OrderSummaryVO>>('/orders', { ...query })
  },
  get(id: number): Promise<OrderDetailVO> {
    return request.get<OrderDetailVO>(`/orders/${id}`)
  },
  getTracking(id: number): Promise<TrackingVO> {
    return request.get<TrackingVO>(`/orders/${id}/tracking`)
  },
  cancel(id: number, reason?: string): Promise<OrderDetailVO> {
    const body = reason && reason.trim() ? { reason: reason.trim() } : {}
    return request.post<OrderDetailVO>(`/orders/${id}/cancel`, body)
  },
  confirm(id: number): Promise<OrderDetailVO> {
    return request.post<OrderDetailVO>(`/orders/${id}/confirm`)
  },
  review(id: number, payload: CreateReviewPayload): Promise<ReviewVO> {
    return request.post<ReviewVO>(`/orders/${id}/review`, payload)
  },
}
