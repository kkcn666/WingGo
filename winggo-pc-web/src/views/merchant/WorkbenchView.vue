<script setup lang="ts">
/**
 * 商家 · 接单工作台（契约 F-01 ~ F-05 / FR-02）
 * - 仅本店订单（接口已按登录商家隔离）：按状态 Tab + 订单号筛选
 * - WAIT_ACCEPT：接单 / 拒单（必填原因）；ACCEPTED：上报出餐；其他状态仅查看明细
 * - 展示订单明细、收货地址与备注：卡片展示摘要，订单详情抽屉展示完整 items / 地址 / 备注（后端返回脱敏字段）
 * - 操作防重复、成功刷新统计与列表；每 20 秒静默刷新，卸载 / 页面隐藏停止
 */
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  Bell,
  CircleCheck,
  Clock,
  Dish,
  Location,
  Promotion,
  Refresh,
  Search,
  Timer,
  View,
} from '@element-plus/icons-vue'
import {
  acceptMerchantOrder,
  getErrorMessage,
  getMerchantOrders,
  getMerchantOrderStats,
  readyMerchantOrder,
  rejectMerchantOrder,
  type MerchantOrderStatsVO,
  type OrderStatus,
  type OrderSummaryVO,
} from '@/api'
import EmptyState from '@/components/EmptyState.vue'
import ErrorState from '@/components/ErrorState.vue'
import OrderDetailDrawer from '@/components/OrderDetailDrawer.vue'
import PageHeader from '@/components/PageHeader.vue'
import PaginationBar from '@/components/PaginationBar.vue'
import SmartImage from '@/components/SmartImage.vue'
import StatCard from '@/components/StatCard.vue'
import StatusTag from '@/components/StatusTag.vue'
import { REJECT_QUICK_REASONS } from '@/utils/constants'
import {
  formatDateTime,
  formatMoney,
  formatWaitMinutes,
  formatWeight,
  initialOf,
  minutesSince,
} from '@/utils/format'

const router = useRouter()

const TABS: Array<{ value: OrderStatus | ''; label: string }> = [
  { value: '', label: '全部订单' },
  { value: 'WAIT_ACCEPT', label: '待接单' },
  { value: 'ACCEPTED', label: '备餐中' },
  { value: 'READY', label: '待派送' },
  { value: 'ASSIGNED', label: '已派单' },
  { value: 'DELIVERING', label: '配送中' },
  { value: 'DELIVERED', label: '已送达' },
  { value: 'COMPLETED', label: '已完成' },
  { value: 'CANCELLED', label: '已取消' },
  { value: 'EXCEPTION', label: '异常' },
]

const activeTab = ref<OrderStatus | ''>('')
const keywordInput = ref('')
const appliedKeyword = ref('')
const page = ref(1)
const size = ref(10)
const items = ref<OrderSummaryVO[]>([])
const total = ref(0)
const listLoading = ref(false)
const listError = ref('')
const statsLoading = ref(false)
const statsReady = ref(false)
const stats = reactive<MerchantOrderStatsVO>({
  total: 0,
  WAIT_ACCEPT: 0,
  ACCEPTED: 0,
  READY: 0,
  ASSIGNED: 0,
  DELIVERING: 0,
  DELIVERED: 0,
  COMPLETED: 0,
  CANCELLED: 0,
  EXCEPTION: 0,
})
const statsError = ref('')

const now = ref(new Date())
let listSeq = 0
let statsSeq = 0
let tickTimer: number | undefined
let pollTimer: number | undefined
let alive = true
let silentRefreshing = false

const detailVisible = ref(false)
const detailId = ref<number | null>(null)
const detailDrawerRef = ref<InstanceType<typeof OrderDetailDrawer> | null>(null)

const actioningId = ref<number | null>(null)
const actioningType = ref<'' | 'accept' | 'ready'>('')

const rejectVisible = ref(false)
const rejectTarget = ref<OrderSummaryVO | null>(null)
const rejectReason = ref('')
const rejectError = ref('')
const rejectSubmitting = ref(false)

const isBusy = computed(() => actioningId.value !== null || rejectSubmitting.value)

function tabCount(tab: OrderStatus | ''): string {
  if (!statsReady.value) return '–'
  if (tab === '') return String(stats.total ?? 0)
  return String(stats[tab] ?? 0)
}

const emptyTitle = computed(() => {
  if (appliedKeyword.value) return `没有找到订单号包含「${appliedKeyword.value}」的订单`
  if (activeTab.value === 'WAIT_ACCEPT') return '暂无待接单订单'
  if (activeTab.value === 'ACCEPTED') return '暂无备餐中的订单'
  if (activeTab.value === 'READY') return '暂无待派送订单'
  if (activeTab.value) return '当前状态下暂无订单'
  return '暂无订单'
})

const emptyDescription = computed(() => {
  if (appliedKeyword.value) return '请核对订单号，或清空关键字查看当前分类下的全部订单。'
  if (activeTab.value === 'WAIT_ACCEPT') return '顾客下单后会立即出现在这里，请保持关注并及时接单。'
  if (activeTab.value === 'ACCEPTED') return '接单后的订单会进入备餐中，备餐完成后请及时上报出餐。'
  if (activeTab.value) return '可以切换其他状态分类查看本店订单。'
  return '顾客在点餐平台下单后，订单会实时出现在接单工作台。'
})

function waitInfo(order: OrderSummaryVO): { text: string; urgent: boolean } | null {
  const stamp = now.value.getTime()
  if (order.status === 'WAIT_ACCEPT') {
    const minutes = minutesSince(order.createdAt, stamp)
    if (minutes === null) return null
    return { text: minutes < 1 ? '刚刚下单' : `等待 ${formatWaitMinutes(minutes)}`, urgent: minutes >= 10 }
  }
  if (order.status === 'ACCEPTED') {
    const minutes = minutesSince(order.acceptedAt, stamp)
    if (minutes === null) return null
    const target = 15
    if (minutes >= target) return { text: '备餐已超时，请核对订单', urgent: true }
    return { text: '建议出餐剩余 ' + (target - minutes) + ' 分钟', urgent: target - minutes <= 3 }
  }
  return null
}

async function loadStats(silent = false): Promise<void> {
  const seq = ++statsSeq
  if (!silent) statsLoading.value = true
  try {
    const data = await getMerchantOrderStats({ silent: true })
    if (seq !== statsSeq || !alive) return
    Object.assign(stats, data)
    statsReady.value = true
    statsError.value = ''
  } catch (err) {
    if (seq !== statsSeq) return
    statsError.value = getErrorMessage(err, '订单统计加载失败')
  } finally {
    if (seq === statsSeq) statsLoading.value = false
  }
}

async function loadList(silent = false, allowFallback = true): Promise<void> {
  const seq = ++listSeq
  if (!silent) listLoading.value = true
  try {
    const res = await getMerchantOrders(
      {
        page: page.value,
        size: size.value,
        status: activeTab.value || undefined,
        keyword: appliedKeyword.value || undefined,
      },
      { silent: true },
    )
    if (seq !== listSeq || !alive) return
    if (res.items.length === 0 && res.total > 0 && page.value > 1 && allowFallback) {
      page.value = Math.min(page.value - 1, res.pages || 1)
      void loadList(silent, false)
      return
    }
    items.value = res.items
    total.value = res.total
    listError.value = ''
  } catch (err) {
    if (seq !== listSeq) return
    listError.value = getErrorMessage(err, '订单列表加载失败，请稍后重试')
  } finally {
    if (seq === listSeq) listLoading.value = false
  }
}

function changeTab(value: OrderStatus | ''): void {
  if (activeTab.value === value) return
  activeTab.value = value
  page.value = 1
  void loadList()
}

function handleSearch(): void {
  appliedKeyword.value = keywordInput.value.trim()
  page.value = 1
  void loadList()
}

function clearKeyword(): void {
  keywordInput.value = ''
  appliedKeyword.value = ''
  page.value = 1
  void loadList()
}

function handlePageChange(payload: { page: number; size: number }): void {
  page.value = payload.page
  size.value = payload.size
  void loadList()
}

function refreshAll(): void {
  void loadStats()
  void loadList()
}

async function silentRefresh(): Promise<void> {
  if (!alive || document.hidden || silentRefreshing || isBusy.value || rejectVisible.value) return
  silentRefreshing = true
  try {
    await Promise.all([loadStats(true), loadList(true)])
  } finally {
    silentRefreshing = false
  }
}

/* ------------------------------ 订单明细 ------------------------------ */
function openDetail(order: OrderSummaryVO): void {
  detailId.value = order.id
  detailVisible.value = true
}

async function reloadOpenDetail(): Promise<void> {
  if (detailVisible.value && detailId.value !== null) {
    detailDrawerRef.value?.reload()
  }
}

async function refreshAfterAction(): Promise<void> {
  await Promise.all([loadStats(true), loadList(true)])
  await reloadOpenDetail()
}

/* ------------------------------ 接单 / 出餐 ------------------------------ */
async function handleAccept(order: OrderSummaryVO): Promise<void> {
  if (isBusy.value || order.status !== 'WAIT_ACCEPT') return
  try {
    await ElMessageBox.confirm(
      `确认接下订单 ${order.orderNo}？\n\n顾客：${order.customerNickname || '—'} · ${order.itemCount} 件 · ${formatMoney(order.totalAmount)}\n接单后请尽快备餐，备餐完成后上报出餐。`,
      '确认接单',
      { confirmButtonText: '确认接单', cancelButtonText: '再看看', type: 'info' },
    )
  } catch {
    return
  }
  actioningId.value = order.id
  actioningType.value = 'accept'
  try {
    await acceptMerchantOrder(order.id, { silent: true })
    ElMessage.success(`已接单：${order.orderNo}，请尽快备餐`)
    await refreshAfterAction()
  } catch (err) {
    ElMessage.error(getErrorMessage(err, '接单失败，请稍后重试'))
    await refreshAfterAction()
  } finally {
    actioningId.value = null
    actioningType.value = ''
  }
}

async function handleReady(order: OrderSummaryVO): Promise<void> {
  if (isBusy.value || order.status !== 'ACCEPTED') return
  try {
    await ElMessageBox.confirm(
      `确认已备餐完成并上报出餐？\n\n订单：${order.orderNo} · ${order.itemCount} 件 · ${formatMoney(order.totalAmount)}\n上报后订单进入「已出餐 · 待派单」，由调度中心分配无人机；该操作不可回退。`,
      '上报出餐',
      { confirmButtonText: '确认上报出餐', cancelButtonText: '还没好', type: 'warning' },
    )
  } catch {
    return
  }
  actioningId.value = order.id
  actioningType.value = 'ready'
  try {
    await readyMerchantOrder(order.id, { silent: true })
    ElMessage.success(`已上报出餐：${order.orderNo}，订单进入待派队列`)
    await refreshAfterAction()
  } catch (err) {
    ElMessage.error(getErrorMessage(err, '上报出餐失败，请稍后重试'))
    await refreshAfterAction()
  } finally {
    actioningId.value = null
    actioningType.value = ''
  }
}

/* ------------------------------ 拒单弹窗 ------------------------------ */
function openReject(order: OrderSummaryVO): void {
  if (isBusy.value) return
  rejectTarget.value = order
  rejectReason.value = ''
  rejectError.value = ''
  rejectSubmitting.value = false
  rejectVisible.value = true
}

function fillRejectReason(reason: string): void {
  rejectReason.value = reason
  rejectError.value = ''
}

async function submitReject(): Promise<void> {
  const target = rejectTarget.value
  if (!target || rejectSubmitting.value) return
  const reason = rejectReason.value.trim()
  if (!reason) {
    rejectError.value = '拒单必须填写原因（1–200 字），将展示给顾客'
    return
  }
  if (reason.length > 200) {
    rejectError.value = '拒单原因不能超过 200 字'
    return
  }
  rejectSubmitting.value = true
  rejectError.value = ''
  try {
    await rejectMerchantOrder(target.id, { reason }, { silent: true })
    rejectVisible.value = false
    ElMessage.success(`已拒单：${target.orderNo}，订单已取消并生成模拟退款`)
    await refreshAfterAction()
  } catch (err) {
    rejectError.value = getErrorMessage(err, '拒单失败，请稍后重试')
  } finally {
    rejectSubmitting.value = false
  }
}

function handleRejectDialogClosed(): void {
  rejectTarget.value = null
  rejectError.value = ''
  rejectSubmitting.value = false
}

onMounted(() => {
  alive = true
  void loadStats()
  void loadList()
  tickTimer = window.setInterval(() => {
    now.value = new Date()
  }, 30000)
  pollTimer = window.setInterval(() => {
    void silentRefresh()
  }, 20000)
})

onBeforeUnmount(() => {
  alive = false
  if (tickTimer !== undefined) window.clearInterval(tickTimer)
  if (pollTimer !== undefined) window.clearInterval(pollTimer)
  listSeq += 1
  statsSeq += 1
})
</script>

<template>
  <div class="page wb-page">
    <PageHeader
      eyebrow="ORDER DESK · 接单工作台"
      title="接单工作台"
      description="仅展示本店订单：待接单可接单 / 拒单（必填原因），已接单可上报出餐；每 20 秒静默刷新，新订单不漏接。"
    >
      <template #actions>
        <el-button :icon="Refresh" :loading="listLoading" @click="refreshAll">刷新订单</el-button>
        <el-button type="primary" plain :icon="Dish" @click="router.push('/merchant/dishes')">菜品管理</el-button>
      </template>
    </PageHeader>

    <div class="wb-stats">
      <StatCard label="待接单" :value="statsReady ? String(stats.WAIT_ACCEPT ?? 0) : '–'" suffix="单" hint="请尽快接单或拒单" :icon="Bell" tone="amber" :loading="statsLoading && !statsReady" />
      <StatCard label="备餐中" :value="statsReady ? String(stats.ACCEPTED ?? 0) : '–'" suffix="单" hint="备餐完成后上报出餐" :icon="Timer" tone="sky" :loading="statsLoading && !statsReady" />
      <StatCard label="待派送" :value="statsReady ? String(stats.READY ?? 0) : '–'" suffix="单" hint="已出餐 · 等待调度派单" :icon="Promotion" tone="teal" :loading="statsLoading && !statsReady" />
      <StatCard label="已完成" :value="statsReady ? String(stats.COMPLETED ?? 0) : '–'" suffix="单" :hint="statsReady ? `已取消 ${stats.CANCELLED ?? 0} · 异常 ${stats.EXCEPTION ?? 0}` : '历史累计订单'" :icon="CircleCheck" tone="emerald" :loading="statsLoading && !statsReady" />
    </div>

    <!-- 状态标签 -->
    <div class="wb-tabs-wrap">
      <div class="wb-tabs" role="tablist" aria-label="订单状态筛选">
        <button
          v-for="tabItem in TABS"
          :key="tabItem.value || 'all'"
          type="button"
          role="tab"
          class="wb-tab"
          :class="{ 'is-active': activeTab === tabItem.value }"
          :aria-selected="activeTab === tabItem.value"
          @click="changeTab(tabItem.value)"
        >
          <span>{{ tabItem.label }}</span>
          <span class="wb-tab-count num">{{ tabCount(tabItem.value) }}</span>
        </button>
      </div>
    </div>

    <div class="wb-toolbar">
      <div class="filter-bar">
        <el-input
          v-model="keywordInput"
          class="filter-grow"
          placeholder="按订单号搜索，如 WG202612200001"
          :prefix-icon="Search"
          clearable
          @keyup.enter="handleSearch"
          @clear="clearKeyword"
        />
        <el-button type="primary" :icon="Search" @click="handleSearch">搜索</el-button>
        <el-button v-if="appliedKeyword" :icon="Refresh" @click="clearKeyword">清空关键字</el-button>
        <span class="filter-spacer"></span>
        <span class="filter-summary">
          当前分类共 <b class="num">{{ total }}</b> 单
          <template v-if="statsError"> · 统计暂不可用</template>
        </span>
      </div>
    </div>

    <div v-if="listError && items.length > 0" class="inline-alert is-warn wb-inline-warn">
      <span>{{ listError }}</span>
      <button type="button" class="link-text" @click="loadList()">重试</button>
    </div>

    <section class="wb-list" aria-live="polite">
      <template v-if="listLoading && items.length === 0">
        <div v-for="n in 4" :key="n" class="wb-card wb-skeleton">
          <div class="wb-sk-top">
            <div class="sk sk-line" style="width: 32%; height: 13px"></div>
            <div class="sk sk-line" style="width: 16%"></div>
          </div>
          <div class="sk sk-line" style="width: 58%; height: 12px; margin-top: 14px"></div>
          <div class="wb-sk-items">
            <div class="sk" style="width: 68px; height: 52px; border-radius: 11px"></div>
            <div class="wb-sk-col">
              <div class="sk sk-line" style="width: 62%"></div>
              <div class="sk sk-line" style="width: 40%; height: 10px"></div>
            </div>
            <div class="sk sk-line" style="width: 66px; height: 16px"></div>
          </div>
        </div>
      </template>

      <div v-else-if="listError && items.length === 0" class="surface-card wb-state-card">
        <ErrorState title="订单列表加载失败" :message="listError" :retrying="listLoading" @retry="loadList()" />
      </div>

      <div v-else-if="items.length === 0" class="surface-card wb-state-card">
        <EmptyState :title="emptyTitle" :description="emptyDescription">
          <el-button v-if="appliedKeyword" size="small" @click="clearKeyword">清空关键字</el-button>
          <el-button v-else-if="activeTab" size="small" @click="changeTab('')">查看全部订单</el-button>
        </EmptyState>
      </div>

      <template v-else>
        <article v-for="order in items" :key="order.id" class="wb-card" :class="`is-${order.status.toLowerCase()}`">
          <header class="wb-card-head">
            <div class="wb-head-left">
              <span class="wb-no mono">{{ order.orderNo }}</span>
              <span class="wb-time">{{ formatDateTime(order.createdAt, 'short') }} 下单</span>
            </div>
            <StatusTag kind="order" :value="order.status" :label="order.statusLabel" />
          </header>

          <div class="wb-customer">
            <span class="wb-avatar" aria-hidden="true">{{ initialOf(order.customerNickname) }}</span>
            <div class="wb-cust-main">
              <div class="wb-cust-row">
                <span class="wb-cust-name">{{ order.customerNickname || '顾客' }}</span>
                <span class="wb-cust-meta">{{ order.itemCount }} 件 · {{ formatWeight(order.totalWeightGrams) }}</span>
              </div>
              <span class="wb-address">
                <el-icon><Location /></el-icon>
                <span class="wb-address-text">{{ order.receiverName }} · {{ order.receiverAddress }}</span>
              </span>
            </div>
            <span v-if="waitInfo(order)" class="wb-wait" :class="{ 'is-urgent': waitInfo(order)?.urgent }">
              <el-icon><Clock /></el-icon>{{ waitInfo(order)?.text }}
            </span>
          </div>

          <div class="wb-items">
            <span class="wb-cover">
              <SmartImage :src="order.coverImage" :alt="order.itemSummary || order.orderNo" />
            </span>
            <div class="wb-items-main">
              <span class="wb-summary">{{ order.itemSummary || `共 ${order.itemCount} 件商品` }}</span>
              <span class="wb-meta">
                商品 {{ order.itemCount }} 件 · {{ formatWeight(order.totalWeightGrams) }}
                <template v-if="order.droneCode"> · 执飞 <span class="mono">{{ order.droneCode }}</span></template>
                <template v-if="order.readyAt"> · {{ formatDateTime(order.readyAt, 'clock') }} 出餐</template>
              </span>
            </div>
            <div class="wb-price">
              <span class="wb-amount num">{{ formatMoney(order.totalAmount) }}</span>
              <span class="wb-price-note">模拟支付</span>
            </div>
          </div>

          <footer class="wb-card-foot">
            <div class="wb-foot-left">
              <button type="button" class="text-action is-muted" @click="openDetail(order)">
                <el-icon><View /></el-icon>查看明细
              </button>
              <span v-if="order.status === 'WAIT_ACCEPT'" class="wb-tip">请尽快接单，避免顾客久等</span>
              <span v-else-if="order.status === 'ACCEPTED'" class="wb-tip">备餐完成后请及时上报出餐</span>
              <span v-else-if="order.status === 'READY'" class="wb-tip">已出餐，等待调度中心派单</span>
              <span v-else-if="order.status === 'EXCEPTION'" class="wb-tip is-danger">订单异常，请联系调度中心处理</span>
              <span v-else-if="order.status === 'ASSIGNED'" class="wb-tip">调度已派单，无人机装餐中</span>
              <span v-else-if="order.status === 'DELIVERING'" class="wb-tip">无人机配送中，可查看明细了解进度</span>
            </div>
            <div class="wb-actions">
              <template v-if="order.status === 'WAIT_ACCEPT'">
                <el-button type="danger" plain :disabled="isBusy" @click="openReject(order)">拒单</el-button>
                <el-button
                  type="primary"
                  :loading="actioningId === order.id && actioningType === 'accept'"
                  :disabled="isBusy && !(actioningId === order.id && actioningType === 'accept')"
                  @click="handleAccept(order)"
                >
                  接单
                </el-button>
              </template>
              <template v-else-if="order.status === 'ACCEPTED'">
                <el-button
                  type="primary"
                  :icon="CircleCheck"
                  :loading="actioningId === order.id && actioningType === 'ready'"
                  :disabled="isBusy && !(actioningId === order.id && actioningType === 'ready')"
                  @click="handleReady(order)"
                >
                  上报出餐
                </el-button>
              </template>
            </div>
          </footer>
        </article>
      </template>
    </section>

    <section v-if="items.length > 0" class="surface-card wb-pagination-card">
      <PaginationBar :page="page" :size="size" :total="total" unit="单" @change="handlePageChange" />
    </section>

    <!-- 订单明细抽屉（只读，含完整 items / 备注 / 收货信息） -->
    <OrderDetailDrawer ref="detailDrawerRef" v-model="detailVisible" :order-id="detailId" mode="merchant" />

    <!-- 拒单弹窗 -->
    <el-dialog v-model="rejectVisible" title="拒单" width="520px" :close-on-click-modal="false" append-to-body @closed="handleRejectDialogClosed">
      <div class="reject-dialog">
        <div class="inline-alert is-warn">
          <el-icon><Bell /></el-icon>
          <span>拒单后订单将变为「已取消」并生成模拟退款编号，不可恢复；请填写顾客可见的拒单原因（1–200 字）。</span>
        </div>
        <div v-if="rejectTarget" class="reject-target">
          <span class="rt-no mono">{{ rejectTarget.orderNo }}</span>
          <span class="rt-meta">{{ rejectTarget.customerNickname || '顾客' }} · {{ rejectTarget.itemCount }} 件 · {{ formatMoney(rejectTarget.totalAmount) }} · {{ rejectTarget.itemSummary }}</span>
        </div>
        <div class="rd-field">
          <div class="rd-label-row">
            <label for="reject-reason" class="rd-label">拒单原因 <em>*</em></label>
            <span class="rd-count num">{{ rejectReason.trim().length }} / 200</span>
          </div>
          <el-input
            id="reject-reason"
            v-model="rejectReason"
            type="textarea"
            :rows="3"
            maxlength="200"
            placeholder="请填写拒单原因（必填，1–200 字），例如：食材售罄，无法出餐…"
            :disabled="rejectSubmitting"
            @input="rejectError = ''"
          />
          <p v-if="rejectError" class="rd-error" role="alert">{{ rejectError }}</p>
        </div>
        <div class="rd-quick">
          <span class="rd-quick-label">快捷原因</span>
          <button
            v-for="reason in REJECT_QUICK_REASONS"
            :key="reason"
            type="button"
            class="rd-chip"
            :class="{ 'is-on': rejectReason.trim() === reason }"
            :disabled="rejectSubmitting"
            @click="fillRejectReason(reason)"
          >
            {{ reason }}
          </button>
        </div>
      </div>
      <template #footer>
        <el-button :disabled="rejectSubmitting" @click="rejectVisible = false">取消</el-button>
        <el-button type="danger" :loading="rejectSubmitting" @click="submitReject">确认拒单</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.wb-page {
  gap: 16px;
}
.wb-stats {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 14px;
}

/* 状态标签 */
.wb-tabs-wrap {
  border-radius: 15px;
  background: #fff;
  border: 1px solid rgba(213, 225, 236, 0.72);
  box-shadow: var(--wg-shadow-card);
  padding: 7px;
  overflow-x: auto;
}
.wb-tabs {
  display: flex;
  align-items: center;
  gap: 4px;
  min-width: max-content;
}
.wb-tab {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 7px 11px;
  border: 0;
  border-radius: 10px;
  background: transparent;
  color: var(--wg-ink-600);
  font-size: 13px;
  font-weight: 600;
  font-family: inherit;
  cursor: pointer;
  white-space: nowrap;
  transition: all 0.18s ease;
}
.wb-tab:hover {
  background: #f4f9fb;
  color: var(--wg-ink-900);
}
.wb-tab.is-active {
  background: linear-gradient(120deg, #0fa497, #0c8b9d);
  color: #fff;
  box-shadow: 0 10px 20px -12px rgba(13, 148, 136, 0.85);
}
.wb-tab-count {
  min-width: 18px;
  height: 17px;
  padding: 0 5px;
  border-radius: 99px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 11px;
  font-weight: 700;
  color: var(--wg-ink-600);
  background: #eef3f7;
  line-height: 1;
}
.wb-tab.is-active .wb-tab-count {
  color: #fff;
  background: rgba(255, 255, 255, 0.22);
}

.wb-toolbar {
  padding: 0 2px;
}
.wb-toolbar .filter-grow {
  max-width: 320px;
}
.wb-inline-warn {
  font-size: 13px;
  padding: 8px 10px;
}

/* 订单卡片列表 */
.wb-list {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(410px, 1fr));
  gap: 12px;
  align-items: start;
}
.wb-state-card {
  grid-column: 1 / -1;
  overflow: hidden;
}
.wb-card {
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 9px;
  padding: 13px 14px 10px;
  border-radius: 17px;
  background: #fff;
  border: 1px solid rgba(213, 225, 236, 0.72);
  box-shadow: var(--wg-shadow-card);
  transition:
    box-shadow 0.2s ease,
    border-color 0.2s ease,
    transform 0.2s ease;
  overflow: hidden;
  min-width: 0;
}
.wb-card::before {
  content: '';
  position: absolute;
  left: 0;
  top: 14px;
  bottom: 14px;
  width: 3px;
  border-radius: 0 4px 4px 0;
  background: #dbe5ee;
}
.wb-card.is-wait_accept::before {
  background: linear-gradient(180deg, #fbbf24, #f59e0b);
}
.wb-card.is-accepted::before {
  background: linear-gradient(180deg, #38bdf8, #0284c7);
}
.wb-card.is-ready::before {
  background: linear-gradient(180deg, #2dd4bf, #0d9488);
}
.wb-card:hover {
  border-color: #b9e1dd;
  box-shadow: 0 22px 44px -32px rgba(13, 148, 136, 0.52);
}
.wb-card.is-wait_accept {
  background: linear-gradient(160deg, #fffdf8 0%, #ffffff 42%);
}
.wb-card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding-left: 5px;
}
.wb-head-left {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 3px 8px;
  min-width: 0;
}
.wb-no {
  font-size: 13px;
  font-weight: 650;
  color: var(--wg-ink-700);
  letter-spacing: 0.01em;
}
.wb-time {
  font-size: 12px;
  color: var(--wg-ink-400);
}
.wb-customer {
  display: flex;
  align-items: center;
  gap: 9px;
  padding-left: 5px;
}
.wb-avatar {
  flex: none;
  width: 34px;
  height: 34px;
  border-radius: 11px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 13px;
  font-weight: 700;
  color: #fff;
  background: linear-gradient(140deg, #2c6f88, #164e6d);
  box-shadow: inset 0 0 0 2px rgba(255, 255, 255, 0.22);
}
.wb-cust-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 1px;
}
.wb-cust-row {
  display: flex;
  align-items: baseline;
  gap: 7px;
  flex-wrap: wrap;
}
.wb-cust-name {
  font-size: 13px;
  font-weight: 700;
  color: var(--wg-ink-900);
  line-height: 1.45;
}
.wb-cust-meta {
  font-size: 12px;
  color: var(--wg-ink-400);
}
.wb-address {
  display: flex;
  align-items: flex-start;
  gap: 4px;
  font-size: 13px;
  color: var(--wg-ink-600);
  line-height: 1.5;
  min-width: 0;
}
.wb-address .el-icon {
  flex: none;
  margin-top: 2px;
  font-size: 13px;
  color: #9ab0c2;
}
.wb-address-text {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.wb-wait {
  flex: none;
  display: inline-flex;
  align-items: center;
  gap: 3px;
  padding: 3px 8px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 650;
  color: var(--wg-teal-700);
  background: #e8f9f6;
  border: 1px solid #cdeee9;
  white-space: nowrap;
}
.wb-wait.is-urgent {
  color: #b45309;
  background: #fff6e5;
  border-color: #f9e5c1;
}
.wb-wait .el-icon {
  font-size: 12px;
}
.wb-items {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 9px 10px;
  border-radius: 12px;
  background: #f8fbfc;
  border: 1px solid #edf3f7;
  margin-left: 5px;
}
.wb-cover {
  flex: none;
  width: 62px;
  height: 48px;
  border-radius: 10px;
  overflow: hidden;
  box-shadow: 0 6px 14px -10px rgba(8, 50, 70, 0.4);
}
.wb-items-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.wb-summary {
  font-size: 14px;
  font-weight: 650;
  color: var(--wg-ink-800);
  line-height: 1.5;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.wb-meta {
  font-size: 12px;
  color: var(--wg-ink-500);
  line-height: 1.5;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.wb-price {
  flex: none;
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 0;
}
.wb-amount {
  font-family: var(--wg-font-display);
  font-size: 17px;
  font-weight: 800;
  color: var(--wg-ink-900);
  letter-spacing: -0.02em;
  line-height: 1.3;
}
.wb-price-note {
  font-size: 11px;
  color: var(--wg-ink-400);
}
.wb-card-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
  padding: 3px 0 0 5px;
  min-height: 34px;
}
.wb-foot-left {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 4px 8px;
  min-width: 0;
  flex: 1;
}
.wb-foot-left .text-action {
  padding: 4px 6px;
  font-size: 13px;
}
.wb-tip {
  font-size: 12px;
  color: var(--wg-ink-400);
  line-height: 1.5;
}
.wb-tip.is-danger {
  color: #be123c;
}
.wb-actions {
  display: flex;
  align-items: center;
  gap: 7px;
  flex: none;
}
.wb-actions .el-button {
  height: 32px;
  padding: 0 13px;
  font-size: 14px;
  border-radius: 9px;
}

/* 骨架 */
.wb-skeleton {
  gap: 10px;
}
.wb-sk-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.wb-sk-items {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px;
  border-radius: 12px;
  background: #f8fbfc;
}
.wb-sk-col {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.wb-pagination-card {
  overflow: hidden;
}

/* 拒单弹窗 */
.reject-dialog {
  display: flex;
  flex-direction: column;
  gap: 11px;
}
.reject-target {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 9px 11px;
  border-radius: 11px;
  background: #f8fbfc;
  border: 1px solid #edf3f7;
}
.rt-no {
  font-size: 13px;
  font-weight: 650;
  color: var(--wg-ink-700);
}
.rt-meta {
  font-size: 13px;
  color: var(--wg-ink-600);
  line-height: 1.55;
  word-break: break-word;
}
.rd-label-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 5px;
}
.rd-label {
  font-size: 14px;
  font-weight: 650;
  color: var(--wg-ink-700);
}
.rd-label em {
  color: #e11d48;
  font-style: normal;
}
.rd-count {
  font-size: 12px;
  color: var(--wg-ink-400);
}
.rd-error {
  margin-top: 5px;
  font-size: 13px;
  color: #be123c;
  line-height: 1.5;
}
.rd-quick {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
}
.rd-quick-label {
  font-size: 12px;
  color: var(--wg-ink-500);
  margin-right: 2px;
}
.rd-chip {
  padding: 3px 9px;
  border-radius: 999px;
  border: 1px solid #e3ecf3;
  background: #fbfdfe;
  color: var(--wg-ink-600);
  font-size: 12px;
  font-weight: 500;
  font-family: inherit;
  cursor: pointer;
  transition: all 0.18s ease;
}
.rd-chip:hover:not(:disabled) {
  border-color: #a7ddd7;
  color: var(--wg-teal-700);
}
.rd-chip.is-on {
  background: #eafaf7;
  border-color: #8fd4cd;
  color: var(--wg-teal-800);
  font-weight: 600;
}

@media (max-width: 1100px) {
  .wb-stats {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
@media (max-width: 767px) {
  .wb-stats {
    gap: 10px;
  }
  .wb-stats :deep(.stat-card) {
    padding: 13px 12px 12px;
  }
  .wb-stats :deep(.sc-value) {
    font-size: 23px;
  }
  .wb-stats :deep(.sc-hint) {
    display: none;
  }
  .wb-list {
    grid-template-columns: 1fr;
  }
  .wb-toolbar .filter-grow {
    max-width: none;
  }
  .wb-card {
    padding: 12px 11px 9px;
  }
  .wb-items {
    margin-left: 0;
  }
  .wb-card-head,
  .wb-customer,
  .wb-card-foot {
    padding-left: 2px;
  }
  .wb-amount {
    font-size: 15px;
  }
  .wb-cover {
    width: 54px;
    height: 42px;
  }
}
</style>
