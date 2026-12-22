import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { authApi } from '@/api/auth'
import type { AuthVO, LoginPayload, RegisterPayload, UserVO } from '@/types/api'
import { clearSession, getStoredUser, getToken, saveSession, updateStoredUser } from '@/utils/session'

/**
 * 登录态：token + 当前用户（持久化到 localStorage，刷新后恢复）。
 * 未登录可浏览首页与菜品；购物车结算 / 订单 / 个人中心等由路由守卫拦截。
 */
export const useAuthStore = defineStore('auth', () => {
  const token = ref<string>(getToken())
  const user = ref<UserVO | null>(getStoredUser())

  const isLoggedIn = computed(() => Boolean(token.value))
  const isCustomer = computed(() => user.value?.role === 'CUSTOMER')
  const displayName = computed(() => user.value?.nickname || user.value?.username || '朋友')

  function applySession(auth: AuthVO): AuthVO {
    token.value = auth.token
    user.value = auth.user
    saveSession(auth.token, auth.user)
    return auth
  }

  async function login(payload: LoginPayload): Promise<AuthVO> {
    const auth = await authApi.login(payload)
    return applySession(auth)
  }

  async function register(payload: RegisterPayload): Promise<AuthVO> {
    const auth = await authApi.register(payload)
    return applySession(auth)
  }

  /** 重新拉取当前用户（路由首次进入时校验 token 并同步角色 / 商家状态）。 */
  async function fetchMe(): Promise<UserVO | null> {
    if (!token.value) return null
    const me = await authApi.getMe()
    user.value = me
    updateStoredUser(me)
    return me
  }

  /** 仅清理本地登录态（不调用接口）。 */
  function reset(): void {
    token.value = ''
    user.value = null
    clearSession()
  }

  /** 退出登录：调用无状态 logout（失败不阻塞），随后清理本地会话。 */
  async function logout(): Promise<void> {
    try {
      if (token.value) await authApi.logout()
    } catch {
      /* 无状态 JWT：即使接口失败或 token 过期也完成本地登出 */
    } finally {
      reset()
    }
  }

  return {
    token,
    user,
    isLoggedIn,
    isCustomer,
    displayName,
    login,
    register,
    fetchMe,
    reset,
    logout,
  }
})
