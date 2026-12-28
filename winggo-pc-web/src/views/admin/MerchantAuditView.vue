<script setup lang="ts">
/**
 * 管理员 · 商家审核（契约 D-03 / D-04 / D-05）
 * 分页列表（状态/关键字筛选）→ 查看申请详情 → 通过 / 驳回（驳回必填审核意见）→ 刷新列表与计数。
 * 已通过 / 已驳回的申请只读展示，不提供再次审核入口。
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
  StarFilled,
} from '@element-plus/icons-vue'
import {
  auditAdminMerchant,
  getAdminMerchant,
  getAdminMerchants,
  getErrorMessage,
  type AuditStatus,
  type MerchantAuditPayload,
  type MerchantVO,
} from '@/api'
import AuditDecisionPanel from '@/components/AuditDecisionPanel.vue'
import EmptyState from '@/components/EmptyState.vue'
import ErrorState from '@/components/ErrorState.vue'
import PageHeader from '@/components/PageHeader.vue'
import PaginationBar from '@/components/PaginationBar.vue'
import SmartImage from '@/components/SmartImage.vue'
import StatusTag from '@/components/StatusTag.vue'
import { AUDIT_STATUS_OPTIONS, FALLBACK_LOGO_IMAGE } from '@/utils/constants'
import { formatDateTime, formatRating } from '@/utils/format'

const MERCHANT_QUICK_REMARKS = [
  '资料齐全，同意入驻',
  '证照信息不清晰，请补充后重新提交',
  '店铺地址与取餐点信息不一致，请核实后重提',
]

const route = useRoute()
const initialStatus = (() => {
  const raw = route.query.status
  return typeof raw === 'string' && ['PENDING', 'APPROVED', 'REJECTED'].includes(raw) ? (raw as AuditStatus) : ''
})()

const items = ref<MerchantVO[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(10)
const loading = ref(false)
const listError = ref('')
const listSeq = ref(0)

const filters = reactive<{ status: AuditStatus | ''; keyword: string }>({ status: initialStatus, keyword: '' })
const applied = reactive<{ status: AuditStatus | ''; keyword: string }>({ status: initialStatus, keyword: '' })
const counts = reactive<Record<string, number>>({ all: 0, PENDING: 0, APPROVED: 0, REJECTED: 0 })

const statCards = computed(() => [
  { key: 'all', label: '全部申请', desc: '所有入驻申请记录', icon: Shop, tone: 'indigo' },
  { key: 'PENDING', label: '待审核', desc: '等待平台审核', icon: Clock, tone: 'amber' },
  { key: 'APPROVED', label: '已通过', desc: '已升级为商家角色', icon: CircleCheck, tone: 'emerald' },
  { key: 'REJECTED', label: '已驳回', desc: '可修改资料重新提交', icon: CircleClose, tone: 'rose' },
])

const isFiltered = computed(() => !!applied.status || !!applied.keyword)

async function loadList(silent = false): Promise<void> {
  const seq = ++listSeq.value
  if (!silent) loading.value = true
  try {
    const res = await getAdminMerchants(
      {
        page: page.value,
        size: size.value,
        status: applied.status || undefined,
        keyword: applied.keyword.trim() || undefined,
      },
      { silent: true },
    )
    if (seq !== listSeq.value) return
    items.value = res.items
    total.value = res.total
    listError.value = ''
  } catch (err) {
    if (seq !== listSeq.value) return
    listError.value = getErrorMessage(err, '商家列表加载失败，请稍后重试')
  } finally {
    if (seq === listSeq.value) loading.value = false
  }
}

async function loadCounts(): Promise<void> {
  const requests = [
    getAdminMerchants({ page: 1, size: 1 }, { silent: true }),
    getAdminMerchants({ page: 1, size: 1, status: 'PENDING' }, { silent: true }),
    getAdminMerchants({ page: 1, size: 1, status: 'APPROVED' }, { silent: true }),
    getAdminMerchants({ page: 1, size: 1, status: 'REJECTED' }, { silent: true }),
  ]
  const results = await Promise.allSettled(requests)
  const keys = ['all', 'PENDING', 'APPROVED', 'REJECTED']
  results.forEach((result, index) => {
    if (result.status === 'fulfilled') counts[keys[index]] = result.value.total
  })
}

function handleSearch(): void {
  applied.status = filters.status
  applied.keyword = filters.keyword.trim()
  page.value = 1
  void loadList()
}

function applyStatus(key: string): void {
  filters.status = key === 'all' ? '' : (key as AuditStatus)
  handleSearch()
}

function resetFilters(): void {
  filters.status = ''
  filters.keyword = ''
  applied.status = ''
  applied.keyword = ''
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
}

/* ------------------------------ 审核抽屉 ------------------------------ */
const drawerVisible = ref(false)
const detailId = ref<number | null>(null)
const current = ref<MerchantVO | null>(null)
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
    const data = await getAdminMerchant(id, { silent: true })
    if (seq !== detailSeq) return
    current.value = data
  } catch (err) {
    if (seq !== detailSeq) return
    detailError.value = getErrorMessage(err, '商家申请详情加载失败，请稍后重试')
  } finally {
    if (seq === detailSeq) detailLoading.value = false
  }
}

function openDetail(row: MerchantVO): void {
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

async function handleAudit(payload: MerchantAuditPayload): Promise<void> {
  const target = current.value
  if (!target || auditing.value || target.status !== 'PENDING') return
  auditing.value = true
  try {
    const updated = await auditAdminMerchant(target.id, payload, { silent: true })
    current.value = updated
    ElMessage.success(
      payload.approved ? `已通过「${updated.shopName}」的入驻申请，商家可登录 PC 工作台` : `已驳回「${updated.shopName}」的入驻申请`,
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
})
</script>

<template>
  <div class="page audit-page">
    <PageHeader
      eyebrow="MERCHANT ONBOARDING · 商家审核"
      title="商家审核"
      description="审核消费者的商家入驻申请：通过后申请者角色升级为商家，可登录 PC 商家工作台；驳回必须填写审核意见。"
    >
      <template #actions>
        <el-button :icon="Refresh" :loading="loading" @click="refreshAll">刷新列表</el-button>
      </template>
    </PageHeader>

    <!-- 状态概览 -->
    <div class="audit-stats">
      <button
        v-for="card in statCards"
        :key="card.key"
        type="button"
        class="audit-stat"
        :class="[`tone-${card.tone}`, { 'is-active': (card.key === 'all' ? '' : card.key) === applied.status }]"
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
        <div class="filter-bar">
          <el-input
            v-model="filters.keyword"
            class="filter-grow"
            placeholder="搜索店铺名称 / 联系人 / 地址"
            :prefix-icon="Search"
            clearable
            @keyup.enter="handleSearch"
            @clear="handleSearch"
          />
          <el-select v-model="filters.status" class="filter-select" placeholder="审核状态" @change="handleSearch">
            <el-option label="全部状态" value="" />
            <el-option v-for="opt in AUDIT_STATUS_OPTIONS" :key="opt.value" :label="opt.label" :value="opt.value" />
          </el-select>
          <el-button type="primary" :icon="Search" @click="handleSearch">查询</el-button>
          <el-button :icon="RefreshLeft" @click="resetFilters">重置</el-button>
          <span class="filter-spacer"></span>
          <span class="filter-summary">共 <b class="num">{{ total }}</b> 条申请</span>
        </div>

        <div v-if="listError && items.length > 0" class="inline-alert is-warn audit-inline-warn">
          <el-icon><CircleClose /></el-icon>
          <span>{{ listError }}</span>
          <button type="button" class="link-text" @click="loadList()">重试</button>
        </div>

        <el-table v-loading="loading" :data="items" row-key="id" class="audit-table">
          <el-table-column label="商家" min-width="250">
            <template #default="{ row }">
              <button type="button" class="merchant-cell" @click="openDetail(row as MerchantVO)">
                <span class="merchant-logo">
                  <SmartImage :src="row.logoUrl" :alt="row.shopName" :fallback="FALLBACK_LOGO_IMAGE" />
                </span>
                <span class="merchant-main">
                  <span class="merchant-name">{{ row.shopName }}</span>
                  <span class="merchant-addr">{{ row.addressDetail || '未填写店铺地址' }}</span>
                </span>
              </button>
            </template>
          </el-table-column>
          <el-table-column label="联系人" min-width="150">
            <template #default="{ row }">
              <div class="cell-stack">
                <span class="cell-strong">{{ row.contactName || '—' }}</span>
                <span class="cell-sub num">{{ row.contactPhone || '—' }}</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="营业信息" min-width="150">
            <template #default="{ row }">
              <div class="cell-stack">
                <span class="cell-strong">{{ row.businessHours || '—' }}</span>
                <span class="cell-sub">取餐点 ({{ Math.round(row.pickupX) }}, {{ Math.round(row.pickupY) }})</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="申请时间" min-width="140">
            <template #default="{ row }">
              <div class="cell-stack">
                <span class="cell-strong num">{{ formatDateTime(row.createdAt, 'short') }}</span>
                <span class="cell-sub">{{ formatDateTime(row.createdAt, 'date') }}</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="审核状态" min-width="120">
            <template #default="{ row }">
              <div class="cell-stack">
                <StatusTag kind="audit" :value="row.status" :label="row.statusLabel" />
                <span v-if="row.status === 'REJECTED' && row.auditRemark" class="cell-reject-note" :title="row.auditRemark">已附驳回原因</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="124" fixed="right">
            <template #default="{ row }">
              <button
                v-if="row.status === 'PENDING'"
                type="button"
                class="text-action is-primary"
                @click="openDetail(row as MerchantVO)"
              >
                审核申请
              </button>
              <button v-else type="button" class="text-action is-muted" @click="openDetail(row as MerchantVO)">查看详情</button>
            </template>
          </el-table-column>

          <template #empty>
            <ErrorState
              v-if="listError"
              compact
              title="商家列表加载失败"
              :message="listError"
              :retrying="loading"
              @retry="loadList()"
            />
            <EmptyState
              v-else
              compact
              :title="isFiltered ? '没有找到匹配的商家申请' : '暂无商家入驻申请'"
              :description="isFiltered ? '可以尝试调整状态或关键字，或重置筛选后重新查询。' : '消费者在点餐平台提交商家入驻申请后，会进入这里等待审核。'"
            >
              <el-button v-if="isFiltered" size="small" @click="resetFilters">重置筛选</el-button>
            </EmptyState>
          </template>
        </el-table>

        <PaginationBar :page="page" :size="size" :total="total" unit="条" @change="handlePageChange" />
      </div>
    </section>

    <!-- 申请详情 / 审核抽屉 -->
    <el-drawer
      v-model="drawerVisible"
      :title="current?.status === 'PENDING' ? '商家入驻审核' : '商家申请详情'"
      size="min(660px, 100vw)"
      @closed="handleDrawerClosed"
    >
      <div class="audit-drawer-body">
        <template v-if="detailLoading && !current">
          <div class="ad-skeleton">
            <div class="sk" style="height: 104px; border-radius: 16px"></div>
            <div class="sk" style="height: 168px; border-radius: 16px"></div>
            <div class="sk" style="height: 210px; border-radius: 16px"></div>
          </div>
        </template>

        <ErrorState
          v-else-if="detailError && !current"
          title="申请详情加载失败"
          :message="detailError"
          :retrying="detailLoading"
          @retry="retryDetail"
        />

        <template v-else-if="current">
          <div class="ad-banner">
            <span class="ad-logo">
              <SmartImage :src="current.logoUrl" :alt="current.shopName" :fallback="FALLBACK_LOGO_IMAGE" />
            </span>
            <div class="ad-banner-main">
              <div class="ad-name-row">
                <h3 class="ad-name">{{ current.shopName }}</h3>
                <StatusTag kind="audit" :value="current.status" :label="current.statusLabel" />
              </div>
              <p class="ad-desc">{{ current.description || '商家暂未填写店铺简介。' }}</p>
              <div class="ad-chips">
                <span class="ad-chip"><el-icon><StarFilled /></el-icon>{{ formatRating(current.rating) }} 分 · {{ current.reviewCount }} 条评价</span>
                <span class="ad-chip"><el-icon><Dish /></el-icon>菜品 {{ current.dishCount }} 道</span>
                <span class="ad-chip"><el-icon><Clock /></el-icon>{{ current.businessHours || '营业时间未填写' }}</span>
              </div>
            </div>
          </div>

          <section class="ad-section">
            <h4 class="ad-section-title">申请信息</h4>
            <dl class="ad-grid">
              <div><dt>负责人</dt><dd>{{ current.contactName || '—' }}</dd></div>
              <div><dt>联系电话</dt><dd class="num">{{ current.contactPhone || '—' }}</dd></div>
              <div class="is-wide"><dt>店铺地址</dt><dd>{{ current.addressDetail || '—' }}</dd></div>
              <div><dt>营业时间</dt><dd>{{ current.businessHours || '—' }}</dd></div>
              <div><dt>取餐点坐标（0–1000）</dt><dd class="mono">X {{ current.pickupX }} · Y {{ current.pickupY }}</dd></div>
              <div><dt>申请提交时间</dt><dd>{{ formatDateTime(current.createdAt, 'minute') }}</dd></div>
              <div><dt>最近更新时间</dt><dd>{{ formatDateTime(current.updatedAt, 'minute') }}</dd></div>
              <div><dt>审核时间</dt><dd>{{ formatDateTime(current.auditedAt, 'minute') }}</dd></div>
            </dl>
            <div v-if="current.auditRemark" class="ad-remark" :class="{ 'is-rejected': current.status === 'REJECTED' }">
              <span class="ad-remark-label">审核意见</span>
              <span class="ad-remark-text">{{ current.auditRemark }}</span>
            </div>
          </section>

          <section class="ad-section">
            <div class="ad-section-head">
              <h4 class="ad-section-title">审核结果</h4>
              <span class="ad-section-note">{{ current.status === 'PENDING' ? '仅待审核状态可提交审核' : '已审核完成 · 只读' }}</span>
            </div>

            <AuditDecisionPanel
              v-if="current.status === 'PENDING'"
              ref="auditPanelRef"
              :busy="auditing"
              approve-text="通过入驻申请"
              reject-text="驳回入驻申请"
              approve-hint="通过后申请者角色升级为商家，可登录 PC 工作台"
              reject-hint="驳回必填审核意见，商家可修改后重新提交"
              :quick-remarks="MERCHANT_QUICK_REMARKS"
              @submit="handleAudit"
            />

            <div v-else class="ad-result" :class="current.status === 'APPROVED' ? 'is-approved' : 'is-rejected'">
              <span class="ad-result-icon" aria-hidden="true">
                <el-icon><CircleCheck v-if="current.status === 'APPROVED'" /><CircleClose v-else /></el-icon>
              </span>
              <div class="ad-result-text">
                <p class="ad-result-title">{{ current.status === 'APPROVED' ? '已通过入驻审核' : '已驳回入驻申请' }}</p>
                <p class="ad-result-desc">
                  审核时间：{{ formatDateTime(current.auditedAt, 'minute') }} · 审核意见：{{ current.auditRemark || '（未填写）' }}
                </p>
                <p class="ad-result-note">已审核完成的申请为只读状态，不可重复审核；商家可在点餐平台更新资料后重新提交。</p>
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

/* 状态概览 */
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

/* 列表 */
.audit-list-card {
  overflow: hidden;
}
.audit-toolbar {
  padding: 16px 20px 0;
}
.audit-toolbar .filter-bar {
  margin-bottom: 13px;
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
.merchant-cell {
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
.merchant-logo {
  flex: none;
  width: 42px;
  height: 42px;
  border-radius: 11px;
  overflow: hidden;
  box-shadow: 0 6px 14px -10px rgba(8, 50, 70, 0.5);
}
.merchant-main {
  display: flex;
  flex-direction: column;
  gap: 1px;
  min-width: 0;
}
.merchant-name {
  font-size: 14px;
  font-weight: 650;
  color: var(--wg-ink-900);
  line-height: 1.45;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.merchant-cell:hover .merchant-name {
  color: var(--wg-teal-700);
}
.merchant-addr {
  font-size: 12px;
  color: var(--wg-ink-500);
  line-height: 1.5;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 210px;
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
.ad-banner {
  display: flex;
  gap: 13px;
  padding: 14px;
  border-radius: 16px;
  background: #fff;
  border: 1px solid #e8eff5;
  box-shadow: 0 16px 34px -30px rgba(16, 36, 60, 0.4);
}
.ad-logo {
  flex: none;
  width: 72px;
  height: 72px;
  border-radius: 16px;
  overflow: hidden;
  box-shadow: 0 10px 20px -14px rgba(8, 50, 70, 0.5);
}
.ad-banner-main {
  flex: 1;
  min-width: 0;
}
.ad-name-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 7px;
}
.ad-name {
  font-size: 18px;
  font-weight: 750;
  color: var(--wg-ink-900);
  letter-spacing: -0.01em;
  line-height: 1.35;
}
.ad-desc {
  margin-top: 4px;
  font-size: 12px;
  line-height: 1.65;
  color: var(--wg-ink-600);
}
.ad-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 5px;
  margin-top: 8px;
}
.ad-chip {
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
  white-space: nowrap;
}
.ad-chip .el-icon {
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
.ad-grid > div {
  min-width: 0;
}
.ad-grid > div.is-wide {
  grid-column: 1 / -1;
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
  .audit-toolbar .filter-grow {
    flex: 1 1 100%;
    max-width: none;
  }
  .audit-toolbar .filter-select {
    flex: 1 1 130px;
    width: auto;
  }
  .audit-drawer-body {
    padding: 12px 12px 20px;
  }
  .ad-banner {
    flex-direction: column;
  }
  .ad-grid {
    grid-template-columns: 1fr;
  }
  .ad-logo {
    width: 56px;
    height: 56px;
    border-radius: 13px;
  }
}
</style>
