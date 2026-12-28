<script setup lang="ts">
import { customerEntry } from '@/utils/customerEntry'
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { RouterLink, RouterView, useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  ArrowDown,
  ArrowRight,
  Calendar,
  Close,
  Expand,
  Fold,
  Menu as MenuIcon,
  Odometer,
  Shop,
  SwitchButton,
} from '@element-plus/icons-vue'
import BrandMark from '@/components/BrandMark.vue'
import { ADMIN_MENU_GROUPS, MERCHANT_MENU_GROUPS, MERCHANT_PENDING_MENU_GROUPS, type MenuGroup } from '@/router/menu'
import { useAuthStore } from '@/stores/auth'
import { useUiStore } from '@/stores/ui'
import { isApprovedMerchant } from '@/utils/access'
import { formatTopbarClock, initialOf } from '@/utils/format'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const ui = useUiStore()

/* ------------------------------ 响应式布局 ------------------------------ */
const isMobile = ref(false)
let lastNarrow: boolean | null = null

function applyViewport(): void {
  const width = window.innerWidth
  const mobile = width < 768
  const narrow = width >= 768 && width < 1200
  isMobile.value = mobile
  if (mobile) {
    ui.closeMobileNav()
    lastNarrow = null
    return
  }
  if (lastNarrow === null) {
    if (narrow) ui.setSidebarCollapsed(true)
  } else if (narrow && !lastNarrow) {
    ui.setSidebarCollapsed(true)
  } else if (!narrow && lastNarrow) {
    ui.setSidebarCollapsed(false)
  }
  lastNarrow = narrow
}

const collapsed = computed(() => !isMobile.value && ui.sidebarCollapsed)

function handleToggleSidebar(): void {
  if (isMobile.value) ui.setMobileNav(!ui.mobileNavOpen)
  else ui.toggleSidebar()
}

/* ------------------------------ 菜单与面包屑 ------------------------------ */
const menuGroups = computed<MenuGroup[]>(() => {
  if (auth.isAdmin) return ADMIN_MENU_GROUPS
  if (!isApprovedMerchant(auth.user)) return MERCHANT_PENDING_MENU_GROUPS
  return MERCHANT_MENU_GROUPS
})

function isActive(path: string): boolean {
  return route.path === path || route.path.startsWith(`${path}/`)
}

const crumb = computed(() => ({
  workspace: auth.isAdmin ? '运营中心' : '商家工作台',
  group: (route.meta.group as string | undefined) || (auth.isAdmin ? '运营管理' : '商家工作台'),
  title: (route.meta.title as string | undefined) || '工作台',
}))

/* ------------------------------ 顶部时钟（上海时区） ------------------------------ */
const now = ref(new Date())
let clockTimer: number | undefined
const clock = computed(() => formatTopbarClock(now.value))

/* ------------------------------ 账号菜单与退出 ------------------------------ */
const loggingOut = ref(false)
const avatarText = computed(() => initialOf(auth.displayName))

async function handleLogout(): Promise<void> {
  if (loggingOut.value) return
  try {
    await ElMessageBox.confirm('退出后需要重新登录才能进入工作台，确认退出当前账号吗？', '退出登录', {
      confirmButtonText: '退出登录',
      cancelButtonText: '继续工作',
      type: 'warning',
    })
  } catch {
    return
  }
  loggingOut.value = true
  try {
    await auth.logout()
    ElMessage.success('已安全退出当前账号')
    await router.replace({ name: 'login' })
  } finally {
    loggingOut.value = false
  }
}

async function handleUserCommand(command: string | number | object): Promise<void> {
  if (command === 'customer') window.location.assign(customerEntry)
  else if (command === 'assistant') window.dispatchEvent(new Event('winggo-help'))
  else if (command === 'logout') await handleLogout()
  else if (command === 'shop') await router.push('/merchant/shop')
  else if (command === 'overview') await router.push('/admin/overview')
}

/* ------------------------------ 生命周期 ------------------------------ */
function onWindowResize(): void {
  applyViewport()
}

watch(
  () => route.fullPath,
  () => {
    ui.closeMobileNav()
  },
)

watch(
  () => ui.mobileNavOpen,
  (open) => {
    document.body.style.overflow = open && isMobile.value ? 'hidden' : ''
  },
)

onMounted(() => {
  applyViewport()
  window.addEventListener('resize', onWindowResize, { passive: true })
  clockTimer = window.setInterval(() => {
    now.value = new Date()
  }, 1000)
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', onWindowResize)
  if (clockTimer) window.clearInterval(clockTimer)
  document.body.style.overflow = ''
})
</script>

<template>
  <div class="app-shell" :class="{ 'is-collapsed': collapsed, 'is-mobile': isMobile, 'is-nav-open': ui.mobileNavOpen }">
    <transition name="wg-fade">
      <div v-if="isMobile && ui.mobileNavOpen" class="sidebar-scrim" aria-hidden="true" @click="ui.closeMobileNav()"></div>
    </transition>

    <aside class="app-sidebar" :class="{ 'is-collapsed': collapsed, 'is-open': isMobile && ui.mobileNavOpen }" aria-label="主导航">
      <div class="sb-brand">
        <RouterLink to="/" class="sb-brand-link" aria-label="翼递WingGo 首页">
          <BrandMark variant="light" :size="37" :icon-only="collapsed" />
        </RouterLink>
        <button v-if="isMobile" type="button" class="sb-close" aria-label="关闭导航" @click="ui.closeMobileNav()">
          <el-icon><Close /></el-icon>
        </button>
      </div>

      <div v-if="!collapsed" class="sb-workspace">
        <span class="sb-workspace-icon">
          <el-icon><component :is="auth.isAdmin ? Odometer : Shop" /></el-icon>
        </span>
        <span class="sb-workspace-text">
          <span class="sb-workspace-title">{{ auth.isAdmin ? '低空运营调度中心' : auth.workspaceName }}</span>
          <span class="sb-workspace-caption">{{ auth.isAdmin ? 'AIR OPS CONSOLE' : 'MERCHANT WORKSPACE' }}</span>
        </span>
      </div>

      <nav class="sb-nav">
        <div v-for="group in menuGroups" :key="group.label" class="nav-group">
          <p v-if="!collapsed" class="nav-group-label">
            <span>{{ group.label }}</span>
            <span class="nav-group-caption">{{ group.caption }}</span>
          </p>
          <RouterLink
            v-for="item in group.items"
            :key="item.path"
            :to="item.path"
            class="nav-item"
            :class="{ 'is-active': isActive(item.path) }"
            :title="collapsed ? item.title : undefined"
            :aria-current="isActive(item.path) ? 'page' : undefined"
          >
            <span class="nav-icon" aria-hidden="true"><el-icon><component :is="item.icon" /></el-icon></span>
            <span v-if="!collapsed" class="nav-text">
              <span class="nav-title">{{ item.title }}</span>
              <span class="nav-sub">{{ item.subtitle }}</span>
            </span>
          </RouterLink>
        </div>
      </nav>

      <div class="sb-foot">
        <div v-if="!collapsed" class="sb-demo-card">
          <div class="sb-demo-head"><span class="live-dot"></span><span>教学模拟环境</span></div>
          <p>航线、电量、位置与支付均为教学模拟数据，不连接真实无人机。</p>
        </div>
        <div v-else class="sb-demo-mini" title="教学模拟环境"><span class="live-dot"></span></div>
      </div>
    </aside>

    <div class="app-main">
      <header class="app-topbar">
        <button type="button" class="icon-btn" :aria-label="isMobile ? '打开导航' : collapsed ? '展开侧栏' : '折叠侧栏'" @click="handleToggleSidebar">
          <el-icon :size="19">
            <MenuIcon v-if="isMobile" />
            <Expand v-else-if="collapsed" />
            <Fold v-else />
          </el-icon>
        </button>

        <nav class="topbar-crumb" aria-label="面包屑">
          <span class="crumb-workspace">{{ crumb.workspace }}</span>
          <el-icon class="crumb-sep"><ArrowRight /></el-icon>
          <span class="crumb-group">{{ crumb.group }}</span>
          <el-icon class="crumb-sep"><ArrowRight /></el-icon>
          <span class="crumb-current">{{ crumb.title }}</span>
        </nav>

        <div class="topbar-spacer"></div>

        <div class="topbar-clock" aria-label="当前时间">
          <el-icon><Calendar /></el-icon>
          <span class="clock-date">{{ clock.dateText }} {{ clock.weekday }}</span>
          <span class="clock-divider"></span>
          <span class="clock-time num">{{ clock.timeText }}</span>
        </div>

        <el-dropdown trigger="click" placement="bottom-end" @command="handleUserCommand">
          <button type="button" class="user-chip" aria-label="账号菜单">
            <span class="user-avatar" aria-hidden="true">{{ avatarText }}</span>
            <span class="user-meta">
              <span class="user-name">{{ auth.displayName }}</span>
              <span class="user-role">{{ auth.roleLabel }}</span>
            </span>
            <el-icon class="user-caret"><ArrowDown /></el-icon>
          </button>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item v-if="auth.isAdmin" command="overview">
                <el-icon><Odometer /></el-icon>运营概览
              </el-dropdown-item>
              <el-dropdown-item v-if="auth.isMerchant" command="shop">
                <el-icon><Shop /></el-icon>店铺信息
              </el-dropdown-item>
              <el-dropdown-item command="assistant">翼小递 · AI 客服</el-dropdown-item>
              <el-dropdown-item command="customer"><el-icon><Shop /></el-icon>消费者点餐</el-dropdown-item>
              <el-dropdown-item divided command="logout" :disabled="loggingOut">
                <el-icon><SwitchButton /></el-icon>退出登录
              </el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </header>

      <main class="app-content">
        <RouterView v-slot="{ Component, route: currentRoute }">
          <transition name="wg-page" mode="out-in">
            <component :is="Component" :key="currentRoute.name || currentRoute.path" />
          </transition>
        </RouterView>
      </main>

      <footer class="app-footer">
        <span>翼递WingGo无人机外卖配送平台</span>
        <span class="foot-dot">·</span>
        <span>演示环境：航线 / 电量 / 位置 / 支付均为教学模拟数据</span>
      </footer>
    </div>
  </div>
</template>

<style scoped>
.app-shell {
  min-height: 100vh;
  position: relative;
}

/* ------------------------------ 侧栏 ------------------------------ */
.app-sidebar {
  position: fixed;
  top: 0;
  left: 0;
  bottom: 0;
  z-index: 60;
  width: var(--wg-sidebar-w);
  display: flex;
  flex-direction: column;
  color: #dcebf7;
  background:
    radial-gradient(320px 240px at 0% 0%, rgba(45, 212, 191, 0.18), transparent 68%),
    radial-gradient(300px 260px at 100% 100%, rgba(14, 165, 233, 0.16), transparent 70%),
    linear-gradient(180deg, #071b31 0%, #0a233e 48%, #0b2c49 100%);
  overflow: hidden;
  transition: width 0.24s ease;
  box-shadow: 10px 0 36px -28px rgba(4, 20, 38, 0.7);
}
.app-sidebar::before {
  content: '';
  position: absolute;
  inset: 0;
  background-image:
    linear-gradient(rgba(148, 200, 225, 0.055) 1px, transparent 1px),
    linear-gradient(90deg, rgba(148, 200, 225, 0.055) 1px, transparent 1px);
  background-size: 38px 38px;
  mask-image: linear-gradient(180deg, rgba(0, 0, 0, 0.8), transparent 68%);
  pointer-events: none;
}
.app-sidebar::after {
  content: '';
  position: absolute;
  left: 0;
  top: 0;
  bottom: 0;
  width: 1px;
  background: linear-gradient(180deg, rgba(94, 234, 212, 0.3), rgba(255, 255, 255, 0.04) 40%, transparent);
  pointer-events: none;
}
.app-sidebar.is-collapsed {
  width: var(--wg-sidebar-collapsed-w);
}

.sb-brand {
  position: relative;
  z-index: 1;
  height: 76px;
  padding: 0 20px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex: none;
}
.sb-brand-link {
  display: inline-flex;
  align-items: center;
  min-width: 0;
}
.is-collapsed .sb-brand {
  padding: 0;
  justify-content: center;
}
.sb-close {
  width: 34px;
  height: 34px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border: none;
  border-radius: 10px;
  background: rgba(255, 255, 255, 0.08);
  color: #dcebf7;
  cursor: pointer;
}
.sb-workspace {
  position: relative;
  z-index: 1;
  margin: 2px 14px 8px;
  padding: 10px 12px;
  display: flex;
  align-items: center;
  gap: 10px;
  border-radius: 14px;
  background: rgba(255, 255, 255, 0.055);
  border: 1px solid rgba(255, 255, 255, 0.075);
  flex: none;
}
.sb-workspace-icon {
  flex: none;
  width: 32px;
  height: 32px;
  border-radius: 10px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  background: rgba(45, 212, 191, 0.16);
  color: #8ef1e4;
  font-size: 17px;
}
.sb-workspace-text {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}
.sb-workspace-title {
  font-size: 14px;
  font-weight: 650;
  color: #f2fafd;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 152px;
}
.sb-workspace-caption {
  font-size: 10px;
  font-weight: 600;
  letter-spacing: 0.16em;
  color: #a3bfd3;
}

.sb-nav {
  position: relative;
  z-index: 1;
  flex: 1;
  overflow-y: auto;
  overflow-x: hidden;
  padding: 6px 12px 10px;
  scrollbar-color: rgba(148, 200, 225, 0.3) transparent;
}
.sb-nav::-webkit-scrollbar-thumb {
  background: rgba(148, 200, 225, 0.3);
  background-clip: content-box;
}
.nav-group + .nav-group {
  margin-top: 12px;
}
.nav-group-label {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  padding: 8px 10px 6px;
  font-size: 12px;
  font-weight: 650;
  letter-spacing: 0.08em;
  color: #acc6db;
}
.nav-group-caption {
  font-size: 10px;
  font-weight: 600;
  letter-spacing: 0.16em;
  color: #89acc3;
}
.nav-item {
  position: relative;
  display: flex;
  align-items: center;
  gap: 11px;
  min-height: 48px;
  padding: 8px 11px;
  margin-bottom: 3px;
  border-radius: 13px;
  color: #e0edf7;
  transition:
    background 0.2s ease,
    color 0.2s ease;
  overflow: hidden;
}
.nav-item:hover {
  background: rgba(255, 255, 255, 0.065);
  color: #ffffff;
}
.nav-item.is-active {
  color: #ffffff;
  background: linear-gradient(100deg, rgba(45, 212, 191, 0.24) 0%, rgba(56, 189, 248, 0.09) 100%);
  box-shadow: inset 0 0 0 1px rgba(94, 234, 212, 0.17);
}
.nav-item.is-active::before {
  content: '';
  position: absolute;
  left: 0;
  top: 50%;
  transform: translateY(-50%);
  width: 3px;
  height: 22px;
  border-radius: 0 4px 4px 0;
  background: linear-gradient(180deg, #5eead4, #38bdf8);
  box-shadow: 0 0 12px rgba(94, 234, 212, 0.7);
}
.nav-icon {
  flex: none;
  width: 31px;
  height: 31px;
  border-radius: 10px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 17px;
  background: rgba(255, 255, 255, 0.05);
  color: inherit;
  transition:
    background 0.2s ease,
    color 0.2s ease;
}
.nav-item:hover .nav-icon {
  background: rgba(255, 255, 255, 0.09);
}
.nav-item.is-active .nav-icon {
  background: rgba(45, 212, 191, 0.2);
  color: #9ff5ea;
}
.nav-text {
  display: flex;
  flex-direction: column;
  gap: 1px;
  min-width: 0;
  flex: 1;
}
.nav-title {
  font-size: 15px;
  font-weight: 650;
  line-height: 1.4;
  white-space: nowrap;
  letter-spacing: 0.01em;
}
.nav-sub {
  font-size: 12px;
  line-height: 1.5;
  color: #a7c1d6;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.nav-item.is-active .nav-sub {
  color: #bcf3ec;
}

.is-collapsed .sb-nav {
  padding: 10px 12px;
}
.is-collapsed .nav-group + .nav-group {
  margin-top: 10px;
  padding-top: 10px;
  border-top: 1px solid rgba(255, 255, 255, 0.08);
}
.is-collapsed .nav-item {
  justify-content: center;
  padding: 9px 0;
  min-height: 48px;
}
.is-collapsed .nav-item.is-active::before {
  height: 20px;
}
.is-collapsed .nav-icon {
  width: 34px;
  height: 34px;
  font-size: 18px;
}

.sb-foot {
  position: relative;
  z-index: 1;
  padding: 10px 14px 18px;
  flex: none;
}
.sb-demo-card {
  border-radius: 14px;
  padding: 11px 12px;
  background: linear-gradient(145deg, rgba(45, 212, 191, 0.13), rgba(56, 189, 248, 0.05));
  border: 1px solid rgba(94, 234, 212, 0.16);
}
.sb-demo-head {
  display: flex;
  align-items: center;
  gap: 7px;
  font-size: 13px;
  font-weight: 650;
  color: #a7f3ea;
  letter-spacing: 0.02em;
}
.sb-demo-card p {
  margin-top: 5px;
  font-size: 12px;
  line-height: 1.65;
  color: #b5ccdd;
}
.sb-demo-mini {
  display: flex;
  justify-content: center;
  padding: 10px 0 4px;
}

/* ------------------------------ 主区域 ------------------------------ */
.app-main {
  min-height: 100vh;
  margin-left: var(--wg-sidebar-w);
  display: flex;
  flex-direction: column;
  min-width: 0;
  transition: margin-left 0.24s ease;
}
.is-collapsed .app-main {
  margin-left: var(--wg-sidebar-collapsed-w);
}

.app-topbar {
  position: sticky;
  top: 0;
  z-index: 40;
  height: var(--wg-topbar-h);
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 0 28px;
  background: rgba(250, 252, 254, 0.84);
  backdrop-filter: blur(16px);
  -webkit-backdrop-filter: blur(16px);
  border-bottom: 1px solid rgba(217, 228, 238, 0.75);
}
.icon-btn {
  flex: none;
  width: 38px;
  height: 38px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: 11px;
  border: 1px solid transparent;
  background: transparent;
  color: var(--wg-ink-600);
  cursor: pointer;
  transition:
    background 0.18s ease,
    color 0.18s ease,
    border-color 0.18s ease;
}
.icon-btn:hover {
  background: #ffffff;
  color: var(--wg-teal-700);
  border-color: #e0eaf2;
  box-shadow: var(--wg-shadow-xs);
}
.topbar-crumb {
  display: flex;
  align-items: center;
  gap: 7px;
  min-width: 0;
  font-size: 14px;
  white-space: nowrap;
}
.crumb-workspace {
  color: var(--wg-ink-500);
}
.crumb-sep {
  font-size: 12px;
  color: var(--wg-ink-300);
}
.crumb-group {
  color: var(--wg-ink-500);
}
.crumb-current {
  font-weight: 700;
  color: var(--wg-ink-900);
  font-size: 14px;
}
.topbar-spacer {
  flex: 1;
}
.topbar-clock {
  display: flex;
  align-items: center;
  gap: 7px;
  padding: 7px 11px;
  border-radius: 11px;
  border: 1px solid #e7eef5;
  background: rgba(255, 255, 255, 0.68);
  color: var(--wg-ink-500);
  font-size: 13px;
  white-space: nowrap;
}
.topbar-clock .el-icon {
  font-size: 14px;
  color: var(--wg-teal-600);
}
.clock-divider {
  width: 1px;
  height: 11px;
  background: #d8e3ed;
}
.clock-time {
  font-weight: 700;
  color: var(--wg-ink-800);
  font-size: 14px;
}
.user-chip {
  display: inline-flex;
  align-items: center;
  gap: 9px;
  padding: 4px 9px 4px 5px;
  border-radius: 999px;
  border: 1px solid #e5edf5;
  background: rgba(255, 255, 255, 0.9);
  cursor: pointer;
  transition:
    border-color 0.18s ease,
    box-shadow 0.18s ease;
  max-width: 240px;
}
.user-chip:hover {
  border-color: #bfe3df;
  box-shadow: 0 8px 18px -14px rgba(13, 148, 136, 0.6);
}
.user-avatar {
  flex: none;
  width: 32px;
  height: 32px;
  border-radius: 50%;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 14px;
  font-weight: 700;
  color: #fff;
  background: linear-gradient(140deg, #0f9f93, #0d5c7e);
  box-shadow: inset 0 0 0 2px rgba(255, 255, 255, 0.28);
}
.user-meta {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 0;
  min-width: 0;
  line-height: 1.35;
}
.user-name {
  font-size: 14px;
  font-weight: 650;
  color: var(--wg-ink-800);
  max-width: 128px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.user-role {
  font-size: 12px;
  font-weight: 600;
  color: var(--wg-teal-700);
  letter-spacing: 0.02em;
}
.user-caret {
  font-size: 12px;
  color: var(--wg-ink-400);
}

.app-content {
  flex: 1;
  width: 100%;
  max-width: calc(var(--wg-content-max) + 56px);
  margin: 0 auto;
  padding: 24px 28px 28px;
  min-width: 0;
}

.app-footer {
  display: flex;
  align-items: center;
  justify-content: center;
  flex-wrap: wrap;
  gap: 6px;
  padding: 8px 24px 22px;
  font-size: 13px;
  color: var(--wg-ink-400);
  text-align: center;
}
.foot-dot {
  color: var(--wg-ink-300);
}

/* ------------------------------ 移动端 / 窄屏 ------------------------------ */
.sidebar-scrim {
  position: fixed;
  inset: 0;
  z-index: 55;
  background: rgba(4, 16, 30, 0.56);
  backdrop-filter: blur(2px);
}

@media (max-width: 1199px) {
  .app-content {
    padding: 22px 22px 26px;
  }
  .app-topbar {
    padding: 0 20px;
  }
}

@media (max-width: 960px) {
  .topbar-clock {
    display: none;
  }
  .crumb-workspace,
  .topbar-crumb .crumb-sep:first-of-type,
  .topbar-crumb .crumb-sep:nth-of-type(2),
  .crumb-group {
    display: none;
  }
}

@media (max-width: 767px) {
  .app-sidebar {
    width: 274px;
    transform: translateX(-102%);
    transition: transform 0.26s cubic-bezier(0.22, 0.61, 0.36, 1);
    z-index: 70;
    border-radius: 0 22px 22px 0;
  }
  .app-sidebar.is-open {
    transform: translateX(0);
  }
  .app-main {
    margin-left: 0 !important;
  }
  .app-topbar {
    padding: 0 13px;
    gap: 7px;
    height: 60px;
  }
  .app-content {
    padding: 16px 13px 20px;
  }
  .topbar-crumb {
    font-size: 14px;
  }
  .crumb-current {
    font-size: 14.5px;
    max-width: 42vw;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  .user-chip {
    padding: 3px;
    border: none;
    background: transparent;
    gap: 3px;
  }
  .user-chip:hover {
    box-shadow: none;
  }
  .user-meta {
    display: none;
  }
  .user-caret {
    display: none;
  }
  .app-footer {
    padding: 4px 14px 18px;
    font-size: 12px;
  }
  .foot-dot {
    display: none;
  }
  .app-footer span:first-child {
    display: none;
  }
}
</style>
