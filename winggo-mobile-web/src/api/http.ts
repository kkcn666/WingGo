import axios from 'axios'
import type { AxiosError, AxiosRequestConfig, AxiosResponse } from 'axios'
import type { ApiEnvelope } from '@/types/api'
import { clearSession, getToken } from '@/utils/session'

/** 统一业务异常：message 直接使用后端返回的中文原因，供 Toast / 页面展示。 */
export class ApiError extends Error {
  readonly code: number
  readonly httpStatus: number
  readonly data: unknown

  constructor(message: string, code: number, httpStatus: number, data?: unknown) {
    super(message)
    this.name = 'ApiError'
    this.code = code
    this.httpStatus = httpStatus
    this.data = data ?? null
    Object.setPrototypeOf(this, ApiError.prototype)
  }

  /** HTTP 401 或会话类业务码（未登录 / Token 无效 / Token 过期）。 */
  get isAuthError(): boolean {
    return this.httpStatus === 401 || SESSION_EXPIRED_CODES.has(this.code)
  }

  get isNetworkError(): boolean {
    return this.httpStatus === 0
  }
}

export function isApiError(error: unknown): error is ApiError {
  return error instanceof ApiError
}

export function getErrorMessage(error: unknown, fallback = '操作失败，请稍后重试'): string {
  if (error instanceof ApiError) return error.message || fallback
  if (error instanceof Error && error.message) return error.message
  return fallback
}

/** 会话失效业务码：20000 未登录 / 20001 Token 无效 / 20002 Token 过期。 */
const SESSION_EXPIRED_CODES = new Set([20000, 20001, 20002])

/** 会话失效回调：由 main.ts 注册，用于清理 Pinia 状态并携带 redirect 跳登录。 */
let unauthorizedHandler: (() => void) | null = null

export function setUnauthorizedHandler(handler: (() => void) | null): void {
  unauthorizedHandler = handler
}

function notifyUnauthorized(): void {
  clearSession()
  if (unauthorizedHandler) {
    unauthorizedHandler()
  }
}

export const API_BASE = import.meta.env.VITE_API_BASE || '/api/v1'

const http = axios.create({
  baseURL: API_BASE,
  timeout: 15000,
  headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
})

http.interceptors.request.use((config) => {
  const token = getToken()
  if (token) {
    config.headers.set('Authorization', `Bearer ${token}`)
  }
  return config
})

http.interceptors.response.use(
  (response: AxiosResponse) => {
    const body = response.data as Partial<ApiEnvelope<unknown>> | null
    if (body && typeof body === 'object' && typeof body.code === 'number') {
      if (body.code === 0) return body.data
      // HTTP 2xx 但业务码非 0：按统一异常抛出
      throw new ApiError(body.message || '请求失败', body.code, response.status, body.data)
    }
    // 非统一包装（极少数网关场景）：2xx 直接返回原始响应体
    return response.data
  },
  (error: AxiosError) => {
    const status = error.response?.status ?? 0
    const body = error.response?.data as Partial<ApiEnvelope<unknown>> | undefined
    const bodyCode = typeof body?.code === 'number' ? body.code : 0
    const requestUrl = error.config?.url ?? ''
    const isCredentialRequest = requestUrl.includes('/auth/login') || requestUrl.includes('/auth/register')

    // 账号密码错误（20003）与登录/注册接口的 401 不应触发全局登出跳转
    const isSessionExpired =
      SESSION_EXPIRED_CODES.has(bodyCode) ||
      (status === 401 && !isCredentialRequest && bodyCode !== 20003 && Boolean(getToken()))

    let message: string
    if (body?.message) {
      message = body.message
    } else if (status === 0) {
      message = error.code === 'ECONNABORTED' ? '请求超时，请检查网络后重试' : '网络连接失败，请检查网络后重试'
    } else if (status === 404) {
      message = '请求的内容不存在或已下架'
    } else if (status >= 500) {
      message = '服务暂时不可用，请稍后重试'
    } else {
      message = `请求失败（${status}）`
    }

    const apiError = new ApiError(message, bodyCode || (status === 401 ? 20000 : 0), status, body?.data)
    if (isSessionExpired) notifyUnauthorized()
    return Promise.reject(apiError)
  },
)

export type QueryParams = Record<string, string | number | boolean | undefined | null>

export const request = {
  get<T>(url: string, params?: QueryParams, config?: AxiosRequestConfig): Promise<T> {
    // 响应拦截器已解包统一响应体（返回 data），此处按业务类型断言
    return http.get<unknown, T>(url, { ...config, params }) as unknown as Promise<T>
  },
  post<T>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<T> {
    return http.post<unknown, T>(url, data, config) as unknown as Promise<T>
  },
  put<T>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<T> {
    return http.put<unknown, T>(url, data, config) as unknown as Promise<T>
  },
  delete<T>(url: string, config?: AxiosRequestConfig): Promise<T> {
    return http.delete<unknown, T>(url, config) as unknown as Promise<T>
  },
}

export default http
