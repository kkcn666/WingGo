<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'

const route = useRoute()
const router = useRouter()

const tabs = [
  { key: 'home', label: '首页', to: '/home', icon: 'wap-home-o', activeIcon: 'wap-home' },
  { key: 'orders', label: '订单', to: '/orders', icon: 'orders-o', activeIcon: 'orders-o' },
  { key: 'profile', label: '我的', to: '/profile', icon: 'user-o', activeIcon: 'user' },
] as const

const activeKey = computed(() => {
  if (route.path.startsWith('/orders')) return 'orders'
  if (route.path.startsWith('/profile')) return 'profile'
  return 'home'
})

function go(to: string, key: string): void {
  if (activeKey.value === key) {
    // 再次点击当前 Tab：回到顶部（原生滚动更顺滑）
    window.scrollTo({ top: 0, behavior: 'smooth' })
    return
  }
  void router.push(to)
}
</script>

<template>
  <nav class="tabbar-wrap" aria-label="点餐主导航">
    <div class="tabbar">
      <button
        v-for="tab in tabs"
        :key="tab.key"
        type="button"
        class="tabbar__item"
        :class="{ 'is-active': activeKey === tab.key }"
        :aria-current="activeKey === tab.key ? 'page' : undefined"
        @click="go(tab.to, tab.key)"
      >
        <van-icon :name="activeKey === tab.key ? tab.activeIcon : tab.icon" class="tabbar__icon" />
        <span class="tabbar__label">{{ tab.label }}</span>
      </button>
    </div>
  </nav>
</template>

<style scoped>
.tabbar-wrap {
  position: fixed;
  bottom: calc(10px + env(safe-area-inset-bottom));
  left: 50%;
  z-index: 90;
  width: calc(100% - 24px);
  max-width: calc(var(--wg-app-max) - 24px);
  transform: translateX(-50%);
  pointer-events: none;
}

.tabbar {
  display: flex;
  gap: 4px;
  padding: 6px;
  border: 1px solid rgba(255, 255, 255, 0.85);
  border-radius: 25px;
  background: rgba(255, 255, 255, 0.93);
  box-shadow:
    0 18px 40px -16px rgba(4, 44, 40, 0.32),
    0 4px 12px rgba(4, 44, 40, 0.06);
  -webkit-backdrop-filter: blur(18px) saturate(1.4);
  backdrop-filter: blur(18px) saturate(1.4);
  pointer-events: auto;
}

.tabbar__item {
  position: relative;
  display: flex;
  flex: 1;
  align-items: center;
  justify-content: center;
  gap: 6px;
  min-height: 50px;
  padding: 0 8px;
  border-radius: 19px;
  color: var(--wg-muted);
  transition:
    background 0.25s ease,
    color 0.25s ease,
    transform 0.18s ease;
}

.tabbar__item:active {
  transform: scale(0.96);
}

.tabbar__icon {
  font-size: 20px;
  line-height: 1;
}

.tabbar__label {
  font-size: 13px;
  font-weight: 600;
  letter-spacing: 0.02em;
  line-height: 1;
}

.tabbar__item.is-active {
  color: #ffffff;
  background: linear-gradient(140deg, #123f3b 0%, #0a2f2c 100%);
  box-shadow: 0 10px 18px -10px rgba(6, 42, 38, 0.65);
}

.tabbar__item.is-active .tabbar__icon {
  color: #ffcfa9;
}
@media (min-width: 768px) {
  .tabbar-wrap {
    position: sticky;
    top: 0;
    left: auto;
    transform: none;
    width: 100%;
    padding: 8px 0;
    background: var(--wg-bg);
  }
  .tabbar {
    max-width: 460px;
    margin: auto;
    border-radius: 18px;
    box-shadow: 0 2px 9px rgba(4,44,40,.08);
  }
  .tabbar__item { min-height: 44px; border-radius: 14px; }
  .tabbar__label { font-size: 15px; }
}
</style>
