/** 认证接口（契约 §5.1 A-02 ~ A-06，PC 端仅使用登录 / 当前用户 / 退出） */
import { request, type CallConfig } from './http'
import type { AuthVO, LoginPayload, UserVO } from './types'

/** A-03 登录（account 为 username 或 phone） */
export function login(payload: LoginPayload, config?: CallConfig): Promise<AuthVO> {
  return request.post<AuthVO>('/auth/login', payload, config)
}

/** A-04 当前登录用户（含商家信息 merchantId / merchantStatus / merchantName） */
export function getMe(config?: CallConfig): Promise<UserVO> {
  return request.get<UserVO>('/auth/me', config)
}

/** A-06 退出登录（无状态，后端返回 null；前端清理本地会话） */
export function logout(config?: CallConfig): Promise<null> {
  return request.post<null>('/auth/logout', undefined, config)
}
