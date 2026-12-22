import type { DishVO, MerchantVO, PublicMenuVO } from '@/types/api'
import { request } from './http'

/** C-01 ~ C-04：公开菜单（无需登录）。 */
export const publicApi = {
  getMerchants(): Promise<MerchantVO[]> {
    return request.get<MerchantVO[]>('/public/merchants')
  },
  getMerchant(merchantId: number): Promise<MerchantVO> {
    return request.get<MerchantVO>(`/public/merchants/${merchantId}`)
  },
  getMenu(merchantId: number): Promise<PublicMenuVO> {
    return request.get<PublicMenuVO>(`/public/merchants/${merchantId}/menu`)
  },
  getDish(dishId: number): Promise<DishVO> {
    return request.get<DishVO>(`/public/dishes/${dishId}`)
  },
}
