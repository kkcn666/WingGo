<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showToast } from 'vant'
import { publicApi } from '@/api/public'
import { getErrorMessage } from '@/api/http'
import DroneGlyph from '@/components/DroneGlyph.vue'
import EmptyState from '@/components/EmptyState.vue'
import PageHeader from '@/components/PageHeader.vue'
import PriceText from '@/components/PriceText.vue'
import QuantityStepper from '@/components/QuantityStepper.vue'
import SafeImage from '@/components/SafeImage.vue'
import { addDishToCart } from '@/composables/useCartActions'
import { useCartStore } from '@/stores/cart'
import type { DishVO } from '@/types/api'
import { formatMoney, formatSales, formatWeight } from '@/utils/format'

const route = useRoute()
const router = useRouter()
const cart = useCartStore()

const dish = ref<DishVO | null>(null)
const loading = ref(true)
const error = ref('')
const quantity = ref(1)
const adding = ref(false)

let loadSeq = 0

const dishId = computed(() => Number(route.params.id))
const sellable = computed(
  () => Boolean(dish.value && dish.value.status === 'ON_SALE' && dish.value.auditStatus === 'APPROVED'),
)
const totalPrice = computed(() => Number(dish.value?.price ?? 0) * quantity.value)
const cartBadge = computed(() => (cart.totalCount > 99 ? '99+' : String(cart.totalCount)))

async function loadDish(): Promise<void> {
  const seq = ++loadSeq
  loading.value = true
  error.value = ''
  quantity.value = 1

  if (!Number.isInteger(dishId.value) || dishId.value <= 0) {
    dish.value = null
    error.value = '菜品编号无效'
    loading.value = false
    return
  }

  try {
    const result = await publicApi.getDish(dishId.value)
    if (seq !== loadSeq) return
    dish.value = result
  } catch (err) {
    if (seq !== loadSeq) return
    dish.value = null
    error.value = getErrorMessage(err, '菜品不存在或已下架')
  } finally {
    if (seq === loadSeq) loading.value = false
  }
}

watch(
  dishId,
  () => {
    void loadDish()
  },
  { immediate: true },
)

async function onAdd(): Promise<void> {
  if (!dish.value || adding.value) return
  if (!sellable.value) {
    showToast('该菜品当前不可售')
    return
  }
  adding.value = true
  try {
    const ok = await addDishToCart(dish.value, quantity.value)
    if (ok) quantity.value = 1
  } finally {
    adding.value = false
  }
}

function goCart(): void {
  void router.push('/cart')
}

function goHome(): void {
  void router.replace('/home')
}
</script>

<template>
  <div class="dish-page page--bar">
    <PageHeader title="菜品详情" back fallback="/home">
      <template #right>
        <button type="button" class="icon-btn icon-btn--surface dish-cart-btn" aria-label="打开购物车" @click="goCart">
          <van-icon name="shopping-cart-o" />
          <span v-if="cart.totalCount > 0" class="wg-badge">{{ cartBadge }}</span>
        </button>
      </template>
    </PageHeader>

    <!-- 加载骨架 -->
    <div v-if="loading" class="dish-skeleton page-x" aria-hidden="true">
      <div class="sk dish-skeleton__hero"></div>
      <div class="sk dish-skeleton__line" style="width: 42%; height: 14px; margin-top: 22px"></div>
      <div class="sk dish-skeleton__line" style="width: 76%; height: 28px; margin-top: 12px"></div>
      <div class="sk dish-skeleton__line" style="width: 100%; height: 13px; margin-top: 14px"></div>
      <div class="sk dish-skeleton__line" style="width: 88%; height: 13px; margin-top: 8px"></div>
      <div class="sk dish-skeleton__card"></div>
      <div class="sk dish-skeleton__card" style="height: 84px"></div>
    </div>

    <!-- 加载失败 / 不可售 -->
    <EmptyState
      v-else-if="error || !dish"
      class="page-x"
      tone="error"
      icon="shop-o"
      title="菜品不存在或已下架"
      :description="error || '该菜品暂时无法购买，去看看其他好味吧。'"
    >
      <button type="button" class="wg-btn wg-btn--primary" @click="goHome">返回首页</button>
      <button type="button" class="wg-btn wg-btn--ghost" @click="loadDish">
        <van-icon name="replay" /> 重新加载
      </button>
    </EmptyState>

    <template v-else>
      <!-- 大图 -->
      <div class="dish-hero page-x">
        <div class="dish-hero__frame">
          <SafeImage :src="dish.imageUrl" :alt="dish.name" eager />
          <div class="dish-hero__shade" aria-hidden="true"></div>
          <div class="dish-hero__badges">
            <span v-if="dish.categoryName" class="dish-hero__chip">{{ dish.categoryName }}</span>
            <span v-if="sellable" class="dish-hero__chip dish-hero__chip--warm">
              <i class="live-dot live-dot--teal" aria-hidden="true"></i> 现做可售
            </span>
            <span v-else class="dish-hero__chip dish-hero__chip--off">暂时售罄</span>
          </div>
          <span class="dish-hero__mark" aria-hidden="true">WINGGO · 校园好味</span>
        </div>
      </div>

      <main class="dish-content page-x">
        <!-- 主信息 -->
        <section class="dish-main" aria-label="菜品信息">
          <p class="dish-shop">
            <span class="dish-shop__icon"><van-icon name="shop-o" /></span>
            <span class="dish-shop__name">{{ dish.merchantName }}</span>
            <span class="dish-shop__cat">{{ dish.categoryName }}</span>
          </p>

          <h1 class="dish-title">{{ dish.name }}</h1>
          <p class="dish-desc">{{ dish.description || '新鲜现做，等待你来品尝。' }}</p>

          <div class="dish-tags">
            <span><van-icon name="clock-o" /> 现做现送</span>
            <span><van-icon name="underway-o" /> 无人机配送（模拟）</span>
            <span><van-icon name="fire-o" /> 已售 {{ formatSales(dish.salesCount) }}</span>
          </div>

          <div class="dish-price-row">
            <PriceText :value="dish.price" size="xl" />
            <span class="dish-price-row__unit">/ 份 · 约 {{ formatWeight(dish.weightGrams) }}</span>
          </div>
        </section>

        <p v-if="!sellable" class="notice-strip dish-off-notice">
          <van-icon name="warning-o" />
          <span>该菜品当前不可售（已下架或未通过审核），暂不能加入购物车。</span>
        </p>

        <!-- 配送说明 -->
        <section class="dish-delivery wg-card" aria-label="配送方式">
          <span class="dish-delivery__icon"><DroneGlyph :size="34" /></span>
          <div class="dish-delivery__body">
            <h3>无人机配送（模拟）</h3>
            <p>下单后由平台调度无人机送达校园收货点，配送费 ¥0.00；飞行轨迹与时间均为教学演示。</p>
          </div>
          <span class="dish-delivery__tag">模拟</span>
        </section>

        <!-- 数量 -->
        <section class="dish-buy">
          <div class="dish-buy__label">
            <h3>购买数量</h3>
            <p>每单最多 99 份，加入后可在购物车调整</p>
          </div>
          <QuantityStepper v-model="quantity" :min="1" :max="99" label="购买数量" />
        </section>

        <p class="dish-note">
          <van-icon name="info-o" />
          <span>菜品图片为本地占位示意图；价格与库存状态来自公开菜单接口，最终金额以结算时服务端核算为准。</span>
        </p>
      </main>

      <!-- 吸底加购栏 -->
      <div class="dish-bar">
        <button type="button" class="dish-bar__cart" :aria-label="`打开购物车，共 ${cart.totalCount} 件`" @click="goCart">
          <span class="dish-bar__cart-icon">
            <van-icon name="shopping-cart-o" />
            <span v-if="cart.totalCount > 0" class="wg-badge">{{ cartBadge }}</span>
          </span>
          <span class="dish-bar__cart-text">
            <small>购物车</small>
            <strong class="num">{{ cart.totalCount }} 件</strong>
          </span>
        </button>

        <button
          type="button"
          class="wg-btn wg-btn--accent dish-bar__cta"
          :disabled="!sellable || adding"
          :aria-busy="adding"
          @click="onAdd"
        >
          <van-loading v-if="adding" size="16" color="currentColor" />
          <template v-if="sellable">
            <span>{{ adding ? '加入中…' : '加入购物车' }}</span>
            <span class="dish-bar__price num">{{ formatMoney(totalPrice) }}</span>
          </template>
          <span v-else>暂时售罄</span>
        </button>
      </div>
    </template>
  </div>
</template>

<style scoped>
.dish-page {
  background:
    radial-gradient(90% 34% at 50% 0%, rgba(14, 140, 130, 0.08), transparent 70%),
    var(--wg-bg);
}

.dish-cart-btn {
  position: relative;
}

/* -------- 骨架 -------- */
.dish-skeleton {
  padding-top: 4px;
}

.dish-skeleton__hero {
  aspect-ratio: 640 / 420;
  height: auto;
  border-radius: 26px;
}

.dish-skeleton__line {
  display: block;
}

.dish-skeleton__card {
  height: 92px;
  margin-top: 18px;
  border-radius: 20px;
}

/* -------- 大图 -------- */
.dish-hero {
  padding-top: 2px;
}

.dish-hero__frame {
  position: relative;
  aspect-ratio: 640 / 420;
  overflow: hidden;
  border-radius: 26px;
  background: var(--wg-primary-mist);
  box-shadow: 0 24px 38px -26px rgba(5, 58, 53, 0.55);
}

.dish-hero__shade {
  position: absolute;
  inset: 0;
  background:
    linear-gradient(180deg, rgba(4, 36, 33, 0.12) 0%, transparent 28%),
    linear-gradient(0deg, rgba(4, 36, 33, 0.32) 0%, transparent 36%);
  pointer-events: none;
}

.dish-hero__badges {
  position: absolute;
  top: 12px;
  left: 12px;
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.dish-hero__chip {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 28px;
  padding: 0 10px;
  border: 1px solid rgba(255, 255, 255, 0.36);
  border-radius: 999px;
  background: rgba(8, 42, 38, 0.46);
  color: #ffffff;
  font-size: 10.5px;
  font-weight: 650;
  line-height: 1;
  -webkit-backdrop-filter: blur(8px);
  backdrop-filter: blur(8px);
}

.dish-hero__chip--warm {
  background: rgba(255, 255, 255, 0.9);
  color: var(--wg-primary-strong);
  border-color: rgba(255, 255, 255, 0.9);
}

.dish-hero__chip--off {
  background: rgba(255, 255, 255, 0.9);
  color: #9b6415;
  border-color: rgba(255, 255, 255, 0.9);
}

.dish-hero__mark {
  position: absolute;
  right: 15px;
  bottom: 13px;
  color: rgba(255, 255, 255, 0.78);
  font-size: 9px;
  font-weight: 600;
  letter-spacing: 0.16em;
}

/* -------- 主体 -------- */
.dish-content {
  padding-top: 20px;
}

.dish-shop {
  display: flex;
  align-items: center;
  gap: 6px;
  color: var(--wg-muted);
  font-size: 12px;
  line-height: 1.4;
}

.dish-shop__icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  border-radius: 8px;
  background: var(--wg-primary-soft);
  color: var(--wg-primary-strong);
  font-size: 12px;
}

.dish-shop__name {
  color: var(--wg-text);
  font-weight: 650;
}

.dish-shop__cat {
  margin-left: 2px;
  padding: 1px 7px;
  border-radius: 999px;
  background: #ffffff;
  border: 1px solid var(--wg-line);
  color: var(--wg-muted);
  font-size: 10px;
  line-height: 1.6;
}

.dish-title {
  margin-top: 10px;
  color: var(--wg-ink);
  font-size: 24px;
  font-weight: 800;
  letter-spacing: -0.02em;
  line-height: 1.3;
  word-break: break-word;
}

.dish-desc {
  margin-top: 8px;
  color: var(--wg-muted);
  font-size: 13px;
  line-height: 1.75;
  word-break: break-word;
}

.dish-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 12px;
  margin-top: 11px;
  color: var(--wg-muted);
  font-size: 10.5px;
  line-height: 1.5;
}

.dish-tags span {
  display: inline-flex;
  align-items: center;
  gap: 3px;
}

.dish-tags .van-icon {
  color: var(--wg-primary);
  font-size: 12px;
}

.dish-price-row {
  display: flex;
  align-items: baseline;
  gap: 7px;
  margin-top: 13px;
}

.dish-price-row__unit {
  color: var(--wg-faint);
  font-size: 11px;
}

.dish-off-notice {
  margin-top: 14px;
}

.dish-delivery {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 18px;
  padding: 12px;
  border-radius: 19px;
  background: linear-gradient(140deg, #f7fcfa 0%, #ffffff 70%);
}

.dish-delivery__icon {
  display: inline-flex;
  flex: 0 0 46px;
  align-items: center;
  justify-content: center;
  width: 46px;
  height: 46px;
  border-radius: 15px;
  background: var(--wg-primary-soft);
  color: var(--wg-primary-strong);
}

.dish-delivery__body {
  flex: 1;
  min-width: 0;
}

.dish-delivery__body h3 {
  color: var(--wg-ink);
  font-size: 13px;
  font-weight: 750;
  line-height: 1.4;
}

.dish-delivery__body p {
  margin-top: 2px;
  color: var(--wg-muted);
  font-size: 11px;
  line-height: 1.55;
}

.dish-delivery__tag {
  flex: 0 0 auto;
  align-self: flex-start;
  padding: 2px 6px;
  border-radius: 6px;
  background: var(--wg-amber-soft);
  color: #96610f;
  font-size: 9px;
  font-weight: 700;
  line-height: 1.5;
}

.dish-buy {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-top: 14px;
  padding: 13px 14px;
  border: 1px solid var(--wg-line);
  border-radius: 19px;
  background: #ffffff;
}

.dish-buy__label h3 {
  color: var(--wg-ink);
  font-size: 13.5px;
  font-weight: 750;
  line-height: 1.4;
}

.dish-buy__label p {
  margin-top: 2px;
  color: var(--wg-muted);
  font-size: 10.5px;
  line-height: 1.45;
}

.dish-note {
  display: flex;
  align-items: flex-start;
  gap: 5px;
  margin-top: 14px;
  color: var(--wg-faint);
  font-size: 10.5px;
  line-height: 1.6;
}

.dish-note .van-icon {
  flex: 0 0 auto;
  margin-top: 2px;
  font-size: 12px;
}

/* -------- 吸底栏 -------- */
.dish-bar {
  position: fixed;
  bottom: 0;
  left: 50%;
  z-index: 80;
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  max-width: var(--wg-app-max);
  padding: 10px 16px calc(10px + env(safe-area-inset-bottom));
  border-top: 1px solid rgba(16, 73, 67, 0.08);
  background: rgba(255, 255, 255, 0.96);
  box-shadow: 0 -14px 30px -24px rgba(5, 54, 50, 0.4);
  -webkit-backdrop-filter: blur(16px);
  backdrop-filter: blur(16px);
  transform: translateX(-50%);
}

.dish-bar__cart {
  display: flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 8px;
  min-height: 48px;
  padding: 0 4px;
}

.dish-bar__cart-icon {
  position: relative;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 46px;
  height: 46px;
  border-radius: 15px;
  background: var(--wg-primary-soft);
  color: var(--wg-primary-strong);
  font-size: 22px;
}

.dish-bar__cart-text {
  display: flex;
  flex-direction: column;
  gap: 1px;
  line-height: 1.25;
  text-align: left;
}

.dish-bar__cart-text small {
  color: var(--wg-muted);
  font-size: 9.5px;
}

.dish-bar__cart-text strong {
  color: var(--wg-ink);
  font-size: 12.5px;
  font-weight: 700;
}

.dish-bar__cta {
  flex: 1;
  min-height: 52px;
  padding: 0 12px;
  border-radius: 17px;
  font-size: 14.5px;
  gap: 6px;
}

.dish-bar__price {
  font-size: 13px;
  font-weight: 700;
  opacity: 0.92;
}
</style>
