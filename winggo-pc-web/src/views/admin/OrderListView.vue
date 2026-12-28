<script setup lang="ts">
/**
 * 管理员 · 订单总览（契约 G-01 + E-03 / E-04）
 * 仅做查询与只读查看：订单号 / 状态 / 日期筛选 → 分页表格 → 订单详情抽屉（明细、金额、地址、时间线、配送信息）→ 轨迹追踪抽屉。
 * 不在本页直接修改订单状态；状态推进与异常处理统一在调度中心完成。
 */
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  Compass,
  Position,
  Refresh,
  RefreshLeft,
  Search,
  Tickets,
} from '@element-plus/icons-vue'
import {
  getAdminOrders,
  getErrorMessage,
  type OrderStatus,
  type OrderSummaryVO,
} from '@/api'
import EmptyState from '@/components/EmptyState.vue'
import ErrorState from '@/components/ErrorState.vue'
import OrderDetailDrawer from '@/components/OrderDetailDrawer.vue'
import PageHeader from '@/components/PageHeader.vue'
import PaginationBar from '@/components/PaginationBar.vue'
import StatusTag from '@/components/StatusTag.vue'
import TrackingDrawer from '@/components/TrackingDrawer.vue'
import { ORDER_STATUS_OPTIONS } from '@/utils/constants'
import { formatDateTime, formatMoney, formatWeight } from '@/utils/format'

const route = useRoute()
const router = useRouter()

const initialStatus = (() => {
  const raw = route.query.status
  return typeof raw === 'string' && ORDER_STATUS_OPTIONS.some((item) => item.value === raw) ? (raw as OrderStatus) : ''
})()
const initialKeyword = typeof route.query.keyword === 'string' ? route.query.keyword : ''

const items = ref<OrderSummaryVO[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(10)
const loading = ref(false)
const listError = ref('')
let listSeq = 0

const filters = reactive<{ keyword: string; status: OrderStatus | ''; dateRange: [string, string] | null }>({
  keyword: initialKeyword,
  status: initialStatus,
  dateRange: null,
})
const applied = reactive<{ keyword: string; status: OrderStatus | ''; dateRange: [string, string] | null }>({
  keyword: initialKeyword,
  status: initialStatus,
  dateRange: null,
})

const isFiltered = computed(() => !!applied.keyword || !!applied.status || !!applied.dateRange)

async function loadList(silent = false): Promise<void> {
  const seq = ++listSeq
  if (!silent) loading.value = true
  try {
    const res = await getAdminOrders(
      {
        page: page.value,
        size: size.value,
        keyword: applied.keyword.trim() || undefined,
        status: applied.status || undefined,
        dateFrom: applied.dateRange?.[0] || undefined,
        dateTo: applied.dateRange?.[1] || undefined,
      },
      { silent: true },
    )
    if (seq !== listSeq) return
    items.value = res.items
    total.value = res.total
    listError.value = ''
  } catch (err) {
    if (seq !== listSeq) return
    listError.value = getErrorMessage(err, '订单列表加载失败，请稍后重试')
  } finally {
    if (seq === listSeq) loading.value = false
  }
}

function handleSearch(): void {
  applied.keyword = filters.keyword.trim()
  applied.status = filters.status
  applied.dateRange = filters.dateRange ? [filters.dateRange[0], filters.dateRange[1]] : null
  page.value = 1
  void loadList()
}

function resetFilters(): void {
  filters.keyword = ''
  filters.status = ''
  filters.dateRange = null
  applied.keyword = ''
  applied.status = ''
  applied.dateRange = null
  page.value = 1
  void loadList()
}

function handlePageChange(payload: { page: number; size: number }): void {
  page.value = payload.page
  size.value = payload.size
  void loadList()
}

function hasTracking(row: OrderSummaryVO): boolean {
  return (
    !!row.taskId ||
    !!row.droneId ||
    ['ASSIGNED', 'DELIVERING', 'DELIVERED', 'COMPLETED', 'EXCEPTION'].includes(row.status)
  )
}

/* ------------------------------ 抽屉 ------------------------------ */
const detailVisible = ref(false)
const detailOrderId = ref<number | null>(null)
const trackingVisible = ref(false)
const trackingOrderId = ref<number | null>(null)

function openDetail(row: OrderSummaryVO): void {
  detailOrderId.value = row.id
  detailVisible.value = true
}

function openTracking(row: OrderSummaryVO): void {
  trackingOrderId.value = row.id
  trackingVisible.value = true
}

function handleTraceFromDetail(orderId: number): void {
  detailVisible.value = false
  trackingOrderId.value = orderId
  trackingVisible.value = true
}

onMounted(() => {
  void loadList()
})
// Calendar cells represent local dates. Compare them to Shanghai's business date.
function afterToday(day: Date): boolean {
  const now = new Date(Date.now() + 8 * 3600000)
  return Date.UTC(day.getFullYear(), day.getMonth(), day.getDate()) >
    Date.UTC(now.getUTCFullYear(), now.getUTCMonth(), now.getUTCDate())
}
</script>

<template>
  <div class="page order-page">
    <PageHeader
      eyebrow="ORDER LEDGER · 订单总览"
      title="订单总览"
      description="查看订单详情与配送轨迹。处理订单请前往调度中心。"
    >
      <template #actions>
        <el-button :icon="Refresh" :loading="loading" @click="loadList()">刷新订单</el-button>
        <el-button type="primary" plain :icon="Position" @click="router.push('/admin/dispatch')">前往调度中心</el-button>
      </template>
    </PageHeader>

    <section class="surface-card order-list-card">
      <div class="order-toolbar">
        <div class="filter-bar">
          <el-input
            v-model="filters.keyword"
            class="filter-grow"
            placeholder="搜索订单号，如 WG202612200001"
            :prefix-icon="Search"
            clearable
            @keyup.enter="handleSearch"
            @clear="handleSearch"
          />
          <el-select v-model="filters.status" class="filter-select" placeholder="订单状态" @change="handleSearch">
            <el-option label="全部订单状态" value="" />
            <el-option v-for="opt in ORDER_STATUS_OPTIONS" :key="opt.value" :label="opt.label" :value="opt.value" />
          </el-select>
          <el-date-picker
            v-model="filters.dateRange"
            type="daterange"
            :disabled-date="afterToday"
            value-format="YYYY-MM-DD"
            format="YYYY-MM-DD"
            range-separator="至"
            start-placeholder="下单开始日期"
            end-placeholder="下单结束日期"
            unlink-panels
            @change="handleSearch"
          />
          <el-button type="primary" :icon="Search" @click="handleSearch">查询</el-button>
          <el-button :icon="RefreshLeft" @click="resetFilters">重置</el-button>
          <span class="filter-spacer"></span>
          <span class="filter-summary">共 <b class="num">{{ total }}</b> 笔订单</span>
        </div>

        <div v-if="isFiltered" class="order-filter-tip">
          <span class="soft-pill is-teal">已应用筛选</span>
          <span v-if="applied.keyword">订单号含「{{ applied.keyword }}」</span>
          <span v-if="applied.status">状态：{{ ORDER_STATUS_OPTIONS.find((o) => o.value === applied.status)?.label }}</span>
          <span v-if="applied.dateRange">下单日期：{{ applied.dateRange[0] }} 至 {{ applied.dateRange[1] }}</span>
          <button type="button" class="link-text" @click="resetFilters">清除筛选</button>
        </div>

        <div v-if="listError && items.length > 0" class="inline-alert is-warn order-inline-warn">
          <el-icon><Tickets /></el-icon>
          <span>{{ listError }}</span>
          <button type="button" class="link-text" @click="loadList()">重试</button>
        </div>

        <el-table v-loading="loading" :data="items" row-key="id" class="order-table">
          <el-table-column label="订单号 / 下单时间" min-width="160">
            <template #default="{ row }">
              <div class="cell-stack">
                <button type="button" class="order-no-btn mono" @click="openDetail(row as OrderSummaryVO)">{{ row.orderNo }}</button>
                <span class="cell-sub">{{ formatDateTime(row.createdAt, 'minute') }}</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="商家 / 商品" min-width="164">
            <template #default="{ row }">
              <div class="cell-stack">
                <span class="cell-strong">{{ row.merchantName }}</span>
                <span class="cell-sub cell-ellipsis" :title="row.itemSummary">{{ row.itemSummary || `共 ${row.itemCount} 件商品` }}</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="用户" min-width="80">
            <template #default="{ row }">
              <span class="cell-strong">{{ row.customerNickname || '—' }}</span>
            </template>
          </el-table-column>
          <el-table-column label="金额" min-width="100" align="right">
            <template #default="{ row }">
              <div class="cell-stack is-right">
                <span class="cell-amount num">{{ formatMoney(row.totalAmount) }}</span>
                <span class="cell-sub">{{ formatWeight(row.totalWeightGrams) }} · {{ row.itemCount }} 件</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="状态" min-width="142">
            <template #default="{ row }">
              <StatusTag kind="order" :value="row.status" :label="row.statusLabel" />
            </template>
          </el-table-column>
          <el-table-column label="配送无人机" min-width="108">
            <template #default="{ row }">
              <div v-if="row.droneCode" class="cell-stack">
                <span class="cell-strong mono">{{ row.droneCode }}</span>
                <StatusTag v-if="row.taskStatus" kind="task" :value="row.taskStatus" size="sm" :dot="false" />
              </div>
              <span v-else class="cell-empty">未派单</span>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="130" fixed="right">
            <template #default="{ row }">
              <div class="row-actions">
                <button type="button" class="text-action" @click="openDetail(row as OrderSummaryVO)">详情</button>
                <button v-if="hasTracking(row as OrderSummaryVO)" type="button" class="text-action is-muted" @click="openTracking(row as OrderSummaryVO)">
                  <el-icon><Compass /></el-icon>轨迹
                </button>
              </div>
            </template>
          </el-table-column>

          <template #empty>
            <ErrorState v-if="listError" compact title="订单列表加载失败" :message="listError" :retrying="loading" @retry="loadList()" />
            <EmptyState
              v-else
              compact
              :title="isFiltered ? '没有找到符合条件的订单' : '暂无订单'"
              :description="isFiltered ? '可以尝试调整订单号、状态或日期范围，或重置筛选后重新查询。' : '消费者在点餐平台下单后，订单会实时出现在这里。'"
            >
              <el-button v-if="isFiltered" size="small" @click="resetFilters">重置筛选</el-button>
            </EmptyState>
          </template>
        </el-table>

        <PaginationBar :page="page" :size="size" :total="total" unit="笔" @change="handlePageChange" />
      </div>
    </section>

    <!-- 只读详情 / 轨迹追踪 -->
    <OrderDetailDrawer v-model="detailVisible" :order-id="detailOrderId" mode="admin" @trace="handleTraceFromDetail" />
    <TrackingDrawer v-model="trackingVisible" :order-id="trackingOrderId" />
  </div>
</template>

<style scoped>
.order-page {
  gap: 18px;
}
.order-list-card {
  overflow: hidden;
}
.order-toolbar {
  padding: 16px 20px 0;
}
.order-toolbar .filter-bar {
  margin-bottom: 10px;
}
.order-toolbar :deep(.el-date-editor) {
  width: 264px;
}
.order-filter-tip {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 5px 10px;
  padding: 7px 10px;
  margin-bottom: 10px;
  border-radius: 10px;
  background: #f6fbfb;
  border: 1px dashed #d7ecea;
  font-size: 12px;
  color: var(--wg-ink-500);
}
.order-filter-tip .link-text {
  font-size: 12px;
  margin-left: auto;
}
.order-inline-warn {
  margin-bottom: 11px;
  font-size: 13px;
  padding: 8px 10px;
}
.order-table {
  margin: 0 -20px;
  width: calc(100% + 40px);
}
.order-table :deep(.el-table__inner-wrapper) {
  border-top: 1px solid #eef3f8;
}
.cell-stack {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 2px;
  min-width: 0;
}
.cell-stack.is-right {
  align-items: flex-end;
}
.cell-strong {
  font-size: 13px;
  font-weight: 600;
  color: var(--wg-ink-800);
  line-height: 1.5;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 100%;
}
.cell-sub {
  font-size: 12px;
  color: var(--wg-ink-500);
  line-height: 1.5;
  white-space: nowrap;
}
.cell-ellipsis {
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
}
.cell-amount {
  font-size: 14px;
  font-weight: 700;
  color: var(--wg-ink-900);
  letter-spacing: -0.01em;
  white-space: nowrap;
}
.cell-empty {
  font-size: 13px;
  color: var(--wg-ink-400);
}
.order-no-btn {
  padding: 0;
  border: 0;
  background: transparent;
  font-family: var(--wg-font-mono);
  font-size: 13px;
  font-weight: 600;
  color: var(--wg-teal-700);
  cursor: pointer;
  letter-spacing: -0.01em;
  line-height: 1.5;
  white-space: nowrap;
}
.order-no-btn:hover {
  text-decoration: underline;
  text-underline-offset: 3px;
}
.row-actions {
  display: flex;
  align-items: center;
  gap: 2px;
  flex-wrap: nowrap;
}
.row-actions .text-action {
  padding: 5px 4px;
  font-size: 13px;
}
.row-actions .el-icon {
  font-size: 12px;
}
.text-action {
  display: inline-flex;
  align-items: center;
  gap: 3px;
}

@media (max-width: 767px) {
  .order-toolbar {
    padding: 13px 13px 0;
  }
  .order-table {
    margin: 0 -13px;
    width: calc(100% + 26px);
  }
  .order-toolbar .filter-grow {
    flex: 1 1 100%;
    max-width: none;
  }
  .order-toolbar .filter-select {
    flex: 1 1 140px;
    width: auto;
  }
  .order-toolbar :deep(.el-date-editor) {
    width: 100%;
  }
  .order-filter-tip .link-text {
    margin-left: 0;
  }
}
</style>
