/** 登录态 Pinia Store：token 与当前用户持久化到 localStorage，支持刷新后通过 /auth/me 校验 */
import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { getMe, login as loginApi, logout as logoutApi } from '@/api/auth'
import { ApiError, type CallConfig } from '@/api/http'
import type { AuthVO, LoginPayload, MerchantVO, UserVO } from '@/api/types'
import { ROLE_LABELS } from '@/utils/constants'
import {
  clearSession,
  readToken,
  readUser,
  writeLastAccount,
  writeToken,
  writeUser,
} from '@/utils/session'

export const useAuthStore = defineStore('auth', () => {
  const token = ref<string>(readToken())
  const user = ref<UserVO | null>(readUser())
  /** 本次会话是否已向 /auth/me 校验过用户信息 */
  const bootstrapped = ref(false)

  const hasToken = computed(() => !!token.value)
  const isLoggedIn = computed(() => !!token.value && !!user.value)
  const role = computed(() => user.value?.role ?? null)
  const isAdmin = computed(() => user.value?.role === 'ADMIN')
  const isMerchant = computed(() => user.value?.role === 'MERCHANT')
  const isApprovedMerchant = computed(() => user.value?.role === 'MERCHANT' && user.value?.merchantStatus === 'APPROVED')
  const roleLabel = computed(() => {
    if (!user.value) return '未登录'
    return user.value.roleLabel || ROLE_LABELS[user.value.role] || user.value.role
  })
  const displayName = computed(() => user.value?.nickname || user.value?.username || '未登录用户')
  const workspaceName = computed(() => {
    if (user.value?.role === 'ADMIN') return '运营调度中心'
    if (user.value?.role === 'MERCHANT') return user.value?.merchantName || '商家工作台'
    return '翼递WingGo工作台'
  })

  function setSession(auth: AuthVO): void {
    token.value = auth.token
    user.value = auth.user
    writeToken(auth.token)
    writeUser(auth.user)
    bootstrapped.value = true
  }

  function clear(): void {
    token.value = ''
    user.value = null
    bootstrapped.value = false
    clearSession()
  }

  function patchUser(patch: Partial<UserVO>): void {
    if (!user.value) return
    user.value = { ...user.value, ...patch }
    writeUser(user.value)
  }

  /** 用最新的商家资料同步顶部显示（店铺改名后无需重新登录） */
  function syncMerchantProfile(merchant: MerchantVO): void {
    if (!user.value || user.value.role !== 'MERCHANT') return
    patchUser({ merchantName: merchant.shopName, merchantStatus: merchant.status })
  }

  /** 登录：成功后写入 token 与用户信息（账号或密码错误时抛出 ApiError，由登录页内联展示） */
  async function login(payload: LoginPayload, config?: CallConfig): Promise<AuthVO> {
    const auth = await loginApi(payload, config)
    setSession(auth)
    writeLastAccount(payload.account)
    return auth
  }

  /**
   * 确保当前用户信息可用：
   * - 已校验且非强制刷新时直接复用
   * - 401/403 清理登录态并返回 null
   * - 网络 / 500 且本地有缓存用户时降级使用缓存；否则抛出异常交由守卫处理
   */
  async function ensureUser(force = false): Promise<UserVO | null> {
    if (!token.value) return null
    if (!force && bootstrapped.value && user.value) return user.value
    try {
      const me = await getMe({ silent: true })
      user.value = me
      writeUser(me)
      bootstrapped.value = true
      return me
    } catch (error) {
      if (error instanceof ApiError && (error.status === 401 || error.status === 403)) {
        clear()
        return null
      }
      if (user.value) {
        bootstrapped.value = true
        return user.value
      }
      throw error
    }
  }

  /** 退出登录：调用后端无状态注销（失败不阻断），随后清理本地会话 */
  async function logout(): Promise<void> {
    try {
      await logoutApi({ silent: true })
    } catch {
      /* 无状态注销失败不影响本地退出 */
    } finally {
      clear()
    }
  }

  return {
    token,
    user,
    bootstrapped,
    hasToken,
    isLoggedIn,
    role,
    isAdmin,
    isMerchant,
    isApprovedMerchant,
    roleLabel,
    displayName,
    workspaceName,
    setSession,
    clear,
    patchUser,
    syncMerchantProfile,
    login,
    ensureUser,
    logout,
  }
})
