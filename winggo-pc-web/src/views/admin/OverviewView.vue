<script setup lang="ts">
/**
 * 管理员 · 运营概览
 * 数据来源全部为真实聚合接口：看板 I-01 + 调度队列 G-02/G-03 + 订单异常计数 G-01 + 待审核计数 D-03/D-18。
 * 任何一项失败不影响其他已成功数据的展示，并明确提示“部分数据不可用”，不编造数字。
 */
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  ArrowRight,
  CircleCheck,
  Clock,
  Cpu,
  Dish,
  Position,
  Promotion,
  Refresh,
  Shop,
  Stopwatch,
  Tickets,
  TrendCharts,
  Wallet,
  WarningFilled,
} from '@element-plus/icons-vue'
import {
  getAdminDishes,
  getAdminMerchants,
  getAdminOrders,
  getDashboardOverview,
  getDispatchActive,
  getDispatchPending,
  getErrorMessage,
} from '@/api'
import type { DashboardVO, OrderSummaryVO } from '@/api/types'
import EmptyState from '@/components/EmptyState.vue'
import ErrorState from '@/components/ErrorState.vue'
import PageHeader from '@/components/PageHeader.vue'
import StatCard from '@/components/StatCard.vue'
import { useAuthStore } from '@/stores/auth'
import { formatDateTime, formatMoney, formatNumber, formatWaitingSince, toFiniteNumber } from '@/utils/format'

const router = useRouter()
const auth = useAuthStore()

const dash = ref<DashboardVO | null>(null)
const pendingOrders = ref<OrderSummaryVO[]>([])
const activeOrders = ref<OrderSummaryVO[]>([])
const exceptionCount = ref(0)
const pendingMerchantCount = ref(0)
const pendingDishCount = ref(0)

const loading = ref(true)
const refreshing = ref(false)
const error = ref('')
const partialError = ref(false)
const lastUpdated = ref('')
const now = ref(new Date())
let tickTimer: number | undefined
let alive = true

const greeting = computed(() => {
  const hour = Number(
    new Intl.DateTimeFormat('en-GB', { timeZone: 'Asia/Shanghai', hour: '2-digit', hourCycle: 'h23' }).format(new Date()),
  )
  if (hour < 6) return '夜深了'
  if (hour < 12) return '上午好'
  if (hour < 14) return '中午好'
  if (hour < 18) return '下午好'
  return '晚上好'
})

const todayText = computed(() => {
  const dateParts = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Shanghai',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).formatToParts(new Date())
  const weekday = new Intl.DateTimeFormat('zh-CN', { timeZone: 'Asia/Shanghai', weekday: 'short' }).format(new Date())
  const map: Record<string, string> = {}
  for (const part of dateParts) if (part.type !== 'literal') map[part.type] = part.value
  return `${map.year} 年 ${Number(map.month)} 月 ${Number(map.day)} 日 · ${weekday}`
})

const overview = computed(() => dash.value?.overview ?? null)
const fleetSummary = computed(() => dash.value?.fleetSummary ?? null)
const pendingPreview = computed(() => pendingOrders.value.slice(0, 4))

const todoItems = computed(() => [
  {
    key: 'pending',
    title: '待派订单',
    desc: '已出餐，等待分配无人机',
    count: pendingOrders.value.length,
    icon: Promotion,
    tone: 'teal',
    to: { path: '/admin/dispatch', query: { tab: 'pending' } },
  },
  {
    key: 'exception',
    title: '异常订单',
    desc: '待恢复为待派单或关闭取消',
    count: exceptionCount.value,
    icon: WarningFilled,
    tone: 'rose',
    to: { path: '/admin/dispatch', query: { tab: 'exception' } },
  },
  {
    key: 'merchant',
    title: '商家入驻待审核',
    desc: '通过后商家可登录 PC 工作台',
    count: pendingMerchantCount.value,
    icon: Shop,
    tone: 'amber',
    to: { path: '/admin/merchants', query: { status: 'PENDING' } },
  },
  {
    key: 'dish',
    title: '菜品待审核',
    desc: '通过并上架后才可被消费者购买',
    count: pendingDishCount.value,
    icon: Dish,
    tone: 'indigo',
    to: { path: '/admin/dishes', query: { auditStatus: 'PENDING' } },
  },
])

async function loadData(silent = false): Promise<void> {
  if (!silent) loading.value = true
  const results = await Promise.allSettled([
    getDashboardOverview({ silent: true }),
    getDispatchPending({ silent: true }),
    getDispatchActive({ silent: true }),
    getAdminOrders({ page: 1, size: 1, status: 'EXCEPTION' }, { silent: true }),
    getAdminMerchants({ page: 1, size: 1, status: 'PENDING' }, { silent: true }),
    getAdminDishes({ page: 1, size: 1, auditStatus: 'PENDING' }, { silent: true }),
  ])
  if (!alive) return
  const [dashRes, pendingRes, activeRes, excRes, merchantRes, dishRes] = results
  if (dashRes.status === 'rejected') {
    error.value = getErrorMessage(dashRes.reason, '运营数据加载失败，请稍后重试')
    loading.value = false
    return
  }
  dash.value = dashRes.value
  error.value = ''
  let failed = 0
  if (pendingRes.status === 'fulfilled') pendingOrders.value = pendingRes.value
  else failed += 1
  if (activeRes.status === 'fulfilled') activeOrders.value = activeRes.value
  else failed += 1
  if (excRes.status === 'fulfilled') exceptionCount.value = excRes.value.total
  else failed += 1
  if (merchantRes.status === 'fulfilled') pendingMerchantCount.value = merchantRes.value.total
  else failed += 1
  if (dishRes.status === 'fulfilled') pendingDishCount.value = dishRes.value.total
  else failed += 1
  partialError.value = failed > 0
  lastUpdated.value = formatDateTime(new Date(), 'time')
  loading.value = false
}

async function handleRefresh(): Promise<void> {
  if (refreshing.value) return
  refreshing.value = true
  try {
    await loadData(true)
    if (!error.value) ElMessage.success('运营概览已刷新')
  } finally {
    refreshing.value = false
  }
}

function retry(): void {
  void loadData(false)
}

function maxBatteryWidth(): string {
  const value = toFiniteNumber(fleetSummary.value?.averageBattery, 0)
  return `${Math.max(0, Math.min(100, value))}%`
}

function goDispatch(tab: 'pending' | 'active' | 'exception' = 'pending'): void {
  void router.push({ path: '/admin/dispatch', query: { tab } })
}

onMounted(() => {
  alive = true
  void loadData(false)
  tickTimer = window.setInterval(() => {
    now.value = new Date()
  }, 30000)
})

onBeforeUnmount(() => {
  alive = false
  if (tickTimer !== undefined) window.clearInterval(tickTimer)
})
</script>

<template>
  <div class="page overview-page">
    <PageHeader
      eyebrow="OPERATIONS · 运营概览"
      title="运营概览"
      description="查看今日订单、配送进度与审核待办。"
    >
      <template #actions>
        <span v-if="lastUpdated" class="ov-updated"><span class="live-dot"></span>更新于 {{ lastUpdated }}</span>
        <el-button :icon="Refresh" :loading="refreshing" @click="handleRefresh">刷新概览</el-button>
      </template>
    </PageHeader>

    <!-- 欢迎与实时概况 -->
    <section class="ov-hero">
      <div class="ov-hero-decor" aria-hidden="true">
        <svg viewBox="0 0 620 260" fill="none">
          <defs>
            <linearGradient id="ov-route" x1="0" y1="0" x2="1" y2="1">
              <stop offset="0" stop-color="#5eead4" />
              <stop offset="1" stop-color="#38bdf8" />
            </linearGradient>
          </defs>
          <circle cx="520" cy="46" r="190" stroke="#7dd3fc" stroke-opacity=".12" />
          <circle cx="520" cy="46" r="132" stroke="#7dd3fc" stroke-opacity=".12" stroke-dasharray="3 9" />
          <circle cx="520" cy="46" r="76" stroke="#7dd3fc" stroke-opacity=".1" />
          <path d="M30 222C130 222 168 156 246 164S382 230 462 148 566 72 620 62" stroke="url(#ov-route)" stroke-width="2.4" stroke-linecap="round" stroke-dasharray="2 10" />
          <circle cx="30" cy="222" r="5" fill="#5eead4" />
          <circle cx="246" cy="164" r="4" fill="#5eead4" opacity=".8" />
          <circle cx="462" cy="148" r="4" fill="#38bdf8" opacity=".9" />
          <g transform="translate(572 86)">
            <circle r="22" fill="#5eead4" fill-opacity=".12" />
            <circle r="14" fill="#0d3a55" stroke="#5eead4" stroke-width="2" />
            <path d="M-6 0h12M0-6v12" stroke="#99f6e4" stroke-width="2" stroke-linecap="round" />
          </g>
        </svg>
      </div>

      <div class="ov-hero-main">
        <span class="ov-hero-kicker"><span class="live-dot"></span>今日运营 · {{ todayText }}</span>
        <h2 class="ov-hero-title">{{ greeting }}，{{ auth.displayName }}</h2>
        <p class="ov-hero-desc">
          查看实时调度情况，优先处理等待派单和配送异常的订单。
        </p>
        <div class="ov-hero-actions">
          <button type="button" class="ov-cta" @click="goDispatch('pending')">
            <el-icon><Position /></el-icon>
            <span>进入调度中心</span>
            <el-icon class="ov-cta-arrow"><ArrowRight /></el-icon>
          </button>
          <button type="button" class="ov-ghost" @click="router.push('/admin/dashboard')">
            <el-icon><TrendCharts /></el-icon>
            <span>查看数据看板</span>
          </button>
        </div>
      </div>

      <div class="ov-hero-pulse" aria-label="实时调度概况">
        <div class="ov-pulse-head">
          <span>实时调度概况</span>
          <span class="ov-pulse-live"><span class="live-dot"></span>LIVE</span>
        </div>
        <button type="button" class="ov-pulse-row" @click="goDispatch('pending')">
          <span class="ov-pulse-dot is-teal"></span>
          <span class="ov-pulse-label">待派订单</span>
          <b class="ov-pulse-value num">{{ loading ? '–' : pendingOrders.length }}</b>
          <el-icon class="ov-pulse-arrow"><ArrowRight /></el-icon>
        </button>
        <button type="button" class="ov-pulse-row" @click="goDispatch('active')">
          <span class="ov-pulse-dot is-sky"></span>
          <span class="ov-pulse-label">进行中配送</span>
          <b class="ov-pulse-value num">{{ loading ? '–' : activeOrders.length }}</b>
          <el-icon class="ov-pulse-arrow"><ArrowRight /></el-icon>
        </button>
        <button type="button" class="ov-pulse-row" @click="goDispatch('exception')">
          <span class="ov-pulse-dot is-rose"></span>
          <span class="ov-pulse-label">异常订单</span>
          <b class="ov-pulse-value num">{{ loading ? '–' : exceptionCount }}</b>
          <el-icon class="ov-pulse-arrow"><ArrowRight /></el-icon>
        </button>
      </div>
    </section>

    <!-- 首次加载失败 -->
    <section v-if="error && !dash" class="surface-card ov-error">
      <ErrorState title="运营概览加载失败" :message="error" :retrying="loading" @retry="retry" />
    </section>

    <template v-else>
      <div v-if="partialError" class="inline-alert is-warn ov-partial">
        <el-icon><WarningFilled /></el-icon>
        <span>部分实时数据获取失败，已展示成功加载的数据；可点击右上角「刷新概览」重试。</span>
      </div>

      <!-- 今日核心指标 -->
      <div class="ov-kpi-grid">
        <StatCard
          label="今日订单"
          :value="loading ? '–' : formatNumber(overview?.todayOrders ?? 0, 0)"
          suffix="单"
          :hint="loading ? '正在加载今日数据…' : `累计订单 ${formatNumber(overview?.totalOrders ?? 0, 0)} 单`"
          :icon="Tickets"
          tone="teal"
          :loading="loading"
          to="/admin/orders"
        />
        <StatCard
          label="今日模拟交易额"
          :value="loading ? '–' : formatMoney(overview?.todaySimulatedTurnover ?? 0)"
          :hint="loading ? '正在加载今日数据…' : '已排除已取消 / 异常订单'"
          :icon="Wallet"
          tone="sky"
          :loading="loading"
          to="/admin/orders"
        />
        <StatCard
          label="订单完成率"
          :value="loading ? '–' : formatNumber(overview?.completionRate ?? 0, 1)"
          suffix="%"
          :hint="loading ? '正在加载今日数据…' : `已完成 ${formatNumber(overview?.completedOrders ?? 0, 0)} 单 · 异常 ${formatNumber(overview?.exceptionOrders ?? 0, 0)} 单`"
          :icon="CircleCheck"
          tone="emerald"
          :loading="loading"
        />
        <StatCard
          label="平均配送时长"
          :value="loading ? '–' : formatNumber(overview?.averageDeliveryMinutes ?? 0, 1)"
          suffix="分钟"
          :hint="loading ? '正在加载今日数据…' : '按送达时间差模拟统计'"
          :icon="Stopwatch"
          tone="amber"
          :loading="loading"
        />
      </div>

      <div class="ov-grid">
        <!-- 实时待派队列 -->
        <section class="surface-card ov-queue-card">
          <header class="card-head">
            <div class="card-heading">
              <span class="card-icon" aria-hidden="true"><el-icon><Promotion /></el-icon></span>
              <div>
                <div class="card-title-row">
                  <h2 class="card-title">实时待派队列</h2>
                  <span class="soft-pill is-teal">{{ pendingOrders.length }} 单待派</span>
                </div>
                <p class="card-desc">按出餐时间升序，等待为订单匹配无人机；进入调度中心可查看候选解释。</p>
              </div>
            </div>
            <div class="card-actions">
              <button type="button" class="link-text" @click="goDispatch('pending')">
                全部待派 <el-icon><ArrowRight /></el-icon>
              </button>
            </div>
          </header>
          <div class="card-body ov-queue-body">
            <template v-if="loading">
              <div v-for="n in 3" :key="n" class="ov-sk-row">
                <div class="sk sk-line" style="width: 34%"></div>
                <div class="sk sk-line" style="width: 62%; height: 10px; margin-top: 8px"></div>
                <div class="sk sk-line" style="width: 46%; height: 10px; margin-top: 7px"></div>
              </div>
            </template>
            <EmptyState
              v-else-if="pendingPreview.length === 0"
              compact
              title="暂无待派订单"
              description="商家上报出餐后，订单会自动进入待派队列；当前没有需要分配的订单。"
            />
            <template v-else>
              <button
                v-for="order in pendingPreview"
                :key="order.id"
                type="button"
                class="ov-queue-row"
                @click="router.push({ path: '/admin/dispatch', query: { tab: 'pending', orderId: String(order.id) } })"
              >
                <span class="ovq-time">
                  <el-icon><Clock /></el-icon>
                  <span>{{ formatWaitingSince(order.readyAt, now) }}</span>
                </span>
                <span class="ovq-main">
                  <span class="ovq-top">
                    <span class="ovq-merchant">{{ order.merchantName }}</span>
                    <span class="ovq-no mono">{{ order.orderNo }}</span>
                  </span>
                  <span class="ovq-summary">{{ order.itemSummary || `共 ${order.itemCount} 件商品` }}</span>
                  <span class="ovq-dest">送至 {{ order.receiverAddress }}</span>
                </span>
                <span class="ovq-side">
                  <span class="ovq-amount num">{{ formatMoney(order.totalAmount) }}</span>
                  <span class="ovq-weight">{{ order.totalWeightGrams }} g · {{ order.itemCount }} 件</span>
                </span>
                <el-icon class="ovq-arrow"><ArrowRight /></el-icon>
              </button>
            </template>
          </div>
          <footer class="ov-queue-foot">
            <span>最近同步：{{ lastUpdated || '—' }}</span>
            <span>共 {{ pendingOrders.length }} 单待派<template v-if="pendingOrders.length > pendingPreview.length">，仅展示前 {{ pendingPreview.length }} 单</template></span>
          </footer>
        </section>

        <!-- 右侧：待办 + 机队 -->
        <div class="ov-side">
          <section class="surface-card ov-todo-card">
            <header class="card-head">
              <div class="card-heading">
                <span class="card-icon" aria-hidden="true"><el-icon><TrendCharts /></el-icon></span>
                <div>
                  <h2 class="card-title">待办事项</h2>
                  <p class="card-desc">需要管理员跟进的处理项，点击直达对应工作区。</p>
                </div>
              </div>
            </header>
            <div class="card-body ov-todo-body">
              <button v-for="item in todoItems" :key="item.key" type="button" class="ov-todo" :class="`tone-${item.tone}`" @click="router.push(item.to)">
                <span class="ov-todo-icon" aria-hidden="true"><el-icon><component :is="item.icon" /></el-icon></span>
                <span class="ov-todo-text">
                  <span class="ov-todo-title">{{ item.title }}</span>
                  <span class="ov-todo-desc">{{ item.desc }}</span>
                </span>
                <span class="ov-todo-count num">{{ loading ? '–' : item.count }}</span>
                <el-icon class="ov-todo-arrow"><ArrowRight /></el-icon>
              </button>
            </div>
          </section>

          <section class="surface-card ov-fleet-card">
            <header class="card-head">
              <div class="card-heading">
                <span class="card-icon" aria-hidden="true"><el-icon><Cpu /></el-icon></span>
                <div>
                  <h2 class="card-title">机队概况</h2>
                  <p class="card-desc">来自看板聚合 · 含停用机巢内的无人机。</p>
                </div>
              </div>
              <div class="card-actions">
                <button type="button" class="link-text" @click="router.push('/admin/fleet')">
                  机队与机巢 <el-icon><ArrowRight /></el-icon>
                </button>
              </div>
            </header>
            <div class="card-body ov-fleet-body">
              <template v-if="loading">
                <div class="sk" style="height: 78px; border-radius: 12px"></div>
                <div class="sk" style="height: 36px; border-radius: 10px; margin-top: 10px"></div>
              </template>
              <template v-else>
                <div class="ov-fleet-stats">
                  <div class="ov-fs">
                    <span class="ov-fs-label">无人机总数</span>
                    <span class="ov-fs-value num">{{ fleetSummary?.totalDrones ?? 0 }}<i>架</i></span>
                  </div>
                  <div class="ov-fs">
                    <span class="ov-fs-label">当前待命</span>
                    <span class="ov-fs-value num is-teal">{{ fleetSummary?.standbyCount ?? 0 }}<i>架</i></span>
                  </div>
                  <div class="ov-fs">
                    <span class="ov-fs-label">低电量（&lt;30%）</span>
                    <span class="ov-fs-value num" :class="{ 'is-rose': (fleetSummary?.lowBatteryCount ?? 0) > 0 }">{{ fleetSummary?.lowBatteryCount ?? 0 }}<i>架</i></span>
                  </div>
                </div>
                <div class="ov-fleet-battery">
                  <div class="ov-fb-head">
                    <span>机队平均电量</span>
                    <b class="num">{{ formatNumber(fleetSummary?.averageBattery ?? 0, 1) }}%</b>
                  </div>
                  <div class="ov-fb-track"><span :style="{ width: maxBatteryWidth() }"></span></div>
                </div>
              </template>
            </div>
          </section>
        </div>
      </div>
    </template>
  </div>
</template>

<style scoped>
.overview-page {
  gap: 18px;
}
.ov-updated {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: var(--wg-ink-500);
  padding: 6px 10px;
  border-radius: 999px;
  background: #f5f9fb;
  border: 1px solid #e7eef5;
  white-space: nowrap;
}
.ov-updated .live-dot {
  width: 6px;
  height: 6px;
}

/* ------------------------------ Hero ------------------------------ */
.ov-hero {
  position: relative;
  display: flex;
  justify-content: space-between;
  align-items: stretch;
  gap: 20px;
  padding: 26px 28px;
  border-radius: var(--wg-radius-xl);
  overflow: hidden;
  color: #eaf6ff;
  background:
    radial-gradient(620px 340px at 88% -10%, rgba(45, 212, 191, 0.28), transparent 62%),
    radial-gradient(460px 300px at 4% 110%, rgba(14, 165, 233, 0.2), transparent 64%),
    linear-gradient(135deg, #071b31 0%, #0b2846 48%, #0c3852 100%);
  box-shadow: 0 12px 28px -18px rgba(8, 28, 52, 0.36);
}
.ov-hero::before {
  content: '';
  position: absolute;
  inset: 0;
  background-image:
    linear-gradient(rgba(148, 200, 225, 0.06) 1px, transparent 1px),
    linear-gradient(90deg, rgba(148, 200, 225, 0.06) 1px, transparent 1px);
  background-size: 42px 42px;
  mask-image: radial-gradient(80% 100% at 60% 30%, #000, transparent 90%);
  pointer-events: none;
}
.ov-hero-decor {
  position: absolute;
  right: 240px;
  top: 0;
  width: 620px;
  max-width: 60%;
  height: 100%;
  opacity: 0.85;
  pointer-events: none;
}
.ov-hero-decor svg {
  width: 100%;
  height: 100%;
  display: block;
}
.ov-hero-main {
  position: relative;
  z-index: 1;
  flex: 1;
  min-width: 0;
  max-width: 760px;
}
.ov-hero-kicker {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  font-size: 12px;
  font-weight: 600;
  letter-spacing: 0.07em;
  color: #a7f3ea;
}
.ov-hero-kicker .live-dot {
  width: 6px;
  height: 6px;
  background: #5eead4;
}
.ov-hero-title {
  margin-top: 13px;
  font-family: var(--wg-font-display);
  font-size: clamp(25px, 2.4vw, 33px);
  font-weight: 720;
  letter-spacing: -0.02em;
  line-height: 1.25;
  color: #f6fcff;
}
.ov-hero-desc {
  margin-top: 9px;
  max-width: 560px;
  font-size: 14px;
  line-height: 1.75;
  color: #d2e6f4;
}
.ov-hero-actions {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  margin-top: 19px;
}
.ov-cta,
.ov-ghost {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  padding: 10px 15px;
  border-radius: 11px;
  font-size: 14px;
  font-weight: 650;
  font-family: inherit;
  cursor: pointer;
  transition:
    transform 0.18s ease,
    box-shadow 0.18s ease,
    background 0.18s ease;
  border: 1px solid transparent;
}
.ov-cta {
  color: #fff;
  background: var(--wg-grad-brand);
  box-shadow: 0 14px 26px -14px rgba(20, 184, 166, 0.9);
}
.ov-cta:hover {
  transform: translateY(-1px);
  box-shadow: 0 18px 30px -14px rgba(20, 184, 166, 0.95);
}
.ov-cta-arrow {
  font-size: 14px;
  transition: transform 0.18s ease;
}
.ov-cta:hover .ov-cta-arrow {
  transform: translateX(3px);
}
.ov-ghost {
  color: #dcf5ff;
  background: rgba(255, 255, 255, 0.07);
  border-color: rgba(255, 255, 255, 0.16);
}
.ov-ghost:hover {
  background: rgba(255, 255, 255, 0.12);
  border-color: rgba(153, 246, 228, 0.35);
}

.ov-hero-pulse {
  position: relative;
  z-index: 2;
  flex: none;
  width: 262px;
  padding: 13px 13px 9px;
  border-radius: 17px;
  background: rgba(6, 25, 45, 0.55);
  border: 1px solid rgba(125, 211, 252, 0.2);
  backdrop-filter: blur(12px);
  box-shadow: 0 24px 50px -28px rgba(2, 12, 24, 0.8);
  align-self: center;
}
.ov-pulse-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 4px 8px;
  font-size: 13px;
  font-weight: 650;
  color: #e3f6ff;
  letter-spacing: 0.02em;
}
.ov-pulse-live {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 10px;
  letter-spacing: 0.1em;
  color: #99f6e4;
}
.ov-pulse-live .live-dot {
  width: 5px;
  height: 5px;
  background: #5eead4;
}
.ov-pulse-row {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  padding: 8px 8px;
  border: 0;
  border-radius: 10px;
  background: transparent;
  color: #d6eefa;
  font-family: inherit;
  cursor: pointer;
  transition: background 0.18s ease;
}
.ov-pulse-row:hover {
  background: rgba(255, 255, 255, 0.07);
}
.ov-pulse-dot {
  flex: none;
  width: 6px;
  height: 6px;
  border-radius: 50%;
}
.ov-pulse-dot.is-teal {
  background: #2dd4bf;
}
.ov-pulse-dot.is-sky {
  background: #38bdf8;
}
.ov-pulse-dot.is-rose {
  background: #fb7185;
}
.ov-pulse-label {
  flex: 1;
  text-align: left;
  font-size: 13px;
  color: rgba(214, 236, 249, 0.82);
}
.ov-pulse-value {
  font-family: var(--wg-font-display);
  font-size: 20px;
  font-weight: 720;
  letter-spacing: -0.02em;
  color: #ffffff;
  line-height: 1.1;
}
.ov-pulse-arrow {
  font-size: 13px;
  color: rgba(153, 246, 228, 0.6);
}

/* ------------------------------ 错误 / 提示 ------------------------------ */
.ov-error {
  overflow: hidden;
}
.ov-partial {
  font-size: 13px;
  padding: 9px 12px;
}

/* ------------------------------ KPI ------------------------------ */
.ov-kpi-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 14px;
}

/* ------------------------------ 主内容网格 ------------------------------ */
.ov-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.55fr) minmax(300px, 1fr);
  gap: 16px;
  align-items: start;
}
.ov-side {
  display: flex;
  flex-direction: column;
  gap: 16px;
  min-width: 0;
}
.ov-queue-card,
.ov-todo-card,
.ov-fleet-card {
  overflow: hidden;
}
.ov-queue-body {
  padding-top: 13px;
  display: flex;
  flex-direction: column;
  gap: 7px;
}
.ov-queue-row {
  display: flex;
  align-items: center;
  gap: 11px;
  width: 100%;
  padding: 10px 11px;
  border-radius: 12px;
  border: 1px solid #eaf0f5;
  background: #fbfdfe;
  text-align: left;
  font-family: inherit;
  cursor: pointer;
  transition:
    border-color 0.18s ease,
    background 0.18s ease,
    box-shadow 0.18s ease,
    transform 0.18s ease;
}
.ov-queue-row:hover {
  border-color: #b9e3df;
  background: #fff;
  transform: translateY(-1px);
  box-shadow: 0 14px 26px -24px rgba(13, 148, 136, 0.65);
}
.ovq-time {
  flex: none;
  width: 58px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 2px;
  padding: 6px 4px;
  border-radius: 9px;
  background: #eefaf8;
  color: var(--wg-teal-700);
  font-size: 12px;
  font-weight: 650;
  text-align: center;
  line-height: 1.35;
}
.ovq-time .el-icon {
  font-size: 14px;
}
.ovq-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 1px;
}
.ovq-top {
  display: flex;
  align-items: baseline;
  gap: 7px;
  flex-wrap: wrap;
}
.ovq-merchant {
  font-size: 14px;
  font-weight: 700;
  color: var(--wg-ink-900);
  line-height: 1.45;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 100%;
}
.ovq-no {
  font-size: 12px;
  color: var(--wg-ink-400);
}
.ovq-summary {
  font-size: 13px;
  color: var(--wg-ink-600);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.ovq-dest {
  font-size: 12px;
  color: var(--wg-ink-400);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.ovq-side {
  flex: none;
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 1px;
}
.ovq-amount {
  font-size: 14px;
  font-weight: 750;
  color: var(--wg-teal-700);
  letter-spacing: -0.01em;
}
.ovq-weight {
  font-size: 12px;
  color: var(--wg-ink-400);
  white-space: nowrap;
}
.ovq-arrow {
  flex: none;
  font-size: 14px;
  color: var(--wg-ink-300);
}
.ov-sk-row {
  padding: 12px;
  border-radius: 12px;
  background: #fbfdfe;
  border: 1px solid #eef3f8;
}
.ov-queue-foot {
  display: flex;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 4px 12px;
  padding: 11px 22px 13px;
  border-top: 1px solid #f1f5f8;
  font-size: 12px;
  color: var(--wg-ink-400);
}

/* 待办 */
.ov-todo-body {
  padding-top: 13px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.ov-todo {
  --todo-accent: #0d9488;
  --todo-soft: rgba(13, 148, 136, 0.1);
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  padding: 9px 10px;
  border: 1px solid transparent;
  border-radius: 11px;
  background: transparent;
  text-align: left;
  font-family: inherit;
  cursor: pointer;
  transition: all 0.18s ease;
}
.ov-todo:hover {
  background: #f9fcfd;
  border-color: #e7eef5;
}
.ov-todo.tone-rose {
  --todo-accent: #e11d48;
  --todo-soft: rgba(244, 63, 94, 0.1);
}
.ov-todo.tone-amber {
  --todo-accent: #d97706;
  --todo-soft: rgba(245, 158, 11, 0.13);
}
.ov-todo.tone-indigo {
  --todo-accent: #4f46e5;
  --todo-soft: rgba(99, 102, 241, 0.11);
}
.ov-todo-icon {
  flex: none;
  width: 34px;
  height: 34px;
  border-radius: 10px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 16px;
  color: var(--todo-accent);
  background: var(--todo-soft);
}
.ov-todo-text {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 0;
}
.ov-todo-title {
  font-size: 14px;
  font-weight: 650;
  color: var(--wg-ink-800);
  line-height: 1.5;
}
.ov-todo-desc {
  font-size: 12px;
  color: var(--wg-ink-400);
  line-height: 1.5;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.ov-todo-count {
  flex: none;
  min-width: 30px;
  text-align: right;
  font-family: var(--wg-font-display);
  font-size: 21px;
  font-weight: 720;
  letter-spacing: -0.02em;
  color: var(--wg-ink-900);
  line-height: 1.1;
}
.ov-todo-arrow {
  flex: none;
  font-size: 13px;
  color: var(--wg-ink-300);
}

/* 机队 */
.ov-fleet-body {
  padding-top: 13px;
}
.ov-fleet-stats {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 8px;
}
.ov-fs {
  padding: 9px 10px;
  border-radius: 11px;
  background: #f7fafc;
  border: 1px solid #edf3f7;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.ov-fs-label {
  font-size: 12px;
  color: var(--wg-ink-500);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.ov-fs-value {
  font-family: var(--wg-font-display);
  font-size: 20px;
  font-weight: 720;
  letter-spacing: -0.02em;
  color: var(--wg-ink-900);
  line-height: 1.15;
}
.ov-fs-value i {
  font-style: normal;
  font-size: 12px;
  font-weight: 500;
  color: var(--wg-ink-400);
  margin-left: 2px;
}
.ov-fs-value.is-teal {
  color: var(--wg-teal-700);
}
.ov-fs-value.is-rose {
  color: #e11d48;
}
.ov-fleet-battery {
  margin-top: 11px;
}
.ov-fb-head {
  display: flex;
  justify-content: space-between;
  font-size: 12px;
  color: var(--wg-ink-500);
  margin-bottom: 5px;
}
.ov-fb-head b {
  color: var(--wg-ink-800);
  font-weight: 700;
}
.ov-fb-track {
  height: 7px;
  border-radius: 99px;
  background: #e8f1f4;
  overflow: hidden;
}
.ov-fb-track span {
  display: block;
  height: 100%;
  border-radius: 99px;
  background: linear-gradient(90deg, #2dd4bf, #0d9488);
  transition: width 0.5s ease;
}

@media (max-width: 1180px) {
  .ov-kpi-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .ov-grid {
    grid-template-columns: minmax(0, 1fr);
  }
  .ov-side {
    display: grid;
    grid-template-columns: 1fr 1fr;
    align-items: start;
  }
}
@media (max-width: 1023px) {
  .ov-hero {
    flex-direction: column;
    gap: 16px;
    padding: 22px 22px;
  }
  .ov-hero-pulse {
    width: 100%;
    align-self: stretch;
    display: grid;
    grid-template-columns: repeat(3, 1fr);
    gap: 4px;
    padding: 9px;
  }
  .ov-pulse-head {
    grid-column: 1 / -1;
  }
  .ov-pulse-row {
    flex-wrap: wrap;
    gap: 4px;
    justify-content: center;
    padding: 7px 5px;
  }
  .ov-pulse-label {
    flex: none;
    font-size: 12px;
  }
  .ov-pulse-arrow {
    display: none;
  }
  .ov-hero-decor {
    opacity: 0.4;
    right: -80px;
  }
}
@media (max-width: 767px) {
  .ov-hero {
    padding: 18px 16px;
    border-radius: 18px;
  }
  .ov-hero-title {
    font-size: 23px;
  }
  .ov-kpi-grid {
    gap: 10px;
  }
  .ov-side {
    display: flex;
    flex-direction: column;
  }
  .ovq-time {
    width: 50px;
  }
  .ovq-weight {
    display: none;
  }
  .ovq-arrow {
    display: none;
  }
  .ov-queue-foot {
    padding: 10px 16px 12px;
  }
  .ov-pulse-row {
    flex-direction: column;
    gap: 2px;
  }
  .ov-fleet-stats {
    grid-template-columns: repeat(3, 1fr);
  }
}
</style>
