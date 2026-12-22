import type { MerchantApplicationPayload, MerchantVO } from '@/types/api'
import { request } from './http'

/** D-01 / D-02：消费者提交商家入驻申请、查询本人申请（可选增强入口）。 */
export const merchantApplicationApi = {
  getMine(): Promise<MerchantVO | null> {
    return request.get<MerchantVO | null>('/merchant-applications/mine')
  },
  submit(payload: MerchantApplicationPayload): Promise<MerchantVO> {
    return request.post<MerchantVO>('/merchant-applications', payload)
  },
}
