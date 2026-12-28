/**
 * 本地会话存储（token / 当前用户）。
 * 单独成模块，避免 axios 拦截器与 Pinia store 之间形成循环依赖。
 */
import type { UserVO } from '@/api/types'

const TOKEN_KEY = 'winggo_pc_token'
const USER_KEY = 'winggo_pc_user'
const LAST_ACCOUNT_KEY = 'winggo_pc_last_account'

function readStorage(key: string): string {
  try {
    return window.localStorage.getItem(key) ?? ''
  } catch {
    return ''
  }
}

function writeStorage(key: string, value: string): void {
  try {
    window.localStorage.setItem(key, value)
  } catch {
    /* 隐私模式 / 存储被禁用时静默降级：仅当前标签页内存态有效 */
  }
}

function removeStorage(key: string): void {
  try {
    window.localStorage.removeItem(key)
  } catch {
    /* ignore */
  }
}

export function readToken(): string {
  return readStorage(TOKEN_KEY)
}

export function writeToken(token: string): void {
  if (token) writeStorage(TOKEN_KEY, token)
  else removeStorage(TOKEN_KEY)
}

export function readUser(): UserVO | null {
  const raw = readStorage(USER_KEY)
  if (!raw) return null
  try {
    const parsed = JSON.parse(raw) as UserVO
    if (parsed && typeof parsed === 'object' && typeof parsed.role === 'string') return parsed
    return null
  } catch {
    return null
  }
}

export function writeUser(user: UserVO | null): void {
  if (user) writeStorage(USER_KEY, JSON.stringify(user))
  else removeStorage(USER_KEY)
}

/** 清空登录态（保留“上次登录账号”用于登录页回填） */
export function clearSession(): void {
  removeStorage(TOKEN_KEY)
  removeStorage(USER_KEY)
}

export function readLastAccount(): string {
  return readStorage(LAST_ACCOUNT_KEY)
}

export function writeLastAccount(account: string): void {
  if (account) writeStorage(LAST_ACCOUNT_KEY, account)
  else removeStorage(LAST_ACCOUNT_KEY)
}
