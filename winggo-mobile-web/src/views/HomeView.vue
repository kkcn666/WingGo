<script setup lang="ts">
import { computed, onActivated, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { showFailToast, showToast } from 'vant'
import { publicApi } from '@/api/public'
import { getErrorMessage } from '@/api/http'
import BrandMark from '@/components/BrandMark.vue'
import DishCard from '@/components/DishCard.vue'
import EmptyState from '@/components/EmptyState.vue'
import HeroDroneArt from '@/components/HeroDroneArt.vue'
import SafeImage from '@/components/SafeImage.vue'
import { addDishToCart } from '@/composables/useCartActions'
import { useAuthStore } from '@/stores/auth'
import { useCartStore } from '@/stores/cart'
import type { DishVO, MerchantVO, PublicMenuVO } from '@/types/api'
import { formatRating, initialOf } from '@/utils/format'

defineOptions({ name: 'HomeView' })

const ALL_CATEGORY = '全部'
const STALE_MS = 30_000

const router = useRouter()
const auth = useAuthStore()
const cart = useCartStore()

const loading = ref(true)
const refreshing = ref(false)
const error = ref('')
const merchants = ref<MerchantVO[]>([])
const menus = ref<Record<number, PublicMenuVO>>({})
const failedMerchants = ref<string[]>([])

const keyword = ref('')
const activeMerchantId = ref<number | 'all'>('all')
const activeCategory = ref(ALL_CATEGORY)

let loadSeq = 0
let loadedAt: number | null = null

const avatarInitial = computed(() => initialOf(auth.user?.nickname || auth.user?.username))
const cartBadge = computed(() => (cart.totalCount > 99 ? '99+' : String(cart.totalCount)))

const selectedMerchant = computed<MerchantVO | null>(() =>
  activeMerchantId.value === 'all' ? null : (merchants.value.find((item) => item.id === activeMerchantId.value) ?? null),
)

const allDishes = computed<DishVO[]>(() =>
  merchants.value.flatMap((merchant) =>
    (menus.value[merchant.id]?.dishes ?? []).map((dish) => ({
      ...dish,
      merchantName: dish.merchantName || merchant.shopName,
    })),
  ),
)

const categories = computed<string[]>(() => {
  const names: string[] = []
  const seen = new Set<string>()
  const push = (name: string): void => {
    const value = (name || '').trim()
    if (!value || seen.has(value)) return
    seen.add(value)
    names.push(value)
  }
  if (activeMerchantId.value === 'all') {
    for (const merchant of merchants.value) {
      for (const category of menus.value[merchant.id]?.categories ?? []) push(category.name)
    }
  } else {
    for (const category of menus.value[activeMerchantId.value]?.categories ?? []) push(category.name)
  }
  return [ALL_CATEGORY, ...names]
})

const trimmedKeyword = computed(() => keyword.value.trim())

const filteredDishes = computed<DishVO[]>(() => {
  const kw = trimmedKeyword.value.toLowerCase()
  return allDishes.value.filter((dish) => {
    if (activeMerchantId.value !== 'all' && dish.merchantId !== activeMerchantId.value) return false
    if (activeCategory.value !== ALL_CATEGORY && dish.categoryName !== activeCategory.value) return false
    if (!kw) return true
    return [dish.name, dish.description, dish.categoryName, dish.merchantName].some((field) =>
      String(field ?? '').toLowerCase().includes(kw),
    )
  })
})

const hasFilter = computed(
  () => trimmedKeyword.value !== '' || activeCategory.value !== ALL_CATEGORY || activeMerchantId.value !== 'all',
)

const emptyTitle = computed(() => {
  if (trimmedKeyword.value) return `没有找到「${trimmedKeyword.value}」`
  if (activeCategory.value !== ALL_CATEGORY) return `「${activeCategory.value}」暂时没有可售菜品`
  return '这家店暂时没有可售菜品'
})

const emptyDescription = computed(() => {
  if (trimmedKeyword.value) return '换个关键词试试，或者切换商家 / 分类再看看。'
  return '商家可能正在备餐或调整菜单，稍后再来看看。'
})

const refreshNotice = computed(() => {
  if (failedMerchants.value.length === 0) return ''
  return `部分商家菜单加载失败：${failedMerchants.value.join('、')}`
})

watch(categories, (list) => {
  if (!list.includes(activeCategory.value)) activeCategory.value = ALL_CATEGORY
})

async function loadHome(options: { silent?: boolean } = {}): Promise<void> {
  const seq = ++loadSeq
  if (!options.silent) {
    loading.value = true
    error.value = ''
  }
  try {
    const list = await publicApi.getMerchants()
    const settled = await Promise.allSettled(
      list.map(async (merchant) => ({ id: merchant.id, menu: await publicApi.getMenu(merchant.id) })),
    )
    if (seq !== loadSeq) return

    const nextMenus: Record<number, PublicMenuVO> = {}
    const failed: string[] = []
    let firstError: unknown = null
    settled.forEach((result, index) => {
      if (result.status === 'fulfilled') {
        const { id, menu } = result.value
        nextMenus[id] = { ...menu, merchant: menu.merchant ?? list[index] }
      } else {
        failed.push(list[index].shopName)
        if (firstError === null) firstError = result.reason
      }
    })

    if (list.length > 0 && Object.keys(nextMenus).length === 0) {
      throw firstError ?? new Error('菜单加载失败，请稍后重试')
    }

    merchants.value = list.map((merchant) => nextMenus[merchant.id]?.merchant ?? merchant)
    menus.value = nextMenus
    failedMerchants.value = failed
    loadedAt = Date.now()

    if (activeMerchantId.value !== 'all' && !list.some((item) => item.id === activeMerchantId.value)) {
      activeMerchantId.value = 'all'
    }
    if (failed.length > 0) {
      showToast({ message: refreshNotice.value, position: 'bottom' })
    }
  } catch (err) {
    if (seq !== loadSeq) return
    if (options.silent && merchants.value.length > 0) {
      showFailToast(getErrorMessage(err, '刷新失败，请稍后重试'))
    } else {
      error.value = getErrorMessage(err, '菜单加载失败，请稍后重试')
    }
  } finally {
    if (seq === loadSeq) {
      loading.value = false
      refreshing.value = false
    }
  }
}

async function onRefresh(): Promise<void> {
  await loadHome({ silent: true })
  refreshing.value = false
}

function selectMerchant(id: number | 'all'): void {
  if (activeMerchantId.value === id) return
  activeMerchantId.value = id
  activeCategory.value = ALL_CATEGORY
}

function selectCategory(name: string): void {
  activeCategory.value = name
}

function resetFilters(): void {
  keyword.value = ''
  activeCategory.value = ALL_CATEGORY
  activeMerchantId.value = 'all'
}

function onAddDish(dish: DishVO): void {
  void addDishToCart(dish, 1)
}

function goCart(): void {
  void router.push('/cart')
}

function goAccount(): void {
  if (auth.isLoggedIn) {
    void router.push('/profile')
  } else {
    void router.push({ path: '/login', query: { redirect: '/home' } })
  }
}

onMounted(() => {
  void loadHome()
})

onActivated(() => {
  if (loadedAt && Date.now() - loadedAt > STALE_MS && !loading.value) {
    void loadHome({ silent: true })
  }
})
</script>

<template>
  <div class="page page--tab home">
    <!-- 顶部品牌栏 -->
    <header class="home-top page-x">
      <div class="home-brand">
        <BrandMark :size="38" />
        <span class="home-brand__text">
          <span class="home-brand__name">翼递 <small>WingGo</small></span>
          <span class="home-brand__sub">校园低空外卖 · 无人机直达</span>
        </span>
      </div>
      <button
        v-if="auth.isLoggedIn"
        type="button"
        class="home-avatar"
        :aria-label="`个人中心：${auth.displayName}`"
        @click="goAccount"
      >
        <span class="home-avatar__face">{{ avatarInitial }}</span>
      </button>
      <button v-else type="button" class="home-login" @click="goAccount">
        登录 <van-icon name="arrow" />
      </button>
    </header>

    <!-- 英雄区 -->
    <section class="hero" aria-labelledby="home-hero-title">
      <span class="hero__ring hero__ring--a" aria-hidden="true"></span>
      <span class="hero__ring hero__ring--b" aria-hidden="true"></span>
      <div class="hero__copy">
        <p class="hero__kicker"><i class="live-dot" aria-hidden="true"></i> 校园低空外卖 · 教学演示</p>
        <h1 id="home-hero-title" class="hero__title">热乎的，<br /><span>从天上到楼下。</span></h1>
        <p class="hero__sub">现点现做，无人机送到楼下。</p>
      </div>
      <div class="hero__art">
        <HeroDroneArt />
      </div>
    </section>

    <!-- 搜索 -->
    <form class="home-search page-x" role="search" @submit.prevent>
      <div class="search-box">
        <van-icon name="search" class="search-box__icon" />
        <input
          v-model="keyword"
          type="search"
          enterkeyhint="search"
          placeholder="搜索菜品、商家或分类"
          aria-label="搜索菜品、商家或分类"
          autocomplete="off"
        />
        <button
          v-if="keyword"
          type="button"
          class="search-box__clear"
          aria-label="清空搜索关键词"
          @click="keyword = ''"
        >
          <van-icon name="clear" />
        </button>
      </div>
    </form>

    <van-pull-refresh v-model="refreshing" class="home-refresh" success-text="菜单已更新" @refresh="onRefresh">
      <!-- 加载骨架 -->
      <div v-if="loading" class="home-skeleton page-x" aria-hidden="true">
        <div class="home-skeleton__pills">
          <div class="sk home-skeleton__pill"></div>
          <div class="sk home-skeleton__pill"></div>
        </div>
        <div class="sk home-skeleton__shop"></div>
        <div class="home-skeleton__cats">
          <div class="sk home-skeleton__cat"></div>
          <div class="sk home-skeleton__cat"></div>
          <div class="sk home-skeleton__cat"></div>
        </div>
        <div v-for="n in 3" :key="n" class="home-skeleton__card">
          <div class="sk home-skeleton__img"></div>
          <div class="home-skeleton__lines">
            <div class="sk" style="height: 18px; width: 68%"></div>
            <div class="sk" style="height: 12px; width: 92%"></div>
            <div class="sk" style="height: 12px; width: 56%"></div>
            <div class="sk" style="height: 24px; width: 38%; margin-top: 4px"></div>
          </div>
        </div>
      </div>

      <!-- 首次加载失败 -->
      <EmptyState
        v-else-if="error"
        class="page-x"
        tone="error"
        icon="warning-o"
        title="菜单加载失败"
        :description="error"
      >
        <button type="button" class="wg-btn wg-btn--primary" @click="loadHome()">
          <van-icon name="replay" /> 重新加载
        </button>
      </EmptyState>

      <!-- 暂无商家 -->
      <EmptyState
        v-else-if="merchants.length === 0"
        class="page-x"
        icon="shop-o"
        title="暂无营业商家"
        description="已通过审核的商家与可售菜品会出现在这里。可以下拉刷新，或稍后再来看看。"
      >
        <button type="button" class="wg-btn wg-btn--primary" @click="loadHome()">
          <van-icon name="replay" /> 刷新菜单
        </button>
      </EmptyState>

      <template v-else>
        <!-- 商家切换 -->
        <section class="home-section" aria-label="选择商家">
          <div class="home-section__head page-x">
            <h2 class="section-title">选择商家</h2>
            <span class="section-note">{{ merchants.length }} 家已通过审核</span>
          </div>
          <div class="merchant-scroll">
            <button
              type="button"
              class="merchant-pill"
              :class="{ 'is-active': activeMerchantId === 'all' }"
              role="tab"
              :aria-selected="activeMerchantId === 'all'"
              @click="selectMerchant('all')"
            >
              <span class="merchant-pill__logo merchant-pill__logo--all"><van-icon name="apps-o" /></span>
              <span class="merchant-pill__text">
                <strong>全部商家</strong>
                <small>一次逛完 {{ merchants.length }} 家好味</small>
              </span>
            </button>
            <button
              v-for="merchant in merchants"
              :key="merchant.id"
              type="button"
              class="merchant-pill"
              :class="{ 'is-active': activeMerchantId === merchant.id }"
              role="tab"
              :aria-selected="activeMerchantId === merchant.id"
              @click="selectMerchant(merchant.id)"
            >
              <SafeImage class="merchant-pill__logo" :src="merchant.logoUrl" :alt="merchant.shopName" />
              <span class="merchant-pill__text">
                <strong class="ellipsis">{{ merchant.shopName }}</strong>
                <small>★ {{ formatRating(merchant.rating) }} · {{ merchant.reviewCount }} 条评价</small>
              </span>
            </button>
          </div>

          <!-- 已选商家信息条 -->
          <div v-if="selectedMerchant" class="shop-strip wg-card page-x">
            <div class="shop-strip__inner">
              <SafeImage class="shop-strip__logo" :src="selectedMerchant.logoUrl" :alt="selectedMerchant.shopName" />
              <div class="shop-strip__body">
                <div class="shop-strip__title">
                  <h3 class="ellipsis">{{ selectedMerchant.shopName }}</h3>
                  <span class="shop-strip__rating"><van-icon name="star" /> {{ formatRating(selectedMerchant.rating) }}</span>
                </div>
                <p class="shop-strip__desc clamp-2">{{ selectedMerchant.description || '欢迎光临，现做现送。' }}</p>
                <div class="shop-strip__meta">
                  <span><van-icon name="clock-o" /> {{ selectedMerchant.businessHours || '营业时间以店内为准' }}</span>
                  <span class="ellipsis"><van-icon name="location-o" /> {{ selectedMerchant.addressDetail }}</span>
                </div>
              </div>
            </div>
          </div>

          <p v-if="refreshNotice" class="notice-strip page-x home-notice">
            <van-icon name="warning-o" />
            <span>{{ refreshNotice }}</span>
            <button type="button" class="home-notice__retry" @click="loadHome({ silent: true })">重试</button>
          </p>
        </section>

        <!-- 菜单标题 + 分类 + 菜品 -->
        <section class="home-menu" aria-label="菜单">
          <div class="menu-head page-x">
            <div>
              <p class="eyebrow menu-head__eyebrow">
                {{ trimmedKeyword ? 'SEARCH RESULT' : selectedMerchant ? 'SHOP MENU' : 'TODAY’S MENU' }}
              </p>
              <h2 class="section-title">
                {{ trimmedKeyword ? `搜索「${trimmedKeyword}」` : selectedMerchant ? selectedMerchant.shopName : '全部菜单' }}
              </h2>
            </div>
            <span class="menu-head__count num">{{ filteredDishes.length }} 道可售</span>
          </div>

          <div class="cat-bar">
            <div class="cat-scroll" role="tablist" aria-label="菜品分类">
              <button
                v-for="name in categories"
                :key="name"
                type="button"
                class="cat-chip"
                :class="{ 'is-active': activeCategory === name }"
                role="tab"
                :aria-selected="activeCategory === name"
                @click="selectCategory(name)"
              >
                {{ name }}
              </button>
            </div>
          </div>

          <div v-if="filteredDishes.length > 0" class="dish-list page-x">
            <DishCard
              v-for="(dish, index) in filteredDishes"
              :key="dish.id"
              :dish="dish"
              :show-merchant="activeMerchantId === 'all'"
              :eager="index < 2"
              @add="onAddDish"
            />
          </div>

          <EmptyState
            v-else
            class="page-x"
            :icon="trimmedKeyword ? 'search' : 'shop-o'"
            :title="emptyTitle"
            :description="emptyDescription"
          >
            <button v-if="hasFilter" type="button" class="wg-btn wg-btn--primary" @click="resetFilters">
              清空筛选
            </button>
            <button type="button" class="wg-btn wg-btn--ghost" @click="loadHome({ silent: true })">
              <van-icon name="replay" /> 刷新菜单
            </button>
          </EmptyState>
        </section>

        <footer class="home-foot page-x">
          <p>支付、无人机与轨迹均为教学模拟数据，不涉及真实交易与飞行。</p>
          <p class="home-foot__brand">翼递 WingGo · 校园低空外卖</p>
        </footer>
      </template>
    </van-pull-refresh>

    <!-- 悬浮购物车（角标随 Pinia 购物车实时更新） -->
    <button
      v-if="cart.totalCount > 0"
      type="button"
      class="cart-fab"
      :class="{ 'has-items': cart.totalCount > 0 }"
      :aria-label="`购物车，共 ${cart.totalCount} 件商品`"
      @click="goCart"
    >
      <van-icon name="shopping-cart-o" />
      <span v-if="cart.totalCount > 0" class="wg-badge cart-fab__badge">{{ cartBadge }}</span>
    </button>
  </div>
</template>

<style scoped>
.home {
  overflow: visible;
  background:
    radial-gradient(80% 30% at 50% 0%, rgba(14, 140, 130, 0.07), transparent 70%),
    var(--wg-bg);
}

/* -------- 顶部 -------- */
.home-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding-top: 14px;
  padding-bottom: 12px;
}

.home-brand {
  display: flex;
  align-items: center;
  gap: 9px;
  min-width: 0;
}

.home-brand__text {
  display: flex;
  flex-direction: column;
  line-height: 1.15;
  min-width: 0;
}

.home-brand__name {
  color: var(--wg-ink);
  font-size: 20px;
  font-weight: 720;
  letter-spacing: 0.01em;
}

.home-brand__name small {
  margin-left: 2px;
  color: var(--wg-primary-strong);
  font-size: 11px;
  font-weight: 700;
  letter-spacing: 0.12em;
  text-transform: uppercase;
}

.home-brand__sub {
  margin-top: 3px;
  color: var(--wg-muted);
  font-size: 11px;
  letter-spacing: 0.06em;
}

.home-avatar {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 44px;
  height: 44px;
  padding: 3px;
  border: 1px solid rgba(14, 140, 130, 0.2);
  border-radius: 50%;
  background: #ffffff;
  box-shadow: 0 8px 18px -10px rgba(6, 66, 60, 0.35);
}

.home-avatar__face {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 100%;
  height: 100%;
  border-radius: 50%;
  background: linear-gradient(140deg, #ffb27f 0%, #ef6422 100%);
  color: #ffffff;
  font-size: 16px;
  font-weight: 720;
}

.home-login {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  min-height: 44px;
  padding: 0 14px;
  border-radius: 999px;
  background: #ffffff;
  border: 1px solid var(--wg-line);
  color: var(--wg-ink);
  font-size: 14px;
  font-weight: 650;
  box-shadow: 0 8px 18px -12px rgba(6, 66, 60, 0.35);
}

/* -------- 英雄区 -------- */
.hero {
  position: relative;
  overflow: hidden;
  margin: 0 16px;
  padding: 18px 18px 38px;
  border-radius: 27px;
  background: radial-gradient(115% 130% at 92% -10%, #1ea99c 0%, #0c7c73 45%, #064e49 100%);
  color: #ffffff;
  box-shadow: 0 22px 38px -22px rgba(5, 64, 59, 0.62);
}

.hero::before {
  content: '';
  position: absolute;
  inset: 0;
  background-image: radial-gradient(rgba(255, 255, 255, 0.13) 1px, transparent 1px);
  background-size: 16px 16px;
  opacity: 0.55;
  mask-image: linear-gradient(100deg, transparent 30%, #000 100%);
  -webkit-mask-image: linear-gradient(100deg, transparent 30%, #000 100%);
  pointer-events: none;
}

.hero__ring {
  position: absolute;
  border-radius: 50%;
  pointer-events: none;
}

.hero__ring--a {
  top: -90px;
  right: -60px;
  width: 220px;
  height: 220px;
  border: 1px solid rgba(255, 255, 255, 0.14);
}

.hero__ring--b {
  bottom: -170px;
  left: -90px;
  width: 280px;
  height: 280px;
  border: 1px dashed rgba(255, 255, 255, 0.15);
}

.hero__copy {
  position: relative;
  z-index: 2;
  max-width: 72%;
}

.hero__kicker {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 10px;
  padding: 5px 9px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.13);
  color: #e9fffb;
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.1em;
  line-height: 1.3;
}

.hero__title {
  color: #ffffff;
  font-size: clamp(21px, 7vw, 30px);
  font-weight: 720;
  letter-spacing: -0.02em;
  line-height: 1.28;
}

.hero__title span {
  color: #ffd0ac;
}

.hero__sub {
  max-width: 200px;
  margin-top: 8px;
  color: #dbf6f1;
  font-size: 12px;
  line-height: 1.65;
}

.hero__art {
  position: absolute;
  right: 0;
  bottom: 22px;
  z-index: 1;
  width: min(38%, 148px);
  pointer-events: none;
}

/* -------- 搜索 -------- */
.home-search {
  position: relative;
  z-index: 4;
  margin-top: -24px;
}

.search-box {
  display: flex;
  align-items: center;
  gap: 8px;
  height: 52px;
  padding: 0 4px 0 15px;
  border: 1px solid rgba(255, 255, 255, 0.9);
  border-radius: 18px;
  background: #ffffff;
  box-shadow:
    0 18px 34px -20px rgba(5, 58, 53, 0.42),
    0 2px 8px rgba(5, 58, 53, 0.04);
}

.search-box:focus-within {
  box-shadow:
    0 0 0 3px rgba(14, 140, 130, 0.13),
    0 18px 34px -20px rgba(5, 58, 53, 0.42);
}

.search-box__icon {
  flex: 0 0 auto;
  color: var(--wg-primary);
  font-size: 18px;
}

.search-box input {
  flex: 1;
  min-width: 0;
  height: 100%;
  border: 0;
  outline: 0;
  background: transparent;
  color: var(--wg-ink);
  font-size: 14.5px;
  appearance: none;
  -webkit-appearance: none;
}

.search-box input::placeholder {
  color: var(--wg-faint);
  font-size: 13px;
}

.search-box__clear {
  display: inline-flex;
  flex: 0 0 44px;
  align-items: center;
  justify-content: center;
  width: 44px;
  height: 44px;
  border-radius: 14px;
  color: var(--wg-faint);
  font-size: 16px;
}

.search-box__clear:active {
  background: var(--wg-primary-mist);
}

.home-refresh {
  min-height: 40vh;
}

/* -------- 商家 -------- */
.home-section {
  margin-top: 18px;
}

.home-section__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 10px;
}

.merchant-scroll {
  display: flex;
  gap: 8px;
  padding: 2px 16px 4px;
  overflow-x: auto;
  scroll-snap-type: x proximity;
  scrollbar-width: none;
  -webkit-overflow-scrolling: touch;
}

.merchant-scroll::-webkit-scrollbar {
  display: none;
}

.merchant-pill {
  display: flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 8px;
  max-width: 225px;
  min-height: 60px;
  padding: 8px 13px 8px 8px;
  border: 1px solid var(--wg-line);
  border-radius: 18px;
  background: #ffffff;
  color: var(--wg-text);
  text-align: left;
  scroll-snap-align: start;
  box-shadow: 0 8px 20px -18px rgba(6, 66, 60, 0.38);
  transition:
    background-color 0.22s ease,
    border-color 0.22s ease,
    color 0.22s ease,
    transform 0.16s ease;
}

.merchant-pill:active {
  transform: scale(0.97);
}

.merchant-pill__logo {
  flex: 0 0 42px;
  width: 42px;
  height: 42px;
  border-radius: 13px;
  overflow: hidden;
  background: var(--wg-primary-mist);
}

.merchant-pill__logo--all {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  background: var(--wg-primary-soft);
  color: var(--wg-primary-strong);
  font-size: 19px;
}

.merchant-pill__text {
  display: flex;
  flex-direction: column;
  gap: 1px;
  min-width: 0;
}

.merchant-pill__text strong {
  color: var(--wg-ink);
  font-size: 14px;
  font-weight: 700;
  line-height: 1.35;
  max-width: 140px;
}

.merchant-pill__text small {
  color: var(--wg-muted);
  font-size: 11px;
  line-height: 1.4;
  white-space: nowrap;
}

.merchant-pill.is-active {
  border-color: var(--wg-ink);
  background: linear-gradient(140deg, #153f3b 0%, #0a2e2b 100%);
  box-shadow: 0 12px 22px -14px rgba(5, 46, 42, 0.6);
}

.merchant-pill.is-active .merchant-pill__text strong {
  color: #ffffff;
}

.merchant-pill.is-active .merchant-pill__text small {
  color: rgba(255, 255, 255, 0.62);
}

.merchant-pill.is-active .merchant-pill__logo--all {
  background: rgba(255, 255, 255, 0.14);
  color: #ffd0ac;
}

.shop-strip {
  margin-top: 10px;
  padding: 0;
  border-radius: 18px;
  background: #ffffff;
}

.shop-strip__inner {
  display: flex;
  gap: 11px;
  padding: 12px;
}

.shop-strip__logo {
  flex: 0 0 46px;
  width: 46px;
  height: 46px;
  border-radius: 14px;
  overflow: hidden;
}

.shop-strip__body {
  flex: 1;
  min-width: 0;
}

.shop-strip__title {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.shop-strip__title h3 {
  color: var(--wg-ink);
  font-size: 14px;
  font-weight: 750;
  line-height: 1.4;
}

.shop-strip__rating {
  display: inline-flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 2px;
  color: #b9761b;
  font-family: var(--wg-font-num);
  font-size: 12px;
  font-weight: 700;
}

.shop-strip__rating .van-icon {
  color: #f5b331;
  font-size: 13px;
}

.shop-strip__desc {
  margin-top: 2px;
  color: var(--wg-muted);
  font-size: 12px;
  line-height: 1.55;
}

.shop-strip__meta {
  display: flex;
  flex-wrap: wrap;
  gap: 3px 10px;
  margin-top: 5px;
  color: var(--wg-faint);
  font-size: 11px;
  line-height: 1.5;
}

.shop-strip__meta span {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  min-width: 0;
  max-width: 100%;
}

.shop-strip__meta .van-icon {
  flex: 0 0 auto;
  font-size: 12px;
  color: var(--wg-primary);
}

.home-notice {
  margin-top: 10px;
}

.home-notice__retry {
  flex: 0 0 auto;
  min-height: 44px;
  margin: -10px -6px -10px 0;
  padding: 0 10px;
  color: var(--wg-primary-strong);
  font-size: 13px;
  font-weight: 700;
}

/* -------- 菜单 -------- */
.home-menu {
  margin-top: 20px;
}

.menu-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 10px;
  padding-bottom: 2px;
}

.menu-head__eyebrow {
  margin-bottom: 2px;
}

.menu-head__count {
  flex: 0 0 auto;
  padding-bottom: 3px;
  color: var(--wg-muted);
  font-size: 12px;
}

.cat-bar {
  position: sticky;
  top: 0;
  z-index: 20;
  margin-top: 10px;
  padding: 8px 0 9px;
  background: rgba(243, 247, 245, 0.93);
  -webkit-backdrop-filter: blur(14px);
  backdrop-filter: blur(14px);
}

.cat-scroll {
  display: flex;
  gap: 7px;
  padding: 0 16px;
  overflow-x: auto;
  scrollbar-width: none;
  -webkit-overflow-scrolling: touch;
}

.cat-scroll::-webkit-scrollbar {
  display: none;
}

.cat-chip {
  display: inline-flex;
  flex: 0 0 auto;
  align-items: center;
  min-height: 44px;
  padding: 0 15px;
  border: 1px solid var(--wg-line);
  border-radius: 999px;
  background: #ffffff;
  color: var(--wg-text);
  font-size: 14px;
  font-weight: 600;
  line-height: 1;
  white-space: nowrap;
  transition:
    background-color 0.2s ease,
    color 0.2s ease,
    border-color 0.2s ease,
    transform 0.16s ease;
}

.cat-chip:active {
  transform: scale(0.96);
}

.cat-chip.is-active {
  border-color: var(--wg-ink);
  background: var(--wg-ink);
  color: #ffffff;
  font-weight: 700;
  box-shadow: 0 8px 16px -10px rgba(6, 42, 38, 0.55);
}

.dish-list {
  display: flex;
  flex-direction: column;
  gap: 11px;
  padding-top: 7px;
}

.home-foot {
  padding-top: 26px;
  padding-bottom: calc(16px + env(safe-area-inset-bottom));
  color: var(--wg-faint);
  font-size: 11px;
  line-height: 1.6;
  text-align: center;
}

.home-foot__brand {
  margin-top: 2px;
  letter-spacing: 0.05em;
}

/* -------- 骨架 -------- */
.home-skeleton {
  padding-top: 16px;
}

.home-skeleton__pills {
  display: flex;
  gap: 8px;
}

.home-skeleton__pill {
  width: 160px;
  height: 60px;
  border-radius: 18px;
}

.home-skeleton__shop {
  height: 72px;
  margin-top: 12px;
  border-radius: 18px;
}

.home-skeleton__cats {
  display: flex;
  gap: 7px;
  margin-top: 20px;
}

.home-skeleton__cat {
  width: 64px;
  height: 44px;
  border-radius: 999px;
}

.home-skeleton__card {
  display: flex;
  gap: 12px;
  margin-top: 12px;
  padding: 12px;
  border: 1px solid var(--wg-line);
  border-radius: 22px;
  background: #ffffff;
}

.home-skeleton__img {
  flex: 0 0 104px;
  width: 104px;
  height: 120px;
  border-radius: 16px;
}

.home-skeleton__lines {
  display: flex;
  flex: 1;
  flex-direction: column;
  gap: 9px;
  padding-top: 4px;
}

/* -------- 悬浮购物车 -------- */
.cart-fab {
  position: fixed;
  right: max(16px, calc((100vw - var(--wg-app-max)) / 2 + 16px));
  bottom: calc(84px + env(safe-area-inset-bottom));
  z-index: 80;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 54px;
  height: 54px;
  border: 1px solid rgba(255, 255, 255, 0.6);
  border-radius: 19px;
  background: linear-gradient(145deg, #123f3b 0%, #082d2a 100%);
  color: #ffffff;
  font-size: 24px;
  box-shadow: 0 16px 28px -12px rgba(4, 44, 40, 0.6);
  transition:
    transform 0.18s ease,
    background 0.25s ease;
  animation: wg-rise-in 0.24s ease both;
}

.cart-fab:active {
  transform: scale(0.92);
}

.cart-fab.has-items {
  background: linear-gradient(145deg, #129a8f 0%, #086d65 100%);
  box-shadow: 0 16px 28px -10px rgba(8, 109, 101, 0.68);
}

.cart-fab__badge {
  top: -5px;
  right: -5px;
  min-width: 21px;
  height: 21px;
  font-size: 12px;
}
</style>
