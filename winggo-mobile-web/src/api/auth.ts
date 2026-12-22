import type { AuthVO, LoginPayload, RegisterPayload, UserVO } from '@/types/api'
import { request } from './http'

/** A-02 ~ A-06：认证与当前用户。 */
export const authApi = {
  login(payload: LoginPayload): Promise<AuthVO> {
    return request.post<AuthVO>('/auth/login', payload)
  },
  register(payload: RegisterPayload): Promise<AuthVO> {
    return request.post<AuthVO>('/auth/register', payload)
  },
  getMe(): Promise<UserVO> {
    return request.get<UserVO>('/auth/me')
  },
  logout(): Promise<null> {
    return request.post<null>('/auth/logout')
  },
}
