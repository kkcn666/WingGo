/**
 * 路由与角色守卫（契约 §7.1）
 * - 未登录 → /login?redirect=...
 * - CUSTOMER 禁止进入 PC 工作台
 * - MERCHANT 仅可访问 /merchant/*；ADMIN 仅可访问 /admin/*
 * - 待审核 / 已驳回商家仅可访问 /merchant/shop（查看审核状态与店铺资料）
 */
import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { ElMessage } from 'element-plus'
import type { Role } from '@/api/types'
import AppLayout from '@/layouts/AppLayout.vue'
import { useAuthStore } from '@/stores/auth'
import { writeLastAccount } from '@/utils/session'
import { isApprovedMerchant, roleHome } from '@/utils/access'

declare module 'vue-router' {
  interface RouteMeta {
    title?: string
    public?: boolean
    requiresAuth?: boolean
    roles?: Role[]
    group?: string
  }
}

const routes: RouteRecordRaw[] = [
  {
    path: '/login',
    name: 'login',
    component: () => import('@/views/LoginView.vue'),
    meta: { public: true, title: '登录' },
  },
  {
    path: '/admin',
    component: AppLayout,
    redirect: '/admin/overview',
    meta: { requiresAuth: true, roles: ['ADMIN'] },
    children: [
      {
        path: 'overview',
        name: 'admin-overview',
        component: () => import('@/views/admin/OverviewView.vue'),
        meta: { title: '运营概览', group: '运营管理' },
      },
      {
        path: 'merchants',
        name: 'admin-merchants',
        component: () => import('@/views/admin/MerchantAuditView.vue'),
        meta: { title: '商家审核', group: '运营管理' },
      },
      {
        path: 'dishes',
        name: 'admin-dishes',
        component: () => import('@/views/admin/DishAuditView.vue'),
        meta: { title: '菜品审核', group: '运营管理' },
      },
      {
        path: 'orders',
        name: 'admin-orders',
        component: () => import('@/views/admin/OrderListView.vue'),
        meta: { title: '订单总览', group: '运营管理' },
      },
      {
        path: 'dispatch',
        name: 'admin-dispatch',
        component: () => import('@/views/admin/DispatchCenterView.vue'),
        meta: { title: '调度中心', group: '低空调度' },
      },
      {
        path: 'fleet',
        name: 'admin-fleet',
        component: () => import('@/views/admin/FleetView.vue'),
        meta: { title: '机队与机巢', group: '低空调度' },
      },
      {
        path: 'dashboard',
        name: 'admin-dashboard',
        component: () => import('@/views/admin/DashboardView.vue'),
        meta: { title: '数据看板', group: '低空调度' },
      },
    ],
  },
  {
    path: '/merchant',
    component: AppLayout,
    redirect: '/merchant/workbench',
    meta: { requiresAuth: true, roles: ['MERCHANT'] },
    children: [
      {
        path: 'workbench',
        name: 'merchant-workbench',
        component: () => import('@/views/merchant/WorkbenchView.vue'),
        meta: { title: '接单工作台', group: '商家工作台' },
      },
      {
        path: 'dishes',
        name: 'merchant-dishes',
        component: () => import('@/views/merchant/DishManageView.vue'),
        meta: { title: '菜品管理', group: '商家工作台' },
      },
      {
        path: 'shop',
        name: 'merchant-shop',
        component: () => import('@/views/merchant/ShopProfileView.vue'),
        meta: { title: '店铺信息', group: '商家工作台' },
      },
    ],
  },
  {
    path: '/',
    redirect: '/login',
  },
  {
    path: '/:pathMatch(.*)*',
    name: 'not-found',
    component: () => import('@/views/NotFoundView.vue'),
    meta: { public: true, title: '页面未找到' },
  },
]

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes,
  scrollBehavior: () => ({ top: 0 }),
})

router.beforeEach(async (to) => {
  const auth = useAuthStore()
  // An entry from the other portal must never resume a previous visitor's account.
  if (to.path === '/login' && to.query.switch === '1') {
    auth.clear()
    writeLastAccount('')
    return { path: '/login', replace: true }
  }

  // 公开页：已登录的非消费者访问登录页时回到自己的工作台
  if (to.meta.public) {
    if (to.name === 'login' && auth.hasToken) {
      try {
        const user = await auth.ensureUser(true)
        if (user && user.role !== 'CUSTOMER') return roleHome(user)
        if (user && user.role === 'CUSTOMER') auth.clear()
      } catch {
        auth.clear()
      }
    }
    return true
  }

  if (!to.meta.requiresAuth) return true

  if (!auth.hasToken) {
    return {
      name: 'login',
      query: to.fullPath && to.fullPath !== '/' ? { redirect: to.fullPath } : {},
    }
  }

  let user = auth.user
  try {
    user = await auth.ensureUser()
  } catch {
    user = null
  }

  if (!auth.hasToken || !user) {
    return { name: 'login', query: { redirect: to.fullPath, expired: '1' } }
  }

  if (user.role === 'CUSTOMER') {
    auth.clear()
    return { name: 'login', query: { from: 'customer' } }
  }

  const allowedRoles = to.matched.flatMap((record) => record.meta.roles ?? [])
  if (allowedRoles.length > 0 && !allowedRoles.includes(user.role)) {
    ElMessage.warning('当前账号无权访问该页面，已返回你的工作台')
    return roleHome(user)
  }

  // 待审核 / 已驳回商家仅可查看店铺信息与审核状态
  if (user.role === 'MERCHANT' && !isApprovedMerchant(user) && to.path !== '/merchant/shop') {
    ElMessage.info('店铺审核通过后才能使用该功能，请先查看审核状态')
    return { path: '/merchant/shop' }
  }

  return true
})

router.afterEach((to) => {
  const base = '翼递WingGo'
  document.title = to.meta.title ? `${to.meta.title} · ${base}` : `${base}无人机外卖配送平台`
})

export default router
