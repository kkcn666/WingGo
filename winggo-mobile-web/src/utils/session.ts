import type { UserVO } from '@/types/api'

/** localStorage 中的登录态键名（仅本机保存 JWT 与基础用户信息）。 */
export const TOKEN_KEY = 'winggo_mobile_token'
export const USER_KEY = 'winggo_mobile_user'

function safeGet(key: string): string | null {
  try {
    return window.localStorage.getItem(key)
  } catch {
    return null
  }
}

function safeRemove(key: string): void {
  try {
    window.localStorage.removeItem(key)
  } catch {
    /* 隐私模式 / 存储被禁用时忽略 */
  }
}

function safeSet(key: string, value: string): void {
  try {
    window.localStorage.setItem(key, value)
  } catch {
    /* 存储空间不足或被禁用时忽略，仅影响「记住登录」 */
  }
}

export function getToken(): string {
  return safeGet(TOKEN_KEY) ?? ''
}

export function getStoredUser(): UserVO | null {
  const raw = safeGet(USER_KEY)
  if (!raw) return null
  try {
    const parsed = JSON.parse(raw) as UserVO
    if (parsed && typeof parsed === 'object' && typeof parsed.id === 'number' && typeof parsed.role === 'string') {
      return parsed
    }
  } catch {
    /* 损坏的缓存按未登录处理 */
  }
  return null
}

export function saveSession(token: string, user: UserVO): void {
  safeSet(TOKEN_KEY, token)
  safeSet(USER_KEY, JSON.stringify(user))
}

export function updateStoredUser(user: UserVO): void {
  safeSet(USER_KEY, JSON.stringify(user))
}

export function clearSession(): void {
  safeRemove(TOKEN_KEY)
  safeRemove(USER_KEY)
}

/** 供 axios 请求拦截器读取：返回将附带的 Authorization 头。 */
export function getAuthHeader(): string {
  const token = getToken()
  return token ? `Bearer ${token}` : ''
}
