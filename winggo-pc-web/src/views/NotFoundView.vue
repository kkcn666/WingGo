<script setup lang="ts">
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { ArrowLeft, House } from '@element-plus/icons-vue'
import BrandMark from '@/components/BrandMark.vue'
import { useAuthStore } from '@/stores/auth'
import { isApprovedMerchant, roleHome } from '@/utils/access'

const router = useRouter()
const auth = useAuthStore()

const homePath = computed(() => {
  const user = auth.user
  if (auth.hasToken && user && user.role !== 'CUSTOMER' && (user.role === 'ADMIN' || isApprovedMerchant(user) || user.merchantStatus !== 'APPROVED')) {
    return roleHome(user)
  }
  return '/login'
})
</script>

<template>
  <div class="nf-page">
    <header class="nf-top">
      <BrandMark variant="dark" :size="40" />
    </header>
    <main class="nf-main">
      <div class="nf-art" aria-hidden="true">
        <span class="nf-code">404</span>
        <svg viewBox="0 0 420 230" fill="none">
          <defs>
            <linearGradient id="nf-route" x1="0" y1="0" x2="1" y2="1">
              <stop offset="0" stop-color="#5eead4" />
              <stop offset="1" stop-color="#38bdf8" />
            </linearGradient>
          </defs>
          <ellipse cx="210" cy="204" rx="150" ry="14" fill="#0e7490" opacity=".08" />
          <circle cx="210" cy="116" r="88" stroke="#bfe6e2" stroke-dasharray="4 9" stroke-width="1.6" />
          <circle cx="210" cy="116" r="62" fill="#f0f9f8" />
          <path d="M64 162C110 96 156 168 208 120s92-68 148-22" stroke="url(#nf-route)" stroke-width="3" stroke-linecap="round" stroke-dasharray="2 11" />
          <circle cx="64" cy="162" r="6" fill="#0d9488" />
          <circle cx="356" cy="98" r="6" fill="#0ea5e9" />
          <g transform="translate(208 116)">
            <circle r="27" fill="#fff" stroke="#bfe6e2" />
            <path d="M12-14-14 2l11 4 4 11 11-31Z" fill="#0d9488" />
            <path d="M12-14-3 6l4 11 11-31Z" fill="#0b7a71" opacity=".4" />
          </g>
          <circle cx="96" cy="62" r="4" fill="#99f6e4" />
          <circle cx="330" cy="164" r="3" fill="#bae6fd" />
        </svg>
      </div>
      <p class="nf-kicker">FLIGHT PATH NOT FOUND</p>
      <h1 class="nf-title">这条航线暂时没有通向页面</h1>
      <p class="nf-desc">你访问的地址不存在，或已被移动到其他工作区。可以返回你的工作台，或重新登录后继续。</p>
      <div class="nf-actions">
        <el-button type="primary" size="large" :icon="House" @click="router.push(homePath)">返回工作台</el-button>
        <el-button size="large" :icon="ArrowLeft" @click="router.push('/login')">回到登录页</el-button>
      </div>
    </main>
    <footer class="nf-foot">翼递 WingGo · 低空校园配送调度平台</footer>
  </div>
</template>

<style scoped>
.nf-page {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 26px 28px;
}
.nf-top {
  width: 100%;
  max-width: 1180px;
  display: flex;
  align-items: center;
}
.nf-main {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  text-align: center;
  padding: 24px 0 40px;
  max-width: 560px;
}
.nf-art {
  position: relative;
  width: min(100%, 420px);
  margin-bottom: 6px;
}
.nf-art svg {
  width: 100%;
  height: auto;
  display: block;
}
.nf-code {
  position: absolute;
  left: 50%;
  top: 46%;
  transform: translate(-50%, -50%);
  font-family: var(--wg-font-display);
  font-size: 66px;
  font-weight: 800;
  letter-spacing: 0.08em;
  color: rgba(13, 92, 126, 0.08);
  pointer-events: none;
}
.nf-kicker {
  font-size: 10.5px;
  font-weight: 700;
  letter-spacing: 0.2em;
  color: var(--wg-teal-700);
}
.nf-title {
  margin-top: 10px;
  font-family: var(--wg-font-display);
  font-size: 27px;
  font-weight: 800;
  letter-spacing: -0.02em;
  color: var(--wg-ink-900);
}
.nf-desc {
  margin-top: 10px;
  max-width: 430px;
  font-size: 13.5px;
  line-height: 1.75;
  color: var(--wg-ink-500);
}
.nf-actions {
  margin-top: 24px;
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
  justify-content: center;
}
.nf-foot {
  font-size: 11.5px;
  color: var(--wg-ink-400);
}
</style>
