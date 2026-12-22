import type { AddressPayload, AddressVO } from '@/types/api'
import { request } from './http'

/**
 * 真实后端兼容归一化：
 * 当前 winggo-server 的 `AddressVO.isDefault` 序列化为 TINYINT 数字 1/0（其它布尔字段为 boolean）。
 * 契约 DTO 语义为是否默认（boolean）；前端在 API 边界统一归一化为 boolean，
 * 同时兼容后端后续改为 boolean 的情况（Boolean(true) / Boolean(1) 均为 true）。
 */
function normalizeAddress(raw: AddressVO): AddressVO {
  return {
    ...raw,
    x: Number(raw.x),
    y: Number(raw.y),
    isDefault: Boolean(raw.isDefault),
  }
}

/** B-01 ~ B-05：消费者收货地址（仅本人，后端鉴权）。 */
export const addressApi = {
  async list(): Promise<AddressVO[]> {
    const list = await request.get<AddressVO[]>('/addresses')
    return (Array.isArray(list) ? list : []).map(normalizeAddress)
  },
  async create(payload: AddressPayload): Promise<AddressVO> {
    return normalizeAddress(await request.post<AddressVO>('/addresses', payload))
  },
  async update(id: number, payload: AddressPayload): Promise<AddressVO> {
    return normalizeAddress(await request.put<AddressVO>(`/addresses/${id}`, payload))
  },
  remove(id: number): Promise<null> {
    return request.delete<null>(`/addresses/${id}`)
  },
  async setDefault(id: number): Promise<AddressVO> {
    return normalizeAddress(await request.put<AddressVO>(`/addresses/${id}/default`))
  },
}
