<script setup lang="ts">
/**
 * 管理员 · 菜品审核（契约 D-18 / D-19 / D-20）
 * 分页列表（关键字 / 商家 / 审核状态 / 上下架状态）→ 菜品详情 → 通过 / 驳回（驳回必填原因）；
 * 驳回后菜品自动下架，仅待审核菜品可审核；图片使用本地占位图并带失败兜底。
 */
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  CircleCheck,
  CircleClose,
  Clock,
  Dish,
  Refresh,
  RefreshLeft,
  Search,
  Shop,
} from '@element-plus/icons-vue'
import {
  auditAdminDish,
  getAdminDishes,
  getAdminDish,
  getAdminMerchants,
  getErrorMessage,
  type AuditStatus,
  type DishAuditPayload,
  type DishSaleStatus,
  type DishVO,
  type MerchantVO,
} from '@/api'
import AuditDecisionPanel from '@/components/AuditDecisionPanel.vue'
import EmptyState from '@/components/EmptyState.vue'
import ErrorState from '@/components/ErrorState.vue'
import PageHeader from '@/components/PageHeader.vue'
import PaginationBar from '@/components/PaginationBar.vue'
import SmartImage from '@/components/SmartImage.vue'
import StatusTag from '@/components/StatusTag.vue'
import {
  AUDIT_STATUS_OPTIONS,
  DISH_STATUS_OPTIONS,
  FALLBACK_DISH_IMAGE,
} from '@/utils/constants'
import { formatDateTime, formatGrams, formatMoney } from '@/utils/format'

const DISH_QUICK_REMARKS = [
  '菜品信息完整，同意上架',
  '图片与描述不够完整，请补充后重新提交',
  '价格或规格信息有误，请核对后重新提交',
]

const route = useRoute()
const initialAudit = (() => {
  const raw = route.query.auditStatus
  return typeof raw === 'string' && ['PENDING', 'APPROVED', 'REJECTED'].includes(raw) ? (raw as AuditStatus) : ''
})()
const initialSale = (() => {
  const raw = route.query.status
  return raw === 'ON_SALE' || raw === 'OFF_SALE' ? (raw as DishSaleStatus) : ''
})()
const initialKeyword = typeof route.query.keyword === 'string' ? route.query.keyword : ''

const items = ref<DishVO[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(10)
const loading = ref(false)
const listError = ref('')
let listSeq = 0

const filters = reactive<{ keyword: string; merchantId: number | ''; auditStatus: AuditStatus | ''; status: DishSaleStatus | '' }>({
  keyword: initialKeyword,
  merchantId: '',
  auditStatus: initialAudit,
  status: initialSale,
})
const applied = reactive<{ keyword: string; merchantId: number | ''; auditStatus: AuditStatus | ''; status: DishSaleStatus | '' }>({
  keyword: initialKeyword,
  merchantId: '',
  auditStatus: initialAudit,
  status: initialSale,
})
const counts = reactive<Record<string, number>>({ all: 0, PENDING: 0, APPROVED: 0, REJECTED: 0 })
const merchantOptions = ref<MerchantVO[]>([])

const statCards = computed(() => [
  { key: 'all', label: '全部菜品', desc: '平台未删除菜品', icon: Dish, tone: 'indigo' },
  { key: 'PENDING', label: '待审核', desc: '等待平台审核', icon: Clock, tone: 'amber' },
  { key: 'APPROVED', label: '已通过', desc: '可上架售卖', icon: CircleCheck, tone: 'emerald' },
  { key: 'REJECTED', label: '已驳回', desc: '已自动下架', icon: CircleClose, tone: 'rose' },
])

const isFiltered = computed(
  () => !!applied.keyword || applied.merchantId !== '' || !!applied.auditStatus || !!applied.status,
)

async function loadList(silent = false): Promise<void> {
  const seq = ++listSeq
  if (!silent) loading.value = true
  try {
    const res = await getAdminDishes(
      {
        page: page.value,
        size: size.value,
        keyword: applied.keyword.trim() || undefined,
        merchantId: applied.merchantId === '' ? undefined : applied.merchantId,
        auditStatus: applied.auditStatus || undefined,
        status: applied.status || undefined,
      },
      { silent: true },
    )
    if (seq !== listSeq) return
    items.value = res.items
    total.value = res.total
    listError.value = ''
  } catch (err) {
    if (seq !== listSeq) return
    listError.value = getErrorMessage(err, '菜品列表加载失败，请稍后重试')
  } finally {
    if (seq === listSeq) loading.value = false
  }
}

async function loadCounts(): Promise<void> {
  const results = await Promise.allSettled([
    getAdminDishes({ page: 1, size: 1 }, { silent: true }),
    getAdminDishes({ page: 1, size: 1, auditStatus: 'PENDING' }, { silent: true }),
    getAdminDishes({ page: 1, size: 1, auditStatus: 'APPROVED' }, { silent: true }),
    getAdminDishes({ page: 1, size: 1, auditStatus: 'REJECTED' }, { silent: true }),
  ])
  const keys = ['all', 'PENDING', 'APPROVED', 'REJECTED']
  results.forEach((result, index) => {
    if (result.status === 'fulfilled') counts[keys[index]] = result.value.total
  })
}

async function loadMerchantOptions(): Promise<void> {
  try {
    const res = await getAdminMerchants({ page: 1, size: 100 }, { silent: true })
    merchantOptions.value = res.items
  } catch {
    merchantOptions.value = []
  }
}

function handleSearch(): void {
  applied.keyword = filters.keyword.trim()
  applied.merchantId = filters.merchantId
  applied.auditStatus = filters.auditStatus
  applied.status = filters.status
  page.value = 1
  void loadList()
}

function applyStatus(key: string): void {
  filters.auditStatus = key === 'all' ? '' : (key as AuditStatus)
  handleSearch()
}

function resetFilters(): void {
  filters.keyword = ''
  filters.merchantId = ''
  filters.auditStatus = ''
  filters.status = ''
  applied.keyword = ''
  applied.merchantId = ''
  applied.auditStatus = ''
  applied.status = ''
  page.value = 1
  void loadList()
}

function handlePageChange(payload: { page: number; size: number }): void {
  page.value = payload.page
  size.value = payload.size
  void loadList()
}

function refreshAll(): void {
  void loadList()
  void loadCounts()
  void loadMerchantOptions()
}

function shortDesc(text: string, max = 24): string {
  const value = (text || '').trim()
  if (!value) return '暂无菜品描述'
  return value.length > max ? `${value.slice(0, max)}…` : value
}

/* ------------------------------ 审核抽屉 ------------------------------ */
const drawerVisible = ref(false)
const detailId = ref<number | null>(null)
const current = ref<DishVO | null>(null)
const detailLoading = ref(false)
const detailError = ref('')
const auditing = ref(false)
const auditPanelRef = ref<InstanceType<typeof AuditDecisionPanel> | null>(null)
let detailSeq = 0

async function loadDetail(id: number): Promise<void> {
  const seq = ++detailSeq
  detailLoading.value = true
  detailError.value = ''
  try {
    const data = await getAdminDish(id, { silent: true })
    if (seq !== detailSeq) return
    current.value = data
  } catch (err) {
    if (seq !== detailSeq) return
    detailError.value = getErrorMessage(err, '菜品详情加载失败，请稍后重试')
  } finally {
    if (seq === detailSeq) detailLoading.value = false
  }
}

function openDetail(row: DishVO): void {
  detailId.value = row.id
  current.value = null
  detailError.value = ''
  drawerVisible.value = true
  void loadDetail(row.id)
}

function retryDetail(): void {
  if (detailId.value !== null) void loadDetail(detailId.value)
}

function handleDrawerClosed(): void {
  detailSeq += 1
  current.value = null
  detailId.value = null
  detailError.value = ''
  auditing.value = false
  auditPanelRef.value = null
}

async function handleAudit(payload: DishAuditPayload): Promise<void> {
  const target = current.value
  if (!target || auditing.value || target.auditStatus !== 'PENDING') return
  auditing.value = true
  try {
    const updated = await auditAdminDish(target.id, payload, { silent: true })
    current.value = updated
    ElMessage.success(
      payload.approved ? `已通过「${updated.name}」的菜品审核，商家可上架售卖` : `已驳回「${updated.name}」的菜品审核（已自动下架）`,
    )
    await Promise.all([loadList(true), loadCounts()])
  } catch (err) {
    auditPanelRef.value?.setError(getErrorMessage(err, '审核提交失败，请稍后重试'))
  } finally {
    auditing.value = false
  }
}

onMounted(() => {
  void loadList()
  void loadCounts()
  void loadMerchantOptions()
})
</script>

<template>
  <div class="page audit-page">
    <PageHeader
      eyebrow="DISH REVIEW · 菜品审核"
      title="菜品审核"
      description="审核商家提交的菜品：通过后商家方可上架售卖；驳回必须填写原因，菜品将自动下架并退回商家修改重提。"
    >
      <template #actions>
        <el-button :icon="Refresh" :loading="loading" @click="refreshAll">刷新列表</el-button>
      </template>
    </PageHeader>

    <div class="audit-stats">
      <button
        v-for="card in statCards"
        :key="card.key"
        type="button"
        class="audit-stat"
        :class="[`tone-${card.tone}`, { 'is-active': (card.key === 'all' ? '' : card.key) === applied.auditStatus }]"
        @click="applyStatus(card.key)"
      >
        <span class="as-icon" aria-hidden="true"><el-icon><component :is="card.icon" /></el-icon></span>
        <span class="as-text">
          <span class="as-label">{{ card.label }}</span>
          <span class="as-desc">{{ card.desc }}</span>
        </span>
        <span class="as-count num">{{ counts[card.key] ?? 0 }}</span>
      </button>
    </div>

    <section class="surface-card audit-list-card">
      <div class="audit-toolbar">
        <div class="filter-bar dish-filter-bar">
          <el-input
            v-model="filters.keyword"
            class="filter-grow"
            placeholder="搜索菜品名称 / 描述"
            :prefix-icon="Search"
            clearable
            @keyup.enter="handleSearch"
            @clear="handleSearch"
          />
          <el-select v-model="filters.merchantId" class="filter-select" placeholder="所属商家" clearable @change="handleSearch">
            <el-option v-for="m in merchantOptions" :key="m.id" :label="m.shopName" :value="m.id" />
          </el-select>
          <el-select v-model="filters.auditStatus" class="filter-select" placeholder="审核状态" @change="handleSearch">
            <el-option label="全部审核状态" value="" />
            <el-option v-for="opt in AUDIT_STATUS_OPTIONS" :key="opt.value" :label="opt.label" :value="opt.value" />
          </el-select>
          <el-select v-model="filters.status" class="filter-select" placeholder="上下架状态" @change="handleSearch">
            <el-option label="全部上下架状态" value="" />
            <el-option v-for="opt in DISH_STATUS_OPTIONS" :key="opt.value" :label="opt.label" :value="opt.value" />
          </el-select>
          <el-button type="primary" :icon="Search" @click="handleSearch">查询</el-button>
          <el-button :icon="RefreshLeft" @click="resetFilters">重置</el-button>
        </div>
        <div class="dish-filter-summary">
          <span class="filter-summary">共 <b class="num">{{ total }}</b> 道菜品</span>
          <span v-if="isFiltered" class="dish-filtered-tip">已应用筛选条件，点击「重置」查看全部</span>
        </div>

        <div v-if="listError && items.length > 0" class="inline-alert is-warn audit-inline-warn">
          <el-icon><CircleClose /></el-icon>
          <span>{{ listError }}</span>
          <button type="button" class="link-text" @click="loadList()">重试</button>
        </div>

        <el-table v-loading="loading" :data="items" row-key="id" class="audit-table">
          <el-table-column label="菜品" min-width="270">
            <template #default="{ row }">
              <button type="button" class="dish-cell" @click="openDetail(row as DishVO)">
                <span class="dish-thumb">
                  <SmartImage :src="row.imageUrl" :alt="row.name" :fallback="FALLBACK_DISH_IMAGE" />
                </span>
                <span class="dish-main">
                  <span class="dish-name">{{ row.name }}</span>
                  <span class="dish-desc">{{ shortDesc(row.description) }}</span>
                </span>
              </button>
            </template>
          </el-table-column>
          <el-table-column label="商家 / 分类" min-width="160">
            <template #default="{ row }">
              <div class="cell-stack">
                <span class="cell-strong">{{ row.merchantName }}</span>
                <span class="cell-sub">{{ row.categoryName || '未分类' }}</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="价格 / 重量" min-width="120">
            <template #default="{ row }">
              <div class="cell-stack">
                <span class="cell-price num">{{ formatMoney(row.price) }}</span>
                <span class="cell-sub">{{ formatGrams(row.weightGrams) }} · 销量 {{ row.salesCount ?? 0 }}</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="上下架" min-width="100">
            <template #default="{ row }">
              <StatusTag kind="dish" :value="row.status" :label="row.statusLabel" />
            </template>
          </el-table-column>
          <el-table-column label="审核状态" min-width="130">
            <template #default="{ row }">
              <div class="cell-stack">
                <StatusTag kind="audit" :value="row.auditStatus" :label="row.auditLabel || undefined" />
                <span v-if="row.auditStatus === 'REJECTED' && row.auditRemark" class="cell-reject-note" :title="row.auditRemark">{{ shortDesc(row.auditRemark, 16) }}</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="更新时间" min-width="128">
            <template #default="{ row }">
              <div class="cell-stack">
                <span class="cell-strong num">{{ formatDateTime(row.updatedAt, 'short') }}</span>
                <span class="cell-sub">{{ formatDateTime(row.updatedAt, 'date') }}</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="124" fixed="right">
            <template #default="{ row }">
              <button v-if="row.auditStatus === 'PENDING'" type="button" class="text-action is-primary" @click="openDetail(row as DishVO)">审核菜品</button>
              <button v-else type="button" class="text-action is-muted" @click="openDetail(row as DishVO)">查看详情</button>
            </template>
          </el-table-column>

          <template #empty>
            <ErrorState v-if="listError" compact title="菜品列表加载失败" :message="listError" :retrying="loading" @retry="loadList()" />
            <EmptyState
              v-else
              compact
              :title="isFiltered ? '没有找到匹配的菜品' : '暂无待审核菜品'"
              :description="isFiltered ? '可以尝试调整商家、审核状态或关键字，或重置筛选后重新查询。' : '商家创建或修改菜品后会自动进入待审核状态，并在这里等待平台审核。'"
            >
              <el-button v-if="isFiltered" size="small" @click="resetFilters">重置筛选</el-button>
            </EmptyState>
          </template>
        </el-table>

        <PaginationBar :page="page" :size="size" :total="total" unit="道" @change="handlePageChange" />
      </div>
    </section>

    <el-drawer
      v-model="drawerVisible"
      :title="current?.auditStatus === 'PENDING' ? '菜品审核' : '菜品详情'"
      size="min(640px, 100vw)"
      @closed="handleDrawerClosed"
    >
      <div class="audit-drawer-body">
        <template v-if="detailLoading && !current">
          <div class="ad-skeleton">
            <div class="sk" style="height: 190px; border-radius: 16px"></div>
            <div class="sk" style="height: 150px; border-radius: 16px"></div>
            <div class="sk" style="height: 200px; border-radius: 16px"></div>
          </div>
        </template>

        <ErrorState
          v-else-if="detailError && !current"
          title="菜品详情加载失败"
          :message="detailError"
          :retrying="detailLoading"
          @retry="retryDetail"
        />

        <template v-else-if="current">
          <div class="dd-hero">
            <div class="dd-cover">
              <SmartImage :src="current.imageUrl" :alt="current.name" :fallback="FALLBACK_DISH_IMAGE" />
              <div class="dd-cover-badges">
                <StatusTag kind="audit" :value="current.auditStatus" :label="current.auditLabel || undefined" />
                <StatusTag kind="dish" :value="current.status" :label="current.statusLabel" />
              </div>
            </div>
            <div class="dd-hero-main">
              <h3 class="dd-name">{{ current.name }}</h3>
              <p class="dd-desc">{{ current.description || '商家暂未填写菜品描述。' }}</p>
              <div class="dd-price-row">
                <span class="dd-price num">{{ formatMoney(current.price) }}</span>
                <span class="dd-spec">规格 {{ formatGrams(current.weightGrams) }} / 份</span>
                <span class="dd-sales">销量 {{ current.salesCount ?? 0 }}</span>
              </div>
              <div class="dd-chips">
                <span class="dd-chip"><el-icon><Shop /></el-icon>{{ current.merchantName }}</span>
                <span class="dd-chip"><el-icon><Dish /></el-icon>{{ current.categoryName || '未分类' }}</span>
              </div>
            </div>
          </div>

          <section class="ad-section">
            <h4 class="ad-section-title">菜品信息</h4>
            <dl class="ad-grid">
              <div><dt>菜品 ID</dt><dd class="mono">#{{ current.id }}</dd></div>
              <div><dt>所属商家 ID</dt><dd class="mono">#{{ current.merchantId }}</dd></div>
              <div><dt>分类</dt><dd>{{ current.categoryName || '未分类' }}</dd></div>
              <div><dt>售价</dt><dd class="num">{{ formatMoney(current.price) }}</dd></div>
              <div><dt>重量</dt><dd>{{ formatGrams(current.weightGrams) }}</dd></div>
              <div><dt>销量</dt><dd class="num">{{ current.salesCount ?? 0 }} 份</dd></div>
              <div><dt>创建时间</dt><dd>{{ formatDateTime(current.createdAt, 'minute') }}</dd></div>
              <div><dt>最近更新</dt><dd>{{ formatDateTime(current.updatedAt, 'minute') }}</dd></div>
            </dl>
            <div v-if="current.auditRemark" class="ad-remark" :class="{ 'is-rejected': current.auditStatus === 'REJECTED' }">
              <span class="ad-remark-label">审核意见</span>
              <span class="ad-remark-text">{{ current.auditRemark }}</span>
            </div>
            <p class="dd-tip">修改菜品内容后，审核状态会重置为「待审核」并自动下架，需重新审核通过后才可上架。</p>
          </section>

          <section class="ad-section">
            <div class="ad-section-head">
              <h4 class="ad-section-title">审核结果</h4>
              <span class="ad-section-note">{{ current.auditStatus === 'PENDING' ? '仅待审核状态可提交审核' : '已审核完成 · 只读' }}</span>
            </div>

            <AuditDecisionPanel
              v-if="current.auditStatus === 'PENDING'"
              ref="auditPanelRef"
              :busy="auditing"
              approve-text="通过菜品审核"
              reject-text="驳回菜品审核"
              approve-hint="通过后商家可将菜品上架售卖"
              reject-hint="驳回必填原因，菜品将自动下架退回修改"
              :quick-remarks="DISH_QUICK_REMARKS"
              @submit="handleAudit"
            />

            <div v-else class="ad-result" :class="current.auditStatus === 'APPROVED' ? 'is-approved' : 'is-rejected'">
              <span class="ad-result-icon" aria-hidden="true">
                <el-icon><CircleCheck v-if="current.auditStatus === 'APPROVED'" /><CircleClose v-else /></el-icon>
              </span>
              <div class="ad-result-text">
                <p class="ad-result-title">{{ current.auditStatus === 'APPROVED' ? '已通过菜品审核' : '已驳回菜品审核' }}</p>
                <p class="ad-result-desc">
                  审核意见：{{ current.auditRemark || '（未填写）' }} · 当前{{ current.status === 'ON_SALE' ? '已上架' : '未上架（已下架）' }}
                </p>
                <p class="ad-result-note">已审核完成的菜品为只读状态，不可重复审核；商家修改菜品内容后将重新进入待审核。</p>
              </div>
            </div>
          </section>
        </template>
      </div>
    </el-drawer>
  </div>
</template>

<style scoped>
.audit-page {
  gap: 18px;
}
.audit-stats {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
}
.audit-stat {
  --as-accent: #4f46e5;
  --as-soft: rgba(99, 102, 241, 0.11);
  display: flex;
  align-items: center;
  gap: 11px;
  padding: 13px 14px;
  border-radius: 15px;
  border: 1px solid rgba(213, 225, 236, 0.72);
  background: #fff;
  box-shadow: var(--wg-shadow-card);
  text-align: left;
  font-family: inherit;
  cursor: pointer;
  transition:
    transform 0.18s ease,
    border-color 0.18s ease,
    box-shadow 0.18s ease;
  min-width: 0;
}
.audit-stat:hover {
  transform: translateY(-2px);
  border-color: #a7ddd7;
  box-shadow: var(--wg-shadow-lift);
}
.audit-stat.is-active {
  border-color: #4bb4aa;
  background: linear-gradient(150deg, #f3fcfb 0%, #fff 75%);
  box-shadow:
    0 0 0 2px rgba(20, 184, 166, 0.12),
    0 16px 32px -26px rgba(13, 148, 136, 0.7);
}
.audit-stat.tone-amber {
  --as-accent: #d97706;
  --as-soft: rgba(245, 158, 11, 0.14);
}
.audit-stat.tone-emerald {
  --as-accent: #059669;
  --as-soft: rgba(16, 185, 129, 0.12);
}
.audit-stat.tone-rose {
  --as-accent: #e11d48;
  --as-soft: rgba(244, 63, 94, 0.11);
}
.as-icon {
  flex: none;
  width: 36px;
  height: 36px;
  border-radius: 11px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 18px;
  color: var(--as-accent);
  background: var(--as-soft);
}
.as-text {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 1px;
}
.as-label {
  font-size: 13px;
  font-weight: 650;
  color: var(--wg-ink-700);
  line-height: 1.45;
  white-space: nowrap;
}
.as-desc {
  font-size: 12px;
  color: var(--wg-ink-400);
  line-height: 1.45;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.as-count {
  flex: none;
  font-family: var(--wg-font-display);
  font-size: 25px;
  font-weight: 800;
  letter-spacing: -0.02em;
  color: var(--wg-ink-900);
  line-height: 1.1;
}

.audit-list-card {
  overflow: hidden;
}
.audit-toolbar {
  padding: 16px 20px 0;
}
.audit-toolbar .filter-bar {
  margin-bottom: 8px;
}
.dish-filter-bar .filter-grow {
  flex: 1 1 190px;
  min-width: 170px;
  max-width: 240px;
}
.dish-filter-bar .filter-select {
  width: 148px;
}
.dish-filter-summary {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 4px 10px;
  margin-bottom: 11px;
}
.dish-filtered-tip {
  font-size: 12px;
  color: var(--wg-ink-400);
}
.audit-inline-warn {
  margin-bottom: 11px;
  font-size: 13px;
  padding: 8px 10px;
}
.audit-table {
  margin: 0 -20px;
  width: calc(100% + 40px);
}
.audit-table :deep(.el-table__inner-wrapper) {
  border-top: 1px solid #eef3f8;
}
.dish-cell {
  display: flex;
  align-items: center;
  gap: 10px;
  border: 0;
  background: transparent;
  padding: 0;
  text-align: left;
  cursor: pointer;
  font-family: inherit;
  max-width: 100%;
  min-width: 0;
}
.dish-thumb {
  flex: none;
  width: 58px;
  height: 44px;
  border-radius: 10px;
  overflow: hidden;
  box-shadow: 0 6px 14px -10px rgba(8, 50, 70, 0.45);
}
.dish-main {
  display: flex;
  flex-direction: column;
  gap: 1px;
  min-width: 0;
}
.dish-name {
  font-size: 14px;
  font-weight: 650;
  color: var(--wg-ink-900);
  line-height: 1.45;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.dish-cell:hover .dish-name {
  color: var(--wg-teal-700);
}
.dish-desc {
  font-size: 12px;
  color: var(--wg-ink-500);
  line-height: 1.5;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 200px;
}
.cell-stack {
  display: flex;
  flex-direction: column;
  gap: 1px;
  min-width: 0;
}
.cell-strong {
  font-size: 13px;
  font-weight: 600;
  color: var(--wg-ink-800);
  line-height: 1.5;
  white-space: nowrap;
}
.cell-price {
  font-size: 14px;
  font-weight: 700;
  color: var(--wg-ink-900);
  line-height: 1.45;
}
.cell-sub {
  font-size: 12px;
  color: var(--wg-ink-500);
  line-height: 1.5;
  white-space: nowrap;
}
.cell-reject-note {
  font-size: 12px;
  color: #be123c;
  line-height: 1.5;
}
.text-action.is-primary {
  padding: 5px 10px;
  border-radius: 8px;
  background: #ecfaf8;
  color: var(--wg-teal-800);
}
.text-action.is-primary:hover {
  background: #dbf6f2;
}

/* 抽屉 */
.audit-drawer-body {
  padding: 16px 20px 24px;
  display: flex;
  flex-direction: column;
  gap: 12px;
  background: #f7fafc;
  min-height: 100%;
}
.ad-skeleton {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.dd-hero {
  background: #fff;
  border: 1px solid #e8eff5;
  border-radius: 16px;
  overflow: hidden;
  box-shadow: 0 16px 34px -30px rgba(16, 36, 60, 0.4);
}
.dd-cover {
  position: relative;
  height: 180px;
  background: #edf4f8;
}
.dd-cover-badges {
  position: absolute;
  left: 12px;
  top: 12px;
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
}
.dd-cover-badges :deep(.status-tag) {
  box-shadow: 0 6px 14px -8px rgba(8, 28, 52, 0.4);
}
.dd-hero-main {
  padding: 13px 15px 14px;
}
.dd-name {
  font-size: 18px;
  font-weight: 750;
  color: var(--wg-ink-900);
  letter-spacing: -0.01em;
  line-height: 1.4;
}
.dd-desc {
  margin-top: 5px;
  font-size: 13px;
  line-height: 1.7;
  color: var(--wg-ink-600);
  word-break: break-word;
}
.dd-price-row {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 5px 12px;
  margin-top: 9px;
}
.dd-price {
  font-family: var(--wg-font-display);
  font-size: 23px;
  font-weight: 800;
  letter-spacing: -0.02em;
  color: var(--wg-teal-700);
  line-height: 1.2;
}
.dd-spec,
.dd-sales {
  font-size: 13px;
  color: var(--wg-ink-500);
}
.dd-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 5px;
  margin-top: 9px;
}
.dd-chip {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 600;
  color: var(--wg-ink-600);
  background: #f4f8fb;
  border: 1px solid #eaf0f5;
}
.dd-chip .el-icon {
  font-size: 12px;
  color: var(--wg-teal-600);
}
.ad-section {
  padding: 14px 15px 15px;
  border-radius: 16px;
  background: #fff;
  border: 1px solid #e8eff5;
}
.ad-section-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 11px;
}
.ad-section-head .ad-section-title {
  margin-bottom: 0;
}
.ad-section-title {
  font-size: 14px;
  font-weight: 700;
  color: var(--wg-ink-900);
  letter-spacing: 0.01em;
  margin-bottom: 11px;
}
.ad-section-note {
  font-size: 12px;
  color: var(--wg-ink-400);
}
.ad-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 10px 16px;
  margin: 0;
}
.ad-grid dt {
  font-size: 12px;
  color: var(--wg-ink-400);
  letter-spacing: 0.02em;
  margin-bottom: 2px;
}
.ad-grid dd {
  margin: 0;
  font-size: 13px;
  font-weight: 600;
  color: var(--wg-ink-800);
  line-height: 1.55;
  word-break: break-word;
}
.ad-remark {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  margin-top: 12px;
  padding: 9px 11px;
  border-radius: 10px;
  background: #f1faf9;
  border: 1px solid #d9efec;
  font-size: 12px;
  line-height: 1.65;
  color: #26565c;
}
.ad-remark.is-rejected {
  background: #fff5f6;
  border-color: #fbd9df;
  color: #8d1c35;
}
.ad-remark-label {
  flex: none;
  font-weight: 700;
  font-size: 12px;
}
.ad-remark-text {
  word-break: break-word;
}
.dd-tip {
  margin-top: 11px;
  padding-top: 10px;
  border-top: 1px dashed #e9eff5;
  font-size: 12px;
  line-height: 1.65;
  color: var(--wg-ink-400);
}
.ad-result {
  display: flex;
  align-items: flex-start;
  gap: 11px;
  padding: 12px 13px;
  border-radius: 13px;
  border: 1px solid #e2f0ec;
  background: #f4fbf9;
}
.ad-result.is-rejected {
  background: #fff6f8;
  border-color: #fbdde3;
}
.ad-result-icon {
  flex: none;
  width: 36px;
  height: 36px;
  border-radius: 10px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 19px;
  color: var(--wg-teal-700);
  background: #dcf5f1;
}
.ad-result.is-rejected .ad-result-icon {
  color: #be123c;
  background: #ffe4e9;
}
.ad-result-title {
  font-size: 14px;
  font-weight: 700;
  color: var(--wg-ink-900);
  line-height: 1.45;
}
.ad-result-desc {
  margin-top: 3px;
  font-size: 12px;
  line-height: 1.65;
  color: var(--wg-ink-600);
  word-break: break-word;
}
.ad-result-note {
  margin-top: 4px;
  font-size: 12px;
  line-height: 1.6;
  color: var(--wg-ink-400);
}

@media (max-width: 1100px) {
  .audit-stats {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
@media (max-width: 767px) {
  .audit-stat {
    padding: 11px 11px;
    gap: 8px;
  }
  .as-icon {
    width: 30px;
    height: 30px;
    font-size: 15px;
  }
  .as-desc {
    display: none;
  }
  .as-count {
    font-size: 21px;
  }
  .audit-toolbar {
    padding: 13px 13px 0;
  }
  .audit-table {
    margin: 0 -13px;
    width: calc(100% + 26px);
  }
  .dish-filter-bar .filter-grow {
    flex: 1 1 100%;
    max-width: none;
  }
  .dish-filter-bar .filter-select {
    flex: 1 1 130px;
    width: auto;
  }
  .audit-drawer-body {
    padding: 12px 12px 20px;
  }
  .dd-cover {
    height: 150px;
  }
  .ad-grid {
    grid-template-columns: 1fr;
  }
}
</style>
