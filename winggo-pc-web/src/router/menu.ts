/** 侧栏菜单配置（按角色切换；路径与契约 §7.1 完全一致） */
import type { Component } from 'vue'
import {
  Bell,
  Cpu,
  DataAnalysis,
  Dish,
  Odometer,
  Position,
  Shop,
  Tickets,
} from '@element-plus/icons-vue'

export interface MenuItem {
  path: string
  title: string
  subtitle: string
  icon: Component
}

export interface MenuGroup {
  label: string
  caption: string
  items: MenuItem[]
}

export const ADMIN_MENU_GROUPS: MenuGroup[] = [
  {
    label: '运营管理',
    caption: 'OPERATIONS',
    items: [
      { path: '/admin/overview', title: '运营概览', subtitle: '今日运营与待办', icon: Odometer },
      { path: '/admin/merchants', title: '商家审核', subtitle: '入驻申请审核', icon: Shop },
      { path: '/admin/dishes', title: '菜品审核', subtitle: '菜品上架审核', icon: Dish },
      { path: '/admin/orders', title: '订单总览', subtitle: '全量订单明细', icon: Tickets },
    ],
  },
  {
    label: '低空调度',
    caption: 'AIR OPS',
    items: [
      { path: '/admin/dispatch', title: '调度中心', subtitle: '派单 · 航线 · 控制', icon: Position },
      { path: '/admin/fleet', title: '机队与机巢', subtitle: '档案与运行状态', icon: Cpu },
      { path: '/admin/dashboard', title: '数据看板', subtitle: '运营数据洞察', icon: DataAnalysis },
    ],
  },
]

export const MERCHANT_MENU_GROUPS: MenuGroup[] = [
  {
    label: '商家工作台',
    caption: 'MERCHANT DESK',
    items: [
      { path: '/merchant/workbench', title: '接单工作台', subtitle: '接单 · 拒单 · 出餐', icon: Bell },
      { path: '/merchant/dishes', title: '菜品管理', subtitle: '分类 · 菜品 · 上下架', icon: Dish },
      { path: '/merchant/shop', title: '店铺信息', subtitle: '资料 · 评价摘要', icon: Shop },
    ],
  },
]

export const MERCHANT_PENDING_MENU_GROUPS: MenuGroup[] = [
  {
    label: '入驻审核',
    caption: 'ONBOARDING',
    items: [{ path: '/merchant/shop', title: '店铺信息', subtitle: '审核状态与店铺资料', icon: Shop }],
  },
]

/** 路径 → 所属分组与标题（用于顶部面包屑） */
export const ADMIN_CRUMB_MAP: Record<string, { group: string; title: string }> = Object.fromEntries(
  ADMIN_MENU_GROUPS.flatMap((group) => group.items.map((item) => [item.path, { group: group.label, title: item.title }])),
)

export const MERCHANT_CRUMB_MAP: Record<string, { group: string; title: string }> = Object.fromEntries(
  MERCHANT_MENU_GROUPS.flatMap((group) => group.items.map((item) => [item.path, { group: group.label, title: item.title }])),
)
