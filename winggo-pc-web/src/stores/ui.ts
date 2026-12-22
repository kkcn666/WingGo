/** 界面偏好：侧栏折叠（持久化）与移动端抽屉导航 */
import { ref } from 'vue'
import { defineStore } from 'pinia'

const COLLAPSE_KEY = 'winggo_pc_sidebar_collapsed'

function readCollapsed(): boolean {
  try {
    return window.localStorage.getItem(COLLAPSE_KEY) === '1'
  } catch {
    return false
  }
}

function writeCollapsed(value: boolean): void {
  try {
    window.localStorage.setItem(COLLAPSE_KEY, value ? '1' : '0')
  } catch {
    /* ignore */
  }
}

export const useUiStore = defineStore('ui', () => {
  const sidebarCollapsed = ref<boolean>(readCollapsed())
  const mobileNavOpen = ref(false)

  function setSidebarCollapsed(value: boolean): void {
    sidebarCollapsed.value = value
    writeCollapsed(value)
  }

  function toggleSidebar(): void {
    setSidebarCollapsed(!sidebarCollapsed.value)
  }

  function setMobileNav(open: boolean): void {
    mobileNavOpen.value = open
  }

  function closeMobileNav(): void {
    mobileNavOpen.value = false
  }

  return { sidebarCollapsed, mobileNavOpen, setSidebarCollapsed, toggleSidebar, setMobileNav, closeMobileNav }
})
