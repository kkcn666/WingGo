/** 角色访问与登录后跳转的纯函数（不依赖 Pinia / Router，便于守卫与登录页复用） */
import type { UserVO } from '@/api/types'

/** 是否为“已通过审核”的商家（仅此类商家可使用接单工作台 / 菜品管理 / 评价等 /merchant/** 能力） */
export function isApprovedMerchant(user: UserVO | null | undefined): boolean {
  return !!user && user.role === 'MERCHANT' && user.merchantStatus === 'APPROVED'
}

/** 各角色登录后的默认首页 */
export function roleHome(user: UserVO | null | undefined): string {
  if (!user) return '/login'
  if (user.role === 'ADMIN') return '/admin/overview'
  if (user.role === 'MERCHANT') return isApprovedMerchant(user) ? '/merchant/workbench' : '/merchant/shop'
  return '/login'
}

/**
 * 登录成功后计算跳转目标：
 * - 只接受与当前角色前缀匹配的站内 redirect，避免越权跳转与开放重定向
 * - 待审核 / 已驳回商家只能进入 /merchant/shop
 */
export function resolvePostLoginTarget(user: UserVO, redirect?: string | null): string {
  const home = roleHome(user)
  if (!redirect || typeof redirect !== 'string') return home
  if (!redirect.startsWith('/') || redirect.startsWith('//')) return home
  if (redirect === '/login' || redirect.startsWith('/login?') || redirect === '/') return home
  if (user.role === 'ADMIN') {
    return redirect === '/admin' || redirect.startsWith('/admin/') ? redirect : home
  }
  if (user.role === 'MERCHANT') {
    if (!isApprovedMerchant(user)) return home
    return redirect === '/merchant' || redirect.startsWith('/merchant/') ? redirect : home
  }
  return home
}

/** 将商家审核状态转成提示文案 */
export function merchantStatusHint(user: UserVO | null | undefined): { title: string; description: string } {
  if (!user) return { title: '未登录', description: '请先登录后查看店铺信息。' }
  if (user.merchantStatus === 'APPROVED') {
    return { title: '店铺已通过审核', description: '当前可正常接单、管理菜品并维护店铺资料。' }
  }
  if (user.merchantStatus === 'REJECTED') {
    return { title: '入驻申请已驳回', description: '请根据审核意见修改店铺资料后重新提交申请，审核通过后才能营业。' }
  }
  return { title: '入驻申请审核中', description: '平台管理员审核通过前，仅可查看店铺资料与审核状态；通过后自动解锁接单工作台与菜品管理。' }
}
