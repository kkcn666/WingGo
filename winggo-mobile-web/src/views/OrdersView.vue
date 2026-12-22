<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showFailToast } from 'vant'
import { getErrorMessage } from '@/api/http'
import { orderApi } from '@/api/orders'
import EmptyState from '@/components/EmptyState.vue'
import OrderCard from '@/components/OrderCard.vue'
import { usePoller } from '@/composables/usePoller'
import type { OrderListQuery, OrderSummaryVO } from '@/types/api'
import { isActiveOrderStatus } from '@/utils/orderStatus'

type TabKey = 'all' | 'active' | 'completed' | 'cancelled' | 'exception'

interface TabDef {
  key: TabKey
  label: string
  query: OrderListQuery
  icon: string
  emptyTitle: string
  emptyDesc: string
}

const TABS: TabDef[] = [
  {
    key: 'all',
    label: '全部',
    query: {},
    icon: 'orders-o',
    emptyTitle: '还没有订单',
    emptyDesc: '去首页挑一份热乎的，让无人机为你起飞。',
  },
  {
    key: 'active',
    label: '进行中',
    query: { statusGroup: 'ACTIVE' },
    icon: 'underway-o',
    emptyTitle: '没有进行中的订单',
    emptyDesc: '下单后，进行中的订单会在这里每 2 秒自动刷新配送进度。',
  },
  {
    key: 'completed',
    label: '已完成',
    query: { statusGroup: 'COMPLETED' },
    icon: 'passed',
    emptyTitle: '还没有已完成的订单',
    emptyDesc: '确认收货后订单会变为已完成，届时可以给本次体验写评价。',
  },
  {
    key: 'cancelled',
    label: '已取消',
    query: { status: 'CANCELLED' },
    icon: 'closed-eye',
    emptyTitle: '没有已取消的订单',
    emptyDesc: '起飞前可取消订单；取消记录与模拟退款编号会保留在订单详情。',
  },
  {
    key: 'exception',
    label: '异常',
    query: { status: 'EXCEPTION' },
    icon: 'warning-o',
    emptyTitle: '没有异常订单',
    emptyDesc: '若配送出现异常，平台会在这里同步订单与处理进展。',
  },
]

const TAB_STORAGE_KEY = 'winggo_orders_tab_v1'
const PAGE_SIZE = 10

function readStoredTab(): TabKey {
  try {
    const saved = sessionStorage.getItem(TAB_STORAGE_KEY)
    if (saved && TABS.some((item) => item.key === saved)) return saved as TabKey
  } catch {
    /* ignore */
  }
  return 'all'
}

function writeStoredTab(value: TabKey): void {
  try {
    sessionStorage.setItem(TAB_STORAGE_KEY, value)
  } catch {
    /* ignore */
  }
}

function nowClock(): string {
  const date = new Date()
  const pad = (n: number): string => String(n).padStart(2, '0')
  return `${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`
}

const router = useRouter()

const tab = ref<TabKey>(readStoredTab())
const items = ref<OrderSummaryVO[]>([])
const page = ref(1)
const pages = ref(0)
const total = ref(0)
const loading = ref(true)
const loadingMore = ref(false)
const refreshing = ref(false)
const manualRefreshing = ref(false)
const loadError = ref('')
const loadMoreError = ref('')
const pollFailed = ref(false)
const lastSyncedAt = ref('')

let seq = 0
let pollInFlight = false

const activeTab = computed<TabDef>(() => TABS.find((item) => item.key === tab.value) ?? TABS[0])
const hasActiveOrders = computed(() => items.value.some((order) => isActiveOrderStatus(order.status)))
const canAutoRefresh = computed(
  () =>
    (tab.value === 'all' || tab.value === 'active') &&
    hasActiveOrders.value &&
    !loading.value &&
    !loadingMore.value &&
    !loadError.value,
)
const hasMore = computed(() => page.value < pages.value)
const remaining = computed(() => Math.max(0, total.value - items.value.length))

/** 列表轮询：仅在「全部 / 进行中」且存在进行中订单时每 2 秒静默刷新（页面隐藏自动暂停）。 */
const poller = usePoller({
  interval: 2000,
  shouldRun: () => canAutoRefresh.value,
  run: pollRefresh,
})

async function fetchFirst(options: { silent?: boolean } = {}): Promise<boolean> {
  const currentSeq = ++seq
  if (!options.silent) {
    loading.value = true
    loadError.value = ''
    loadMoreError.value = ''
  }
  try {
    const res = await orderApi.list({ ...activeTab.value.query, page: 1, size: PAGE_SIZE })
    if (currentSeq !== seq) return false
    items.value = res.items ?? []
    page.value = 1
    pages.value = res.pages ?? 0
    total.value = res.total ?? items.value.length
    loadError.value = ''
    loadMoreError.value = ''
    pollFailed.value = false
    lastSyncedAt.value = nowClock()
    return true
  } catch (error) {
    if (currentSeq !== seq) return false
    if (options.silent) {
      pollFailed.value = true
    } else {
      loadError.value = getErrorMessage(error, '订单加载失败，请稍后重试')
    }
    return false
  } finally {
    if (currentSeq === seq) {
      loading.value = false
      refreshing.value = false
      manualRefreshing.value = false
      poller.restart()
    }
  }
}

async function fetchMore(): Promise<void> {
  if (loading.value || loadingMore.value || !hasMore.value) return
  const currentSeq = ++seq
  loadingMore.value = true
  loadMoreError.value = ''
  const nextPage = page.value + 1
  try {
    const res = await orderApi.list({ ...activeTab.value.query, page: nextPage, size: PAGE_SIZE })
    if (currentSeq !== seq) return
    const existing = new Set(items.value.map((order) => order.id))
    items.value = [...items.value, ...(res.items ?? []).filter((order) => !existing.has(order.id))]
    page.value = nextPage
    pages.value = res.pages ?? pages.value
    total.value = res.total ?? total.value
    lastSyncedAt.value = nowClock()
  } catch (error) {
    if (currentSeq !== seq) return
    loadMoreError.value = getErrorMessage(error, '加载更多失败，请稍后重试')
  } finally {
    loadingMore.value = false
    if (currentSeq === seq) poller.restart()
  }
}

/** 静默轮询：重新拉取已加载的所有页并合并，避免刷新时列表回到第一页。 */
async function pollRefresh(): Promise<void> {
  if (pollInFlight || loading.value || loadingMore.value || document.hidden) return
  pollInFlight = true
  const currentSeq = ++seq
  const pagesToLoad = Math.max(1, page.value)
  try {
    const results = await Promise.all(
      Array.from({ length: pagesToLoad }, (_, index) =>
        orderApi.list({ ...activeTab.value.query, page: index + 1, size: PAGE_SIZE }),
      ),
    )
    if (currentSeq !== seq) return
    const merged: OrderSummaryVO[] = []
    const seen = new Set<number>()
    for (const res of results) {
      for (const order of res.items ?? []) {
        if (!seen.has(order.id)) {
          seen.add(order.id)
          merged.push(order)
        }
      }
    }
    const first = results[0]
    items.value = merged
    pages.value = first?.pages ?? 0
    total.value = first?.total ?? merged.length
    page.value = Math.min(pagesToLoad, Math.max(1, pages.value))
    pollFailed.value = false
    lastSyncedAt.value = nowClock()
  } catch {
    if (currentSeq === seq) pollFailed.value = true
  } finally {
    pollInFlight = false
  }
}

function onTabChange(next: TabKey): void {
  if (next === tab.value) return
  tab.value = next
  writeStoredTab(next)
  seq += 1 // 作废进行中的旧 Tab 请求与轮询
  items.value = []
  page.value = 1
  pages.value = 0
  total.value = 0
  loadError.value = ''
  loadMoreError.value = ''
  pollFailed.value = false
  lastSyncedAt.value = ''
  loadingMore.value = false
  if (window.scrollY > 140) window.scrollTo({ top: 0, behavior: 'smooth' })
  void fetchFirst()
}

async function onPullRefresh(): Promise<void> {
  if (loading.value || loadingMore.value) {
    refreshing.value = false
    return
  }
  const ok = await fetchFirst({ silent: true })
  refreshing.value = false
  if (!ok) showFailToast('刷新失败，请检查网络后重试')
}

async function manualRefresh(): Promise<void> {
  if (loading.value || manualRefreshing.value || loadingMore.value) return
  manualRefreshing.value = true
  const ok = await fetchFirst({ silent: true })
  manualRefreshing.value = false
  if (!ok) showFailToast('刷新失败，请稍后重试')
}

function goHome(): void {
  void router.push('/home')
}

onMounted(() => {
  poller.start()
  void fetchFirst()
})
</script>

<template>
  <div class="orders-page page page--tab">
    <header class="orders-head page-x">
      <div class="orders-head__row">
        <div class="orders-head__titles">
          <p class="eyebrow">MY ORDERS</p>
          <h1 class="orders-title">我的订单</h1>
          <p class="orders-sub">每一单，都在低空航线上。</p>
        </div>
        <button
          type="button"
          class="icon-btn icon-btn--surface"
          :aria-label="manualRefreshing ? '正在刷新订单' : '刷新订单'"
          :disabled="loading || manualRefreshing"
          @click="manualRefresh"
        >
          <van-icon name="replay" :class="{ spin: manualRefreshing }" />
        </button>
      </div>
    </header>

    <!-- 状态筛选 Tab（吸顶） -->
    <div class="orders-tabs-wrap">
      <div class="orders-tabs" role="tablist" aria-label="订单状态筛选">
        <button
          v-for="item in TABS"
          :key="item.key"
          type="button"
          class="orders-tab"
          :class="{ 'is-active': tab === item.key }"
          role="tab"
          :aria-selected="tab === item.key"
          @click="onTabChange(item.key)"
        >
          {{ item.label }}
        </button>
      </div>
    </div>

    <van-pull-refresh v-model="refreshing" class="orders-refresh" success-text="订单已更新" @refresh="onPullRefresh">
      <!-- 初次加载骨架 -->
      <div v-if="loading" class="orders-skeleton page-x" aria-hidden="true">
        <div v-for="n in 3" :key="n" class="orders-skeleton__card">
          <div class="orders-skeleton__top">
            <div class="sk" style="width: 38%; height: 16px"></div>
            <div class="sk" style="width: 52px; height: 23px; border-radius: 999px"></div>
          </div>
          <div class="orders-skeleton__main">
            <div class="sk" style="width: 64px; height: 64px; border-radius: 14px; flex: 0 0 64px"></div>
            <div class="orders-skeleton__lines">
              <div class="sk" style="width: 82%; height: 14px"></div>
              <div class="sk" style="width: 62%; height: 10px; margin-top: 8px"></div>
              <div class="sk" style="width: 46%; height: 10px; margin-top: 7px"></div>
            </div>
          </div>
        </div>
      </div>

      <!-- 加载失败 -->
      <EmptyState
        v-else-if="loadError"
        class="page-x"
        tone="error"
        icon="warning-o"
        title="订单加载失败"
        :description="loadError"
      >
        <button type="button" class="wg-btn wg-btn--primary" @click="fetchFirst()">
          <van-icon name="replay" /> 重新加载
        </button>
      </EmptyState>

      <!-- 空态 -->
      <EmptyState
        v-else-if="items.length === 0"
        class="page-x orders-empty"
        :icon="activeTab.icon"
        :title="activeTab.emptyTitle"
        :description="activeTab.emptyDesc"
      >
        <button type="button" class="wg-btn wg-btn--primary" @click="goHome">
          <van-icon name="shop-o" /> 去首页点餐
        </button>
        <button v-if="tab !== 'all'" type="button" class="wg-btn wg-btn--ghost" @click="onTabChange('all')">
          查看全部订单
        </button>
      </EmptyState>

      <template v-else>
        <div class="orders-meta page-x">
          <span>共 <strong class="num">{{ total }}</strong> 单</span>
          <span v-if="canAutoRefresh" class="live-chip">
            <i class="live-dot live-dot--teal" aria-hidden="true"></i>
            进行中订单每 2 秒自动刷新
          </span>
          <span v-else-if="lastSyncedAt" class="orders-meta__synced num">已更新 {{ lastSyncedAt }}</span>
        </div>

        <div v-if="pollFailed" class="notice-strip notice-strip--error orders-poll-error page-x" role="status">
          <van-icon name="warning-o" />
          <span>实时更新暂时中断，正在自动重试…</span>
          <button type="button" class="orders-poll-error__retry" :disabled="manualRefreshing" @click="manualRefresh">
            立即重试
          </button>
        </div>

        <div class="orders-list page-x">
          <OrderCard v-for="order in items" :key="order.id" :order="order" />
        </div>

        <div class="orders-more page-x">
          <p v-if="loadMoreError" class="orders-more__error" role="alert">
            <van-icon name="warning-o" /> {{ loadMoreError }}
            <button type="button" @click="fetchMore">重试</button>
          </p>
          <button
            v-if="hasMore"
            type="button"
            class="wg-btn wg-btn--ghost wg-btn--block orders-more__btn"
            :disabled="loadingMore"
            :aria-busy="loadingMore"
            @click="fetchMore"
          >
            <van-loading v-if="loadingMore" size="15" color="currentColor" />
            {{ loadingMore ? '加载中…' : `加载更多（还有 ${remaining} 单）` }}
          </button>
          <p v-else class="orders-more__end">已经到底啦 · 共 {{ total }} 单</p>
        </div>

        <p class="orders-foot page-x">
          <van-icon name="info-o" />
          <span>进行中订单每 2 秒自动刷新；页面切到后台时暂停，回到页面立即恢复。订单状态以服务端为准。</span>
        </p>
      </template>
    </van-pull-refresh>
  </div>
</template>

<style scoped>
.orders-page {
  background:
    radial-gradient(90% 24% at 50% 0%, rgba(14, 140, 130, 0.07), transparent 72%),
    var(--wg-bg);
}

.orders-head {
  padding-top: 16px;
  padding-bottom: 8px;
}

.orders-head__row {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
}

.orders-head__titles {
  min-width: 0;
}

.orders-title {
  margin-top: 2px;
  color: var(--wg-ink);
  font-size: 27px;
  font-weight: 800;
  letter-spacing: -0.02em;
  line-height: 1.2;
}

.orders-sub {
  margin-top: 5px;
  color: var(--wg-muted);
  font-size: 11.5px;
  line-height: 1.5;
}

.orders-head__row .icon-btn {
  margin-top: 2px;
  color: var(--wg-secondary, var(--wg-primary-strong));
}

.orders-tabs-wrap {
  position: sticky;
  top: 0;
  z-index: 30;
  padding: 6px 16px 9px;
  background: rgba(243, 247, 245, 0.94);
  -webkit-backdrop-filter: blur(14px);
  backdrop-filter: blur(14px);
}

.orders-tabs {
  display: flex;
  gap: 2px;
  padding: 4px;
  border: 1px solid rgba(16, 73, 67, 0.05);
  border-radius: 17px;
  background: #e8f0ee;
}

.orders-tab {
  display: inline-flex;
  flex: 1;
  align-items: center;
  justify-content: center;
  min-width: 0;
  min-height: 44px;
  padding: 0 2px;
  border-radius: 13px;
  color: var(--wg-muted);
  font-size: 12.5px;
  font-weight: 600;
  line-height: 1;
  white-space: nowrap;
  transition:
    background-color 0.2s ease,
    color 0.2s ease,
    box-shadow 0.2s ease;
}

.orders-tab.is-active {
  background: #ffffff;
  color: var(--wg-ink);
  font-weight: 750;
  box-shadow: 0 5px 12px -8px rgba(6, 66, 60, 0.42);
}

.orders-refresh {
  min-height: 46vh;
}

.orders-skeleton {
  display: flex;
  flex-direction: column;
  gap: 11px;
  padding-top: 12px;
}

.orders-skeleton__card {
  padding: 14px;
  border: 1px solid var(--wg-line);
  border-radius: 22px;
  background: #ffffff;
}

.orders-skeleton__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}

.orders-skeleton__main {
  display: flex;
  gap: 10px;
  margin-top: 11px;
  padding: 10px;
  border-radius: 16px;
  background: #f7faf9;
}

.orders-skeleton__lines {
  flex: 1;
  min-width: 0;
}

.orders-empty {
  padding-top: 42px;
}

.orders-meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding-top: 8px;
  padding-bottom: 10px;
  color: var(--wg-muted);
  font-size: 11px;
  line-height: 1.5;
}

.orders-meta strong {
  color: var(--wg-ink);
  font-weight: 700;
}

.live-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: var(--wg-primary-strong);
  font-size: 10.5px;
  font-weight: 600;
}

.orders-meta__synced {
  color: var(--wg-faint);
  font-size: 10px;
}

.orders-poll-error {
  margin-bottom: 10px;
}

.orders-poll-error__retry {
  flex: 0 0 auto;
  min-height: 44px;
  margin: -10px -8px -10px 0;
  padding: 0 10px;
  color: var(--wg-primary-strong);
  font-size: 12px;
  font-weight: 700;
}

.orders-list {
  display: flex;
  flex-direction: column;
  gap: 11px;
}

.orders-more {
  padding-top: 14px;
  padding-bottom: 10px;
  text-align: center;
}

.orders-more__btn {
  min-height: 48px;
  border-radius: 16px;
  color: var(--wg-primary-strong);
  font-size: 13px;
}

.orders-more__error {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 5px;
  margin-bottom: 8px;
  color: var(--wg-danger);
  font-size: 11.5px;
  line-height: 1.5;
}

.orders-more__error button {
  min-height: 44px;
  padding: 0 6px;
  color: var(--wg-primary-strong);
  font-weight: 700;
  font-size: 12px;
}

.orders-more__end {
  color: var(--wg-faint);
  font-size: 11px;
  letter-spacing: 0.02em;
  line-height: 1.5;
}

.orders-foot {
  display: flex;
  align-items: flex-start;
  gap: 5px;
  padding-top: 2px;
  padding-bottom: 10px;
  color: var(--wg-faint);
  font-size: 10px;
  line-height: 1.6;
}

.orders-foot .van-icon {
  flex: 0 0 auto;
  margin-top: 2px;
  font-size: 11px;
}
</style>
