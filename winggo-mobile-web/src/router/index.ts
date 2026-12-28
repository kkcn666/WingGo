import { createRouter, createWebHistory } from 'vue-router'
import type { RouteRecordRaw } from 'vue-router'
import { ApiError } from '@/api/http'
import { useAuthStore } from '@/stores/auth'
import { safeRedirect } from '@/utils/redirect'

declare module 'vue-router' {
  interface RouteMeta {
    /** 浏览器标题（追加「· 翼递WingGo」） */
    title?: string
    /** 需要登录（未登录 → /login?redirect=...） */
    requiresAuth?: boolean
    /** 仅游客可访问（已登录消费者访问会跳回 redirect 或 /home） */
    guestOnly?: boolean
    /** 显示底部 Tabbar（首页 / 订单 / 我的） */
    tab?: boolean
  }
}

const routes: RouteRecordRaw[] = [
  { path: '/', redirect: '/home' },
  {
    path: '/login',
    name: 'login',
    component: () => import('@/views/LoginView.vue'),
    meta: { title: '登录', guestOnly: true },
  },
  {
    path: '/register',
    name: 'register',
    component: () => import('@/views/RegisterView.vue'),
    meta: { title: '注册', guestOnly: true },
  },
  {
    path: '/home',
    name: 'home',
    component: () => import('@/views/HomeView.vue'),
    meta: { title: '首页', tab: true },
  },
  {
    path: '/dish/:id(\\d+)',
    name: 'dish',
    component: () => import('@/views/DishDetailView.vue'),
    meta: { title: '菜品详情' },
  },
  {
    path: '/cart',
    name: 'cart',
    component: () => import('@/views/CartView.vue'),
    meta: { title: '购物车', requiresAuth: true },
  },
  {
    path: '/checkout',
    name: 'checkout',
    component: () => import('@/views/CheckoutView.vue'),
    meta: { title: '确认订单', requiresAuth: true },
  },
  {
    path: '/orders',
    name: 'orders',
    component: () => import('@/views/OrdersView.vue'),
    meta: { title: '我的订单', requiresAuth: true, tab: true },
  },
  {
    path: '/orders/:id(\\d+)',
    name: 'order-detail',
    component: () => import('@/views/OrderDetailView.vue'),
    meta: { title: '订单追踪', requiresAuth: true },
  },
  {
    path: '/review/:orderId(\\d+)',
    name: 'review',
    component: () => import('@/views/ReviewView.vue'),
    meta: { title: '评价订单', requiresAuth: true },
  },
  {
    path: '/profile',
    name: 'profile',
    component: () => import('@/views/ProfileView.vue'),
    meta: { title: '我的', requiresAuth: true, tab: true },
  },
  {
    path: '/address',
    name: 'address',
    component: () => import('@/views/AddressView.vue'),
    meta: { title: '收货地址', requiresAuth: true },
  },
  {
    path: '/merchant-apply',
    name: 'merchant-apply',
    component: () => import('@/views/MerchantApplyView.vue'),
    meta: { title: '商家入驻', requiresAuth: true },
  },
  {
    path: '/:pathMatch(.*)*',
    name: 'not-found',
    component: () => import('@/views/NotFoundView.vue'),
    meta: { title: '页面未找到' },
  },
]

const router = createRouter({
  // history 模式：base 开发为 /，生产构建为 /m/（需 Nginx try_files ... /m/index.html 回退）
  history: createWebHistory(import.meta.env.BASE_URL),
  routes,
  scrollBehavior(_to, _from, savedPosition) {
    if (savedPosition) return savedPosition
    return { top: 0 }
  },
})

/** 首次进入应用时是否已用 /auth/me 校验过本地 token。 */
let bootstrapped = false

router.beforeEach(async (to) => {
  const auth = useAuthStore()
  // An entry from the other portal must never resume a previous visitor's account.
  if (to.path === '/login' && to.query.switch === '1') {
    auth.reset()
    return { path: '/login', replace: true }
  }

  // 1) 首次进入：有 token 时校验并刷新用户信息（角色 / 商家状态可能已在工作台变化）
  if (auth.token && !bootstrapped) {
    try {
      await auth.fetchMe()
    } catch (error) {
      if (error instanceof ApiError && error.isAuthError) {
        auth.reset()
      }
      // 网络错误：保留本地登录态，由页面展示真实错误与重试入口
    }
    bootstrapped = true
  }

  // 2) 点餐平台校验消费者身份，其他角色转到登录页选择工作台
  if (auth.token && auth.user && auth.user.role !== 'CUSTOMER') {
    auth.reset()
    if (to.name !== 'login' || to.query.notice !== 'role') {
      return { path: '/login', query: { notice: 'role' } }
    }
  }

  // 3) 已登录消费者访问登录 / 注册：回到原目标或首页
  if (to.meta.guestOnly && auth.token && auth.user?.role === 'CUSTOMER') {
    const redirect = safeRedirect(to.query.redirect)
    return redirect || { path: '/home' }
  }

  // 4) 需要登录的页面：未登录 → /login?redirect=原路径
  if (to.meta.requiresAuth && !(auth.token && auth.user)) {
    return {
      path: '/login',
      query: to.fullPath && to.fullPath !== '/' ? { redirect: to.fullPath } : {},
    }
  }

  return true
})

router.afterEach((to) => {
  const title = to.meta.title
  document.title = title ? `${title} · 翼递WingGo` : '翼递WingGo无人机外卖配送平台'
})

export default router
