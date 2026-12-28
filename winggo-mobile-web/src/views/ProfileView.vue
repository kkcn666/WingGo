<script setup lang="ts">
import { workspaceEntry } from '@/workspace'
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showConfirmDialog, showDialog, showFailToast, showSuccessToast } from 'vant'
import BrandMark from '@/components/BrandMark.vue'
import { useAuthStore } from '@/stores/auth'
import { useCartStore } from '@/stores/cart'
import { initialOf, maskPhone, roleLabel } from '@/utils/format'

const router = useRouter()
const auth = useAuthStore()
const cart = useCartStore()

const loggingOut = ref(false)

const displayName = computed(() => auth.user?.nickname || auth.user?.username || '翼递WingGo用户')
const username = computed(() => (auth.user?.username ? `@${auth.user.username}` : ''))
const maskedPhone = computed(() => auth.user?.maskedPhone || maskPhone(auth.user?.phone) || '—')
const roleText = computed(() => auth.user?.roleLabel || roleLabel(auth.user?.role))
const avatarInitial = computed(() => initialOf(displayName.value))

const cartTileDesc = computed(() => (cart.totalCount > 0 ? `购物车已有 ${cart.totalCount} 件` : '去挑点好吃的'))

const applyTileDesc = computed(() => {
  switch (auth.user?.merchantStatus) {
    case 'PENDING':
      return '入驻申请审核中'
    case 'APPROVED':
      return '已通过，可登录工作台'
    case 'REJECTED':
      return '被驳回，可修改重提'
    default:
      return '有店铺？申请入驻'
  }
})

async function refreshProfile(): Promise<void> {
  if (!auth.token) return
  try {
    const me = await auth.fetchMe()
    if (me && me.role !== 'CUSTOMER') {
      // 账号可能已在工作台审核升级为商家：清出点餐平台并提示前往工作台登录
      auth.reset()
      await showDialog({
        title: '账号角色已变更',
        message: '你的入驻申请已通过，账号已升级为商家。\n请前往商家工作台登录，继续经营你的店铺。',
        confirmButtonText: '前往登录页',
        confirmButtonColor: '#0E8C82',
      }).catch(() => undefined)
      window.location.assign(workspaceEntry)
    }
  } catch {
    // 401 由全局拦截器处理并跳登录；网络错误时保留本地缓存的用户信息
  }
}

async function onLogout(): Promise<void> {
  if (loggingOut.value) return
  try {
    await showConfirmDialog({
      title: '退出登录？',
      message: '退出后需重新登录才能查看订单与地址；本地购物车仍会保留在本机，下次登录后可继续使用。',
      confirmButtonText: '退出登录',
      cancelButtonText: '再想想',
      confirmButtonColor: '#E25745',
    })
  } catch {
    return
  }
  loggingOut.value = true
  try {
    await auth.logout()
    showSuccessToast('已退出登录')
    await router.replace('/login')
  } catch (error) {
    showFailToast(error instanceof Error ? error.message : '退出登录失败，请稍后重试')
  } finally {
    loggingOut.value = false
  }
}

onMounted(() => {
  void refreshProfile()
})
function openAssistant() { window.dispatchEvent(new Event('winggo-help')) }
</script>

<template>
  <div class="profile-page page page--tab">
    <!-- 用户 Hero -->
    <header class="profile-hero">
      <span class="profile-hero__ring profile-hero__ring--a" aria-hidden="true"></span>
      <span class="profile-hero__ring profile-hero__ring--b" aria-hidden="true"></span>

      <div class="profile-hero__top">
        <div class="profile-brand">
          <BrandMark :size="32" variant="white" />
          <span class="profile-brand__name">翼递<small>WingGo</small></span>
        </div>
        <span class="profile-hero__portal">消费者端</span>
      </div>

      <div class="profile-user">
        <span class="profile-avatar" aria-hidden="true">{{ avatarInitial }}</span>
        <div class="profile-user__body">
          <p class="profile-user__hello">你好，</p>
          <h1 class="profile-user__name">{{ displayName }}</h1>
          <p class="profile-user__meta">
            <span>{{ username }}</span>
            <span class="profile-user__sep">·</span>
            <span class="num">{{ maskedPhone }}</span>
          </p>
          <div class="profile-user__pills">
            <span class="profile-pill"><van-icon name="user-o" /> {{ roleText }}</span>
            <span class="profile-pill profile-pill--ghost">CUSTOMER</span>
          </div>
        </div>
      </div>
    </header>

    <main class="profile-content page-x">
      <!-- 快捷入口 -->
      <nav class="profile-grid wg-card" aria-label="个人中心快捷入口">
        <router-link to="/orders" class="profile-tile">
          <span class="profile-tile__icon profile-tile__icon--teal"><van-icon name="orders-o" /></span>
          <span class="profile-tile__text">
            <strong>我的订单</strong>
            <small>订单与配送追踪</small>
          </span>
          <van-icon name="arrow" class="profile-tile__arrow" />
        </router-link>

        <router-link to="/address" class="profile-tile">
          <span class="profile-tile__icon profile-tile__icon--amber"><van-icon name="location-o" /></span>
          <span class="profile-tile__text">
            <strong>收货地址</strong>
            <small>管理常用收货点位</small>
          </span>
          <van-icon name="arrow" class="profile-tile__arrow" />
        </router-link>

        <router-link to="/cart" class="profile-tile">
          <span class="profile-tile__icon profile-tile__icon--orange">
            <van-icon name="shopping-cart-o" />
            <span v-if="cart.totalCount > 0" class="wg-badge profile-tile__badge">{{ cart.totalCount > 99 ? '99+' : cart.totalCount }}</span>
          </span>
          <span class="profile-tile__text">
            <strong>购物车</strong>
            <small>{{ cartTileDesc }}</small>
          </span>
          <van-icon name="arrow" class="profile-tile__arrow" />
        </router-link>

        <router-link to="/merchant-apply" class="profile-tile">
          <span class="profile-tile__icon profile-tile__icon--ink"><van-icon name="shop-o" /></span>
          <span class="profile-tile__text">
            <strong>商家入驻申请</strong>
            <small>{{ applyTileDesc }}</small>
          </span>
          <van-icon name="arrow" class="profile-tile__arrow" />
        </router-link>
      </nav>

      <!-- 模拟说明 -->
      <section class="profile-sim wg-card" aria-label="模拟说明">
        <header class="profile-sim__head">
          <span class="profile-sim__icon"><van-icon name="info-o" /></span>
          <div class="profile-sim__titles">
            <p class="eyebrow">SIMULATION NOTICE</p>
            <h2>模拟说明</h2>
          </div>
          <span class="profile-sim__badge">教学演示</span>
        </header>
        <ul class="profile-sim__list">
          <li>本系统为课程教学演示原型，不提供真实交易、支付或配送服务。</li>
          <li>支付、退款、支付流水与退款编号均为<b>模拟</b>，不会产生真实扣款。</li>
          <li>无人机、机巢、电量、位置、飞行轨迹与预计送达时间均为<b>演示数据</b>；不连接真实无人机，不申请空域，不做真实飞控。</li>
          <li>菜品图片与商家 Logo 为本地占位示意图；菜单、订单、地址与评价数据均来自后端真实接口。</li>
        </ul>
        <div class="profile-sim__foot">
          <span><van-icon name="shield-o" /> 模拟支付</span>
          <span><van-icon name="underway-o" /> 模拟航线</span>
          <span><van-icon name="clock-o" /> 模拟时间</span>
        </div>
      </section>

      <a :href="workspaceEntry" class="wg-btn wg-btn--block profile-logout">进入商家与管理员工作台 →</a>
      <button type="button" class="wg-btn wg-btn--block profile-logout" @click="openAssistant">翼小递 · AI 客服</button>
      <!-- 退出 -->
      <button
        type="button"
        class="wg-btn wg-btn--danger wg-btn--lg wg-btn--block profile-logout"
        :disabled="loggingOut"
        :aria-busy="loggingOut"
        @click="onLogout"
      >
        <van-loading v-if="loggingOut" size="17" color="currentColor" />
        <span>{{ loggingOut ? '正在退出…' : '退出登录' }}</span>
      </button>

      <footer class="profile-foot">
        <p class="profile-foot__brand">翼递WingGo · 点餐平台 v1.1.0</p>
        <p>消费者 H5 · 校园低空外卖教学演示原型</p>
      </footer>
    </main>
  </div>
</template>

<style scoped>
.profile-page {
  background:
    radial-gradient(90% 26% at 50% 0%, rgba(14, 140, 130, 0.08), transparent 72%),
    var(--wg-bg);
}

/* -------- Hero -------- */
.profile-hero {
  position: relative;
  overflow: hidden;
  padding: calc(12px + env(safe-area-inset-top)) 20px 48px;
  border-radius: 0 0 32px 32px;
  background: radial-gradient(120% 135% at 90% -10%, #20ab9d 0%, #0c7c73 46%, #063f3b 100%);
  color: #ffffff;
}

.profile-hero::before {
  content: '';
  position: absolute;
  inset: 0;
  background-image: radial-gradient(rgba(255, 255, 255, 0.13) 1px, transparent 1px);
  background-size: 16px 16px;
  opacity: 0.5;
  mask-image: linear-gradient(110deg, transparent 35%, #000 100%);
  -webkit-mask-image: linear-gradient(110deg, transparent 35%, #000 100%);
  pointer-events: none;
}

.profile-hero__ring {
  position: absolute;
  border-radius: 50%;
  pointer-events: none;
}

.profile-hero__ring--a {
  top: -110px;
  right: -70px;
  width: 250px;
  height: 250px;
  border: 1px solid rgba(255, 255, 255, 0.15);
}

.profile-hero__ring--b {
  bottom: -190px;
  left: -100px;
  width: 300px;
  height: 300px;
  border: 1px dashed rgba(255, 255, 255, 0.14);
}

.profile-hero__top {
  position: relative;
  z-index: 2;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}

.profile-brand {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.profile-brand__name {
  font-size: 16px;
  font-weight: 800;
  letter-spacing: 0.01em;
  line-height: 1.2;
}

.profile-brand__name small {
  margin-left: 2px;
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.12em;
  opacity: 0.68;
  text-transform: uppercase;
}

.profile-hero__portal {
  display: inline-flex;
  align-items: center;
  height: 26px;
  padding: 0 9px;
  border: 1px solid rgba(255, 255, 255, 0.18);
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.12);
  color: rgba(255, 255, 255, 0.86);
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.06em;
}

.profile-user {
  position: relative;
  z-index: 2;
  display: flex;
  align-items: center;
  gap: 13px;
  margin-top: 22px;
}

.profile-avatar {
  display: inline-flex;
  flex: 0 0 64px;
  align-items: center;
  justify-content: center;
  width: 64px;
  height: 64px;
  border: 3px solid rgba(255, 255, 255, 0.55);
  border-radius: 23px;
  background: linear-gradient(145deg, #ffc08f 0%, #ef6422 100%);
  color: #ffffff;
  font-size: 27px;
  font-weight: 800;
  box-shadow: 0 14px 26px -12px rgba(4, 36, 33, 0.55);
}

.profile-user__body {
  flex: 1;
  min-width: 0;
}

.profile-user__hello {
  color: rgba(255, 255, 255, 0.62);
  font-size: 12px;
  line-height: 1.3;
  letter-spacing: 0.04em;
}

.profile-user__name {
  margin-top: 1px;
  color: #ffffff;
  font-size: 23px;
  font-weight: 800;
  letter-spacing: -0.01em;
  line-height: 1.3;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.profile-user__meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px;
  margin-top: 3px;
  color: rgba(255, 255, 255, 0.76);
  font-size: 12px;
  line-height: 1.45;
}

.profile-user__sep {
  opacity: 0.5;
}

.profile-user__pills {
  display: flex;
  flex-wrap: wrap;
  gap: 5px;
  margin-top: 8px;
}

.profile-pill {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  height: 23px;
  padding: 0 8px;
  border-radius: 999px;
  background: #ffd0ac;
  color: #6c3416;
  font-size: 11px;
  font-weight: 700;
  line-height: 1;
}

.profile-pill .van-icon {
  font-size: 12px;
}

.profile-pill--ghost {
  background: rgba(255, 255, 255, 0.13);
  color: rgba(255, 255, 255, 0.72);
  letter-spacing: 0.08em;
  font-size: 8.5px;
}

/* -------- 内容 -------- */
.profile-content {
  position: relative;
  z-index: 3;
  display: flex;
  flex-direction: column;
  gap: 11px;
  margin-top: -26px;
}

.profile-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
  padding: 10px;
  border-radius: 24px;
  background: #ffffff;
}

.profile-tile {
  position: relative;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 7px;
  padding: 11px;
  border: 1px solid rgba(16, 73, 67, 0.05);
  border-radius: 17px;
  background: linear-gradient(150deg, #f8fbfa 0%, #ffffff 100%);
  transition:
    transform 0.16s ease,
    background-color 0.2s ease;
}

.profile-tile:active {
  transform: scale(0.97);
  background: var(--wg-primary-mist);
}

.profile-tile__icon {
  position: relative;
  display: inline-flex;
  flex: 0 0 36px;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  border-radius: 12px;
  font-size: 18px;
}

.profile-tile__icon--teal {
  background: var(--wg-primary-soft);
  color: var(--wg-primary-strong);
}

.profile-tile__icon--amber {
  background: var(--wg-amber-soft);
  color: #a56c1c;
}

.profile-tile__icon--orange {
  background: var(--wg-accent-soft);
  color: var(--wg-accent-strong);
}

.profile-tile__icon--ink {
  background: #edf2f1;
  color: var(--wg-ink);
}

.profile-tile__badge {
  top: -6px;
  right: -6px;
  min-width: 18px;
  height: 18px;
  font-size: 11px;
}

.profile-tile__text {
  display: flex;
  flex: 1;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.profile-tile__text strong {
  color: var(--wg-ink);
  font-size: 14px;
  font-weight: 750;
  line-height: 1.35;
  white-space: nowrap;
}

.profile-tile__text small {
  color: var(--wg-muted);
  font-size: 12px;
  line-height: 1.5;
  overflow-wrap: anywhere;
}

.profile-tile__arrow {
  position: absolute;
  top: 23px;
  right: 12px;
  color: var(--wg-faint);
  font-size: 12px;
}

/* -------- 模拟说明 -------- */
.profile-sim {
  padding: 15px;
  border-radius: 22px;
}

.profile-sim__head {
  display: flex;
  align-items: center;
  gap: 8px;
}

.profile-sim__icon {
  display: inline-flex;
  flex: 0 0 38px;
  align-items: center;
  justify-content: center;
  width: 38px;
  height: 38px;
  border-radius: 13px;
  background: var(--wg-primary-soft);
  color: var(--wg-primary-strong);
  font-size: 19px;
}

.profile-sim__titles {
  flex: 1;
  min-width: 0;
}

.profile-sim__titles h2 {
  margin-top: 1px;
  color: var(--wg-ink);
  font-size: 16px;
  font-weight: 800;
  line-height: 1.3;
}

.profile-sim__badge {
  flex: 0 0 auto;
  padding: 3px 8px;
  border-radius: 999px;
  background: var(--wg-amber-soft);
  color: #96610f;
  font-size: 11px;
  font-weight: 700;
  line-height: 1.5;
}

.profile-sim__list {
  display: flex;
  flex-direction: column;
  gap: 7px;
  margin-top: 12px;
  padding-top: 11px;
  border-top: 1px dashed var(--wg-line);
}

.profile-sim__list li {
  position: relative;
  padding-left: 12px;
  color: var(--wg-text);
  font-size: 13px;
  line-height: 1.65;
}

.profile-sim__list li::before {
  content: '';
  position: absolute;
  top: 8px;
  left: 1px;
  width: 4px;
  height: 4px;
  border-radius: 50%;
  background: var(--wg-primary-bright);
}

.profile-sim__list b {
  color: var(--wg-ink);
  font-weight: 700;
}

.profile-sim__foot {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 12px;
  padding-top: 10px;
  border-top: 1px dashed var(--wg-line);
}

.profile-sim__foot span {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  height: 25px;
  padding: 0 8px;
  border-radius: 999px;
  background: #f7faf9;
  color: var(--wg-muted);
  font-size: 11px;
  font-weight: 550;
  line-height: 1;
}

.profile-sim__foot .van-icon {
  color: var(--wg-primary);
  font-size: 12px;
}

/* -------- 退出 / 页脚 -------- */
.profile-logout {
  min-height: 52px;
  margin-top: 2px;
  border-radius: 17px;
  font-size: 14.5px;
}

.profile-foot {
  padding: 9px 0 4px;
  color: var(--wg-faint);
  font-size: 12px;
  line-height: 1.7;
  text-align: center;
}

.profile-foot__brand {
  color: var(--wg-muted);
  font-weight: 600;
  letter-spacing: 0.02em;
}
</style>
