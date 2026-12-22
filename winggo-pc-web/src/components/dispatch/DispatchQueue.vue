<script setup lang="ts">
/**
 * 调度队列面板：待派（READY）/ 进行中（ASSIGNED/DELIVERING/DELIVERED）/ 异常（EXCEPTION）
 * 数据来自 G-02 / G-03 / G-01，由父级轮询刷新；本组件只负责展示、切换 Tab 与选择订单。
 */
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { Clock, Refresh, Tickets, WarningFilled } from '@element-plus/icons-vue'
import type { OrderSummaryVO } from '@/api/types'
import EmptyState from '@/components/EmptyState.vue'
import ErrorState from '@/components/ErrorState.vue'
import StatusTag from '@/components/StatusTag.vue'
import type { DispatchQueueTab } from '@/utils/constants'
import { formatDateTime, formatMoney, formatWaitMinutes, formatWaitingSince, formatWeight, minutesSince } from '@/utils/format'

const props = withDefaults(
  defineProps<{
    pending: OrderSummaryVO[]
    active: OrderSummaryVO[]
    exceptions: OrderSummaryVO[]
    tab: DispatchQueueTab
    selectedId: number | null
    loading: boolean
    error: string
    lastUpdated: string
  }>(),
  { lastUpdated: '' },
)

const emit = defineEmits<{
  (event: 'update:tab', tab: DispatchQueueTab): void
  (event: 'select', order: OrderSummaryVO): void
  (event: 'refresh'): void
}>()

const now = ref(new Date())
let tickTimer: number | undefined

onMounted(() => {
  tickTimer = window.setInterval(() => {
    now.value = new Date()
  }, 30000)
})

onBeforeUnmount(() => {
  if (tickTimer !== undefined) window.clearInterval(tickTimer)
})

const counts = computed(() => ({
  pending: props.pending.length,
  active: props.active.length,
  exception: props.exceptions.length,
}))

const tabs: Array<{ key: DispatchQueueTab; label: string; tone: string }> = [
  { key: 'pending', label: '待派订单', tone: 'teal' },
  { key: 'active', label: '进行中', tone: 'sky' },
  { key: 'exception', label: '异常', tone: 'rose' },
]

const list = computed<OrderSummaryVO[]>(() => {
  if (props.tab === 'pending') return props.pending
  if (props.tab === 'active') return props.active
  return props.exceptions
})

const emptyConfig = computed(() => {
  if (props.tab === 'pending') {
    return { title: '暂无待派订单', description: '商家上报出餐后，订单会进入待派队列；队列每 5 秒自动同步。' }
  }
  if (props.tab === 'active') {
    return { title: '暂无进行中的配送', description: '派单成功后，配送任务会在这里出现，可查看实时航迹并手动推进状态。' }
  }
  return { title: '暂无异常订单', description: '在待派或进行中订单中登记异常后，会进入这里等待恢复或关闭。' }
})

function waitInfo(order: OrderSummaryVO): { text: string; tone: 'normal' | 'warn' | 'danger'; urgent: boolean } {
  const stamp = now.value.getTime()
  if (props.tab === 'pending') {
    const minutes = minutesSince(order.readyAt, stamp)
    if (minutes === null) return { text: '等待派单', tone: 'normal', urgent: false }
    return {
      text: minutes < 1 ? '刚刚出餐' : `等待 ${formatWaitMinutes(minutes)}`,
      tone: minutes >= 10 ? 'danger' : minutes >= 5 ? 'warn' : 'normal',
      urgent: minutes >= 5,
    }
  }
  if (props.tab === 'active') {
    const minutes = minutesSince(order.assignedAt, stamp)
    return { text: minutes === null ? '配送进行中' : `已派单 ${formatWaitMinutes(minutes)}`, tone: 'normal', urgent: false }
  }
  const minutes = minutesSince(order.exceptionAt, stamp)
  return { text: minutes === null ? '异常待处理' : `已登记 ${formatWaitMinutes(minutes)}`, tone: 'warn', urgent: false }
}

function select(order: OrderSummaryVO): void {
  emit('select', order)
}
</script>

<template>
  <section class="queue-panel surface-card" aria-label="调度队列">
    <header class="qp-head">
      <div class="qp-heading">
        <span class="qp-icon" aria-hidden="true"><el-icon><Tickets /></el-icon></span>
        <div>
          <h2 class="qp-title">调度队列</h2>
          <p class="qp-sub" title="每 5 秒自动同步">
            <span class="live-dot"></span>
            {{ lastUpdated || '每 5 秒自动同步' }}
          </p>
        </div>
      </div>
      <button type="button" class="qp-refresh" :class="{ 'is-loading': loading }" aria-label="刷新调度队列" title="刷新队列" @click="emit('refresh')">
        <el-icon><Refresh /></el-icon>
      </button>
    </header>

    <div class="qp-tabs" role="tablist" aria-label="调度队列分类">
      <button
        v-for="t in tabs"
        :key="t.key"
        type="button"
        role="tab"
        class="qp-tab"
        :class="[`tone-${t.tone}`, { 'is-active': tab === t.key }]"
        :aria-selected="tab === t.key"
        @click="emit('update:tab', t.key)"
      >
        <span class="qp-tab-label">{{ t.label }}</span>
        <span class="qp-tab-count num">{{ counts[t.key] }}</span>
      </button>
    </div>

    <div class="qp-list" role="tabpanel">
      <!-- 首次加载骨架 -->
      <template v-if="loading && list.length === 0">
        <div v-for="n in 4" :key="n" class="qp-skeleton">
          <div class="sk sk-line" style="width: 48%"></div>
          <div class="sk sk-line" style="width: 72%; height: 14px; margin-top: 10px"></div>
          <div class="sk sk-line" style="width: 56%; height: 10px; margin-top: 9px"></div>
          <div class="qp-sk-foot">
            <div class="sk sk-line" style="width: 28%; height: 10px"></div>
            <div class="sk sk-line" style="width: 22%; height: 10px"></div>
          </div>
        </div>
      </template>

      <ErrorState
        v-else-if="error && list.length === 0"
        compact
        title="队列加载失败"
        :message="error"
        :retrying="loading"
        @retry="emit('refresh')"
      />

      <EmptyState v-else-if="list.length === 0" compact :title="emptyConfig.title" :description="emptyConfig.description" />

      <template v-else>
        <div v-if="error" class="inline-alert is-warn qp-warn">
          <el-icon><WarningFilled /></el-icon>
          <span>{{ error }}</span>
        </div>
        <button
          v-for="order in list"
          :key="order.id"
          type="button"
          class="queue-item"
          :class="{ 'is-active': selectedId === order.id }"
          :aria-pressed="selectedId === order.id"
          @click="select(order)"
        >
          <span class="qi-top">
            <span class="qi-no mono">{{ order.orderNo }}</span>
            <StatusTag kind="order" :value="order.status" :label="order.statusLabel" size="sm" />
          </span>
          <span class="qi-merchant">
            <span class="qi-merchant-name">{{ order.merchantName }}</span>
            <span class="qi-amount num">{{ formatMoney(order.totalAmount) }}</span>
          </span>
          <span class="qi-summary">{{ order.itemSummary || `共 ${order.itemCount} 件商品` }}</span>
          <span class="qi-dest">
            <span class="qi-dest-label">送至</span>
            <span class="qi-dest-text">{{ order.receiverAddress }}</span>
          </span>
          <span class="qi-foot">
            <span class="qi-wait" :class="`is-${waitInfo(order).tone}`">
              <el-icon><Clock /></el-icon>
              {{ waitInfo(order).text }}
            </span>
            <span class="qi-meta">
              <span>{{ formatWeight(order.totalWeightGrams) }}</span>
              <span class="qi-dot">·</span>
              <span>{{ order.itemCount }} 件</span>
            </span>
          </span>
          <span v-if="tab === 'active' && order.droneCode" class="qi-drone">
            <span class="qi-drone-code mono">{{ order.droneCode }}</span>
            <StatusTag v-if="order.taskStatus" kind="task" :value="order.taskStatus" :label="order.taskStatus" size="sm" :dot="false" />
            <span v-if="order.assignedAt" class="qi-assigned">{{ formatDateTime(order.assignedAt, 'clock') }} 派单</span>
          </span>
          <span v-if="tab === 'exception'" class="qi-exception">
            <el-icon><WarningFilled /></el-icon>
            <span>点击查看异常原因并处理</span>
            <span v-if="order.exceptionAt" class="qi-exc-time">{{ formatWaitingSince(order.exceptionAt, now) }}</span>
          </span>
          <span v-if="tab === 'pending'" class="qi-ready">
            <span class="qi-ready-dot"></span>
            {{ order.readyAt ? `${formatDateTime(order.readyAt, 'clock')} 出餐` : '已出餐' }} · 等待派单
          </span>
        </button>
      </template>
    </div>

    <footer class="qp-foot">
      <span v-if="tab === 'pending'">按出餐时间升序 · 先出餐先派单</span>
      <span v-else-if="tab === 'active'">按派单时间升序 · 每 2 秒刷新追踪</span>
      <span v-else>异常订单：仅可恢复为待派单或关闭取消</span>
    </footer>
  </section>
</template>

<style scoped>
.queue-panel {
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.qp-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 17px 16px 12px;
}
.qp-heading {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}
.qp-icon {
  flex: none;
  width: 36px;
  height: 36px;
  border-radius: 11px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 18px;
  color: var(--wg-teal-700);
  background: linear-gradient(140deg, rgba(20, 184, 166, 0.15), rgba(56, 189, 248, 0.1));
}
.qp-title {
  font-size: 16px;
  font-weight: 750;
  color: var(--wg-ink-900);
  letter-spacing: -0.01em;
  line-height: 1.35;
}
.qp-sub {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 3px;
  font-size: 12px;
  color: var(--wg-ink-500);
  white-space: nowrap;
}
.qp-sub .live-dot {
  width: 6px;
  height: 6px;
}
.qp-refresh {
  flex: none;
  width: 34px;
  height: 34px;
  border-radius: 10px;
  border: 1px solid #e5edf5;
  background: #fbfdfe;
  color: var(--wg-ink-500);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 15px;
  cursor: pointer;
  transition: all 0.18s ease;
}
.qp-refresh:hover {
  color: var(--wg-teal-700);
  border-color: #c2e5e1;
  background: #f3fbfa;
}
.qp-refresh.is-loading .el-icon {
  animation: wg-spin 0.9s linear infinite;
}

.qp-tabs {
  display: flex;
  gap: 5px;
  margin: 0 14px 10px;
  padding: 4px;
  border-radius: 12px;
  background: #f3f7fa;
  border: 1px solid #eaf0f5;
}
.qp-tab {
  flex: 1;
  min-width: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 5px;
  padding: 7px 4px;
  border: 0;
  border-radius: 9px;
  background: transparent;
  color: var(--wg-ink-600);
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
  white-space: nowrap;
  transition: all 0.18s ease;
}
.qp-tab:hover {
  color: var(--wg-ink-900);
}
.qp-tab.is-active {
  background: #fff;
  color: var(--wg-ink-900);
  box-shadow: 0 4px 10px -6px rgba(16, 36, 60, 0.28);
}
.qp-tab-count {
  min-width: 18px;
  height: 18px;
  padding: 0 5px;
  border-radius: 999px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  font-weight: 700;
  background: #e8eef4;
  color: var(--wg-ink-600);
  line-height: 1;
}
.qp-tab.is-active.tone-teal .qp-tab-count {
  background: #d9f5f1;
  color: var(--wg-teal-800);
}
.qp-tab.is-active.tone-sky .qp-tab-count {
  background: #e2f2fd;
  color: #0369a1;
}
.qp-tab.is-active.tone-rose .qp-tab-count {
  background: #ffe8ed;
  color: #be123c;
}

.qp-list {
  flex: 1;
  min-height: 140px;
  max-height: max(380px, calc(100vh - 368px));
  overflow-y: auto;
  padding: 0 10px 8px;
  display: flex;
  flex-direction: column;
  gap: 7px;
}
.qp-warn {
  margin: 0 2px 2px;
  font-size: 13px;
  padding: 8px 10px;
}
.qp-skeleton {
  padding: 13px 12px 12px;
  border-radius: 13px;
  background: #fbfdfe;
  border: 1px solid #eef3f8;
}
.qp-sk-foot {
  display: flex;
  justify-content: space-between;
  margin-top: 11px;
}

.queue-item {
  position: relative;
  flex: none;
  display: flex;
  flex-direction: column;
  gap: 4px;
  width: 100%;
  padding: 11px 12px 10px;
  border-radius: 13px;
  border: 1px solid #e9eff5;
  background: #fbfdfe;
  text-align: left;
  cursor: pointer;
  transition:
    border-color 0.18s ease,
    background 0.18s ease,
    box-shadow 0.18s ease;
  overflow: hidden;
}
.queue-item:hover {
  border-color: #bfe3df;
  background: #fff;
  box-shadow: 0 12px 26px -22px rgba(13, 148, 136, 0.65);
}
.queue-item.is-active {
  border-color: #5fbfb5;
  background: linear-gradient(150deg, #f4fcfb 0%, #ffffff 70%);
  box-shadow:
    0 0 0 2px rgba(20, 184, 166, 0.12),
    0 16px 30px -24px rgba(13, 148, 136, 0.7);
}
.queue-item.is-active::before {
  content: '';
  position: absolute;
  left: 0;
  top: 12px;
  bottom: 12px;
  width: 3px;
  border-radius: 0 4px 4px 0;
  background: linear-gradient(180deg, #2dd4bf, #0e94a8);
}
.qi-top {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}
.qi-no {
  font-size: 12px;
  font-weight: 600;
  color: var(--wg-ink-500);
  letter-spacing: 0.01em;
}
.qi-merchant {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
  margin-top: 1px;
}
.qi-merchant-name {
  font-size: 14px;
  font-weight: 700;
  color: var(--wg-ink-900);
  line-height: 1.45;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.qi-amount {
  flex: none;
  font-size: 14px;
  font-weight: 750;
  color: var(--wg-teal-700);
  letter-spacing: -0.01em;
}
.qi-summary {
  font-size: 13px;
  color: var(--wg-ink-600);
  line-height: 1.5;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.qi-dest {
  display: flex;
  align-items: center;
  gap: 5px;
  font-size: 13px;
  color: var(--wg-ink-500);
  min-width: 0;
}
.qi-dest-label {
  flex: none;
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 0.04em;
  color: #536a81;
  padding: 1px 5px;
  border-radius: 5px;
  background: #eef4f8;
}
.qi-dest-text {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--wg-ink-600);
}
.qi-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-top: 4px;
  padding-top: 7px;
  border-top: 1px dashed #edf2f7;
}
.qi-wait {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  font-weight: 650;
  color: var(--wg-ink-500);
  white-space: nowrap;
}
.qi-wait .el-icon {
  font-size: 13px;
}
.qi-wait.is-warn {
  color: #b45309;
}
.qi-wait.is-danger {
  color: #be123c;
}
.qi-meta {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: var(--wg-ink-400);
  white-space: nowrap;
}
.qi-dot {
  color: var(--wg-ink-300);
}
.qi-drone {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 3px;
  padding: 5px 7px;
  border-radius: 8px;
  background: #f2f9fb;
  border: 1px solid #e6f2f6;
}
.qi-drone-code {
  font-size: 12px;
  font-weight: 700;
  color: var(--wg-ink-800);
}
.qi-assigned {
  margin-left: auto;
  font-size: 12px;
  color: var(--wg-ink-400);
}
.qi-exception {
  display: flex;
  align-items: center;
  gap: 4px;
  margin-top: 3px;
  font-size: 12px;
  font-weight: 600;
  color: #be123c;
}
.qi-exception .el-icon {
  font-size: 13px;
}
.qi-exc-time {
  margin-left: auto;
  font-size: 12px;
  font-weight: 500;
  color: #c26a7e;
}
.qi-ready {
  display: flex;
  align-items: center;
  gap: 5px;
  margin-top: 2px;
  font-size: 12px;
  color: var(--wg-ink-400);
}
.qi-ready-dot {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: #14b8a6;
}
.qp-foot {
  flex: none;
  padding: 8px 16px 12px;
  border-top: 1px solid #f1f5f8;
  font-size: 12px;
  color: var(--wg-ink-400);
  text-align: center;
  background: #fff;
}

@media (max-width: 767px) {
  .qp-list {
    max-height: 380px;
  }
}
</style>
