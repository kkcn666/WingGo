/**
 * Axios 统一请求层
 * - baseURL 来自 VITE_API_BASE（默认 /api/v1），超时 20s
 * - 请求拦截：附加 Authorization: Bearer <token>
 * - 响应拦截：解包统一 Result<T>（{ code, message, data, timestamp }）
 * - 失败：401（20000/20001/20002）清理会话并跳转登录；403 / 业务错误 / 网络 / 500 统一中文提示
 * - 支持 silent：调用方自行渲染内联错误或专属弹窗时不弹全局 Toast
 */
import axios, { AxiosError, type AxiosRequestConfig } from 'axios'
import { ElMessage } from 'element-plus'
import { clearSession, readToken } from '@/utils/session'
import type { ApiResult } from './types'

/** 业务请求可按需传入的配置（silent 跳过全局错误 Toast；signal 用于取消竞态请求） */
export interface RequestOptions extends AxiosRequestConfig {
  silent?: boolean
}
export type CallConfig = Pick<RequestOptions, 'silent' | 'signal'>

export class ApiError extends Error {
  status: number | null
  code: number | null
  data: unknown

  constructor(message: string, options: { status?: number | null; code?: number | null; data?: unknown } = {}) {
    super(message)
    this.name = 'ApiError'
    this.status = options.status ?? null
    this.code = options.code ?? null
    this.data = options.data ?? null
  }
}

export function isApiError(error: unknown): error is ApiError {
  return error instanceof ApiError
}

/** 从任意异常中提取可展示的中文信息（用于内联错误态、弹窗提示） */
export function getErrorMessage(error: unknown, fallback = '操作失败，请稍后重试'): string {
  if (error instanceof ApiError) return error.message || fallback
  if (error instanceof Error && error.message) return error.message
  if (typeof error === 'string' && error.trim()) return error
  return fallback
}

/* ------------------------------ 401 处理器 ------------------------------ */

type UnauthorizedHandler = () => void
let unauthorizedHandler: UnauthorizedHandler | null = null

/** 由 main.ts 在路由创建后注册：清理 Pinia 会话并跳转登录页 */
export function setUnauthorizedHandler(handler: UnauthorizedHandler | null): void {
  unauthorizedHandler = handler
}

const AUTH_EXPIRED_CODES = new Set([20000, 20001, 20002])
let lastAuthNoticeAt = 0

function notifyError(message: string): void {
  ElMessage({ type: 'error', message, grouping: true, duration: 3600, showClose: true })
}

function defaultMessageByStatus(status: number): string {
  switch (status) {
    case 400:
      return '请求参数有误，请检查后重试'
    case 401:
      return '登录状态已失效，请重新登录'
    case 403:
      return '无权限执行该操作'
    case 404:
      return '请求的数据不存在或已被移除'
    case 405:
      return '当前请求方式不被支持'
    case 409:
      return '当前操作存在冲突，请刷新后重试'
    default:
      return status >= 500 ? '服务器开小差了，请稍后重试' : '请求失败，请稍后重试'
  }
}

const BASE_URL = (import.meta.env.VITE_API_BASE || '/api/v1').replace(/\/+$/, '')

const http = axios.create({
  baseURL: BASE_URL,
  timeout: 20000,
  headers: { 'Content-Type': 'application/json' },
})

http.interceptors.request.use((config) => {
  if (config.data instanceof FormData) config.headers.delete('Content-Type')
  const token = readToken()
  if (token) {
    config.headers.set('Authorization', `Bearer ${token}`)
  }
  return config
})

function handleFailure(error: ApiError, config?: RequestOptions): void {
  // 登录接口本身的 401（如 20003 账号或密码错误）不按“会话失效”处理
  const authExpired = error.status === 401 && (error.code === null || AUTH_EXPIRED_CODES.has(error.code))
  if (authExpired) {
    clearSession()
    const now = Date.now()
    if (now - lastAuthNoticeAt > 1800) {
      lastAuthNoticeAt = now
      ElMessage({ type: 'warning', message: '登录状态已失效，请重新登录', grouping: true, duration: 3600 })
    }
    if (unauthorizedHandler) unauthorizedHandler()
    return
  }
  if (config?.silent) return
  notifyError(error.message || '操作失败，请稍后重试')
}

function parseAxiosError(error: AxiosError<Partial<ApiResult<unknown>> | string>): ApiError {
  const response = error.response
  if (response) {
    const body = response.data
    const isEnvelope = !!body && typeof body === 'object'
    const code = isEnvelope && typeof body.code === 'number' ? body.code : null
    const rawMessage = isEnvelope && typeof body.message === 'string' ? body.message.trim() : ''
    const message = rawMessage || defaultMessageByStatus(response.status)
    const data = isEnvelope ? (body.data ?? null) : null
    return new ApiError(message, { status: response.status, code, data })
  }
  const codeText = String(error.code || '')
  if (codeText === 'ECONNABORTED' || /timeout/i.test(error.message || '')) {
    return new ApiError('请求超时，请稍后重试')
  }
  if (codeText === 'ERR_NETWORK' || !error.response) {
    return new ApiError('无法连接后端服务，请确认后端已启动后重试')
  }
  return new ApiError('网络异常，请检查网络连接后重试')
}

http.interceptors.response.use(
  (response) => {
    const payload = response.data as Partial<ApiResult<unknown>> | unknown
    if (payload && typeof payload === 'object' && 'code' in payload) {
      const envelope = payload as ApiResult<unknown>
      if (envelope.code !== 0) {
        const err = new ApiError(envelope.message || '请求失败', {
          status: response.status,
          code: envelope.code,
          data: envelope.data,
        })
        handleFailure(err, response.config as RequestOptions)
        return Promise.reject(err)
      }
    }
    // 成功响应保持 AxiosResponse 结构，由下方 request 封装统一解包 Result.data
    return response
  },
  (error: unknown) => {
    if (axios.isCancel(error)) {
      return Promise.reject(new ApiError('请求已取消'))
    }
    const axiosError = error as AxiosError<Partial<ApiResult<unknown>> | string>
    const apiError = parseAxiosError(axiosError)
    handleFailure(apiError, axiosError.config as RequestOptions | undefined)
    return Promise.reject(apiError)
  },
)

/* ------------------------------ 请求方法封装 ------------------------------ */

/** 过滤 undefined / null / 空字符串，避免把空筛选条件传给后端校验 */
export function pruneParams(query: object): Record<string, unknown> {
  const result: Record<string, unknown> = {}
  for (const [key, value] of Object.entries(query as Record<string, unknown>)) {
    if (value === undefined || value === null || value === '') continue
    result[key] = value
  }
  return result
}

/** 发送请求并解包统一 Result<T>：成功返回 data；非统一结构（如静态资源）按 T 原样返回 */
async function send<T>(executor: () => Promise<{ data: unknown }>): Promise<T> {
  const response = await executor()
  const payload = response.data
  if (payload && typeof payload === 'object' && 'code' in payload) {
    const envelope = payload as ApiResult<T>
    if (envelope.code === 0) return envelope.data
    const err = new ApiError(envelope.message || '请求失败', { code: envelope.code, data: envelope.data })
    handleFailure(err)
    throw err
  }
  return payload as T
}

export const request = {
  get<T>(url: string, config?: RequestOptions): Promise<T> {
    return send<T>(() => http.get(url, config))
  },
  post<T>(url: string, data?: unknown, config?: RequestOptions): Promise<T> {
    return send<T>(() => http.post(url, data ?? {}, config))
  },
  put<T>(url: string, data?: unknown, config?: RequestOptions): Promise<T> {
    return send<T>(() => http.put(url, data ?? {}, config))
  },
  patch<T>(url: string, data?: unknown, config?: RequestOptions): Promise<T> {
    return send<T>(() => http.patch(url, data ?? {}, config))
  },
  delete<T>(url: string, config?: RequestOptions): Promise<T> {
    return send<T>(() => http.delete(url, config))
  },
}

export default http
