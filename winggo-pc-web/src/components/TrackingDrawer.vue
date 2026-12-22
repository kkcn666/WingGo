<script setup lang="ts">
/**
 * 轨迹 / 订单追踪抽屉（管理员）
 * - 展示订单状态时间线、无人机信息与电量、完整航线 / 已走路迹 / 当前位置、进度与 ETA
 * - 每 2 秒轮询 GET /orders/{id} + /orders/{id}/tracking，直到 COMPLETED / CANCELLED / EXCEPTION
 * - 切换订单 / 关闭 / 卸载时停止定时器并递增请求序号，过期响应全部丢弃
 */
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { Close, Compass, Refresh, VideoPlay } from '@element-plus/icons-vue'
import {
  getAdminNests,
  getErrorMessage,
  getOrderDetail,
  getOrderTracking,
  type NestVO,
  type OrderDetailVO,
  type TrackingVO,
} from '@/api'
import ErrorState from './ErrorState.vue'
import OrderTimeline from './OrderTimeline.vue'
import RouteMap from './RouteMap.vue'
import StatusTag from './StatusTag.vue'
import { formatDateTime, formatGrams, formatMinutes } from '@/utils/format'

const props = defineProps<{
  modelValue: boolean
  orderId: number | null
}>()

const emit = defineEmits<{ (event: 'update:modelValue', value: boolean): void }>()

const detail = ref<OrderDetailVO | null>(null)
const tracking = ref<TrackingVO | null>(null)
const nests = ref<NestVO[]>([])
const loading = ref(false)
const error = ref('')
const liveError = ref('')
const lastUpdatedAt = ref('')

let timer: number | undefined
let requestSeq = 0
let nestsLoaded = false
let alive = true

const isTerminal = computed(() =>
  ['COMPLETED', 'CANCELLED', 'EXCEPTION'].includes(tracking.value?.orderStatus || detail.value?.status || ''),
)
const isLive = computed(() => props.modelValue && !isTerminal.value && !!tracking.value)
const progress = computed(() => {
  const value = Number(tracking.value?.progressPercent ?? 0)
  return Number.isFinite(value) ? Math.max(0, Math.min(100, Math.round(value))) : 0
})
const droneBattery = computed(() => {
  const value = tracking.value?.drone?.batteryPercent
  return typeof value === 'number' && Number.isFinite(value) ? Math.max(0, Math.min(100, value)) : null
})
const batteryTone = computed(() => {
  const value = droneBattery.value ?? 0
  if (value < 30) return 'is-low'
  if (value < 60) return 'is-mid'
  return 'is-good'
})
const etaText = computed(() => {
  const item = tracking.value
  if (!item || item.estimatedMinutesRemaining === null || item.estimatedMinutesRemaining === undefined) return '暂无预计时间'
  return `预计 ${formatMinutes(item.estimatedMinutesRemaining)}后到达 · ${formatDateTime(item.estimatedArrivalAt, 'clock')}`
})

function stopTimer(): void {
  if (timer !== undefined) {
    window.clearInterval(timer)
    timer = undefined
  }
}

async function loadNests(): Promise<void> {
  if (nestsLoaded) return
  nestsLoaded = true
  try {
    const page = await getAdminNests({ page: 1, size: 100 }, { silent: true })
    if (alive) nests.value = page.items
  } catch {
    // 机巢底图非关键信息，失败不影响轨迹展示
  }
}

async function refresh(silent: boolean): Promise<void> {
  const id = props.orderId
  if (!id || !props.modelValue) return
  const seq = ++requestSeq
  if (!silent) loading.value = true
  try {
    const [detailData, trackingData] = await Promise.all([
      getOrderDetail(id, { silent: true }),
      getOrderTracking(id, { silent: true }),
    ])
    if (seq !== requestSeq || !props.modelValue || props.orderId !== id || !alive) return
    detail.value = detailData
    tracking.value = trackingData
    error.value = ''
    liveError.value = ''
    lastUpdatedAt.value = new Date().toISOString()
    if (isTerminal.value) stopTimer()
  } catch (err) {
    if (seq !== requestSeq || !props.modelValue || props.orderId !== id) return
    if (!detail.value) error.value = getErrorMessage(err, '轨迹数据加载失败，请稍后重试')
    else liveError.value = '实时数据刷新中断，2 秒后自动重试'
  } finally {
    if (seq === requestSeq) loading.value = false
  }
}

function startTimer(): void {
  stopTimer()
  timer = window.setInterval(() => {
    if (!props.modelValue || isTerminal.value) return
    void refresh(true)
  }, 2000)
}

function resetState(): void {
  requestSeq += 1
  stopTimer()
  detail.value = null
  tracking.value = null
  error.value = ''
  liveError.value = ''
  loading.value = false
}

function openAndLoad(): void {
  if (!props.orderId) return
  resetState()
  void loadNests()
  void refresh(false)
  startTimer()
}

function close(): void {
  emit('update:modelValue', false)
}

function handleClosed(): void {
  resetState()
}

watch(
  () => [props.modelValue, props.orderId] as const,
  ([visible]) => {
    if (visible) openAndLoad()
    else resetState()
  },
  { immediate: true },
)

onBeforeUnmount(() => {
  alive = false
  resetState()
})
</script>

<template>
  <el-drawer
    :model-value="modelValue"
    :with-header="false"
    size="min(780px, 100vw)"
    class="tracking-drawer"
    @update:model-value="(value: boolean) => emit('update:modelValue', value)"
    @closed="handleClosed"
  >
    <div class="tr-shell">
      <header class="tr-head">
        <div class="tr-head-main">
          <span class="tr-head-icon" aria-hidden="true"><el-icon><Compass /></el-icon></span>
          <div class="tr-head-text">
            <div class="tr-head-title-row">
              <h2 class="tr-head-title">轨迹追踪</h2>
              <StatusTag v-if="detail" kind="order" :value="detail.status" :label="detail.statusLabel" />
              <span class="tr-poll" :class="{ 'is-live': isLive }">
                <span class="live-dot" v-if="isLive"></span>
                {{ isLive ? '2 秒实时轮询' : isTerminal ? '订单已结束 · 轮询已停止' : '准备追踪' }}
              </span>
            </div>
            <p class="tr-head-sub">
              <span class="mono">{{ detail?.orderNo || '加载中…' }}</span>
              <template v-if="detail">
                <span class="tr-dot">·</span>
                <span>{{ detail.merchantName }}</span>
                <span class="tr-dot">→</span>
                <span>{{ detail.receiverName }} · {{ detail.receiverAddress }}</span>
              </template>
            </p>
          </div>
        </div>
        <div class="tr-head-actions">
          <el-button
            v-if="detail"
            size="small"
            :icon="Refresh"
            :loading="loading"
            :disabled="isTerminal"
            @click="refresh(false)"
          >
            刷新
          </el-button>
          <button type="button" class="tr-close" aria-label="关闭轨迹追踪" @click="close">
            <el-icon><Close /></el-icon>
          </button>
        </div>
      </header>

      <div class="tr-body">
        <template v-if="loading && !detail">
          <div class="tr-skeleton">
            <div class="sk" style="height: 76px; border-radius: 16px"></div>
            <div class="sk" style="height: 360px; border-radius: 16px"></div>
            <div class="tr-sk-grid">
              <div class="sk" style="height: 130px; border-radius: 16px"></div>
              <div class="sk" style="height: 130px; border-radius: 16px"></div>
            </div>
          </div>
        </template>

        <ErrorState
          v-else-if="error && !detail"
          title="轨迹数据加载失败"
          :message="error"
          :retrying="loading"
          @retry="refresh(false)"
        />

        <template v-else-if="detail">
          <!-- 进度摘要 -->
          <section class="tr-progress-card">
            <div class="tr-progress-top">
              <div class="tr-phase">
                <span class="tr-phase-label">当前阶段</span>
                <span class="tr-phase-value">{{ tracking?.phaseLabel || detail.statusLabel }}</span>
              </div>
              <div class="tr-eta">
                <span class="tr-eta-value">{{ etaText }}</span>
                <span class="tr-eta-note">基于阶段估算 · 教学模拟</span>
              </div>
            </div>
            <div class="tr-progress-bar" role="progressbar" :aria-valuenow="progress" aria-valuemin="0" aria-valuemax="100" aria-label="配送航迹进度">
              <span class="tr-progress-fill" :style="{ width: `${progress}%` }"></span>
            </div>
            <div class="tr-progress-foot">
              <span>航迹进度 <b class="num">{{ progress }}%</b>（{{ tracking?.traveled?.length ?? 0 }} / {{ tracking?.route?.length ?? 0 }} 个航点）</span>
              <span v-if="tracking?.drone" class="tr-progress-drone">
                执飞 <b class="mono">{{ tracking.drone.code }}</b>
                <StatusTag kind="drone" :value="tracking.drone.status" :label="tracking.drone.statusLabel" size="sm" />
              </span>
            </div>
            <div v-if="liveError" class="inline-alert is-warn tr-live-error">
              <el-icon><Refresh /></el-icon><span>{{ liveError }}</span>
            </div>
          </section>

          <!-- 模拟地图 -->
          <section class="tr-map-card">
            <RouteMap :detail="detail" :tracking="tracking" :nests="nests" height="clamp(280px, 44vh, 420px)" />
          </section>

          <!-- 无人机与任务 -->
          <div class="tr-grid">
            <section class="tr-info-card">
              <div class="tr-card-head">
                <h3 class="tr-card-title">执飞无人机</h3>
                <StatusTag v-if="tracking?.drone" kind="drone" :value="tracking.drone.status" :label="tracking.drone.statusLabel" size="sm" />
              </div>
              <template v-if="tracking?.drone">
                <div class="tr-drone-top">
                  <span class="tr-drone-code mono">{{ tracking.drone.code }}</span>
                  <span class="tr-drone-model">{{ tracking.drone.model }}</span>
                </div>
                <div class="tr-battery">
                  <div class="tr-battery-head">
                    <span>当前电量</span>
                    <span class="num">{{ droneBattery ?? 0 }}%</span>
                  </div>
                  <div class="tr-battery-track">
                    <span class="tr-battery-fill" :class="batteryTone" :style="{ width: `${droneBattery ?? 0}%` }"></span>
                  </div>
                </div>
                <div class="tr-kv-grid">
                  <div><span class="tr-k">所属机巢</span><span class="tr-v">{{ tracking.drone.nestName }}</span></div>
                  <div><span class="tr-k">当前载重</span><span class="tr-v">{{ formatGrams(tracking.drone.currentLoadGrams) }} / {{ formatGrams(tracking.drone.maxPayloadGrams) }}</span></div>
                  <div><span class="tr-k">当前位置</span><span class="tr-v num">{{ tracking.currentPosition ? `${tracking.currentPosition.x}, ${tracking.currentPosition.y}` : '—' }}</span></div>
                  <div><span class="tr-k">关联订单</span><span class="tr-v mono">{{ tracking.drone.currentOrderNo || '—' }}</span></div>
                </div>
              </template>
              <div v-else class="tr-empty-inline">当前订单暂无关联无人机（尚未派单或资源已释放）。</div>
            </section>

            <section class="tr-info-card">
              <div class="tr-card-head">
                <h3 class="tr-card-title">配送任务</h3>
                <StatusTag v-if="tracking?.task" kind="task" :value="tracking.task.status" :label="tracking.task.statusLabel" size="sm" />
              </div>
              <template v-if="tracking?.task">
                <div class="tr-task-no mono">{{ tracking.task.taskNo }}</div>
                <div class="tr-kv-grid">
                  <div><span class="tr-k">起飞时间</span><span class="tr-v">{{ formatDateTime(tracking.task.startedAt, 'minute') }}</span></div>
                  <div><span class="tr-k">送达时间</span><span class="tr-v">{{ formatDateTime(tracking.task.deliveredAt, 'minute') }}</span></div>
                  <div><span class="tr-k">返航到位</span><span class="tr-v">{{ formatDateTime(tracking.task.returnedAt, 'minute') }}</span></div>
                  <div><span class="tr-k">充电完成</span><span class="tr-v">{{ formatDateTime(tracking.task.completedAt, 'minute') }}</span></div>
                </div>
              </template>
              <div v-else class="tr-empty-inline">该订单尚未派单，暂无配送任务。</div>
            </section>
          </div>

          <!-- 时间线 -->
          <section class="tr-timeline-card">
            <div class="tr-card-head">
              <h3 class="tr-card-title">订单状态时间线</h3>
              <span class="tr-card-meta">共 {{ tracking?.timeline?.length ?? detail.timeline.length }} 条</span>
            </div>
            <OrderTimeline :items="tracking?.timeline?.length ? tracking.timeline : detail.timeline" compact />
          </section>

          <div class="inline-alert is-info tr-notice">
            <el-icon><VideoPlay /></el-icon>
            <span>{{ tracking?.simulationNotice || '飞行轨迹、位置、电量与预计送达时间均为教学模拟数据，不代表真实飞行。' }}</span>
          </div>
        </template>
      </div>
    </div>
  </el-drawer>
</template>

<style scoped>
.tr-shell {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  background: #f6fafc;
}
.tr-head {
  flex: none;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 16px 20px;
  background: #fff;
  border-bottom: 1px solid #edf2f7;
}
.tr-head-main {
  display: flex;
  align-items: center;
  gap: 11px;
  min-width: 0;
}
.tr-head-icon {
  flex: none;
  width: 38px;
  height: 38px;
  border-radius: 11px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 18px;
  color: var(--wg-teal-700);
  background: linear-gradient(140deg, rgba(20, 184, 166, 0.15), rgba(56, 189, 248, 0.1));
}
.tr-head-text {
  min-width: 0;
}
.tr-head-title-row {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.tr-head-title {
  font-size: 17px;
  font-weight: 750;
  color: var(--wg-ink-900);
  letter-spacing: -0.01em;
  line-height: 1.35;
}
.tr-poll {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 12px;
  font-weight: 600;
  color: var(--wg-ink-500);
  padding: 2px 8px;
  border-radius: 999px;
  background: #f2f6fa;
  border: 1px solid #e8eff5;
  white-space: nowrap;
}
.tr-poll.is-live {
  color: var(--wg-teal-700);
  background: #ecfaf7;
  border-color: #cdeee9;
}
.tr-poll .live-dot {
  width: 6px;
  height: 6px;
}
.tr-head-sub {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 5px;
  margin-top: 3px;
  font-size: 12px;
  color: var(--wg-ink-500);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 100%;
}
.tr-head-sub .mono {
  color: var(--wg-ink-700);
  font-weight: 600;
}
.tr-dot {
  color: var(--wg-ink-300);
}
.tr-head-actions {
  display: flex;
  align-items: center;
  gap: 9px;
  flex: none;
}
.tr-close {
  width: 36px;
  height: 36px;
  border-radius: 10px;
  border: none;
  background: transparent;
  color: var(--wg-ink-500);
  font-size: 18px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
}
.tr-close:hover {
  background: #f2f6fa;
  color: var(--wg-ink-800);
}

.tr-body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 14px 18px 20px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.tr-skeleton {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.tr-sk-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}

.tr-progress-card {
  background: #fff;
  border: 1px solid #e8eff5;
  border-radius: 16px;
  padding: 14px 16px;
}
.tr-progress-top {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 10px 18px;
  flex-wrap: wrap;
}
.tr-phase {
  display: flex;
  align-items: baseline;
  gap: 7px;
}
.tr-phase-label {
  font-size: 13px;
  color: var(--wg-ink-500);
}
.tr-phase-value {
  font-size: 17px;
  font-weight: 750;
  color: var(--wg-ink-900);
  letter-spacing: -0.01em;
}
.tr-eta {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 1px;
  text-align: right;
}
.tr-eta-value {
  font-size: 13px;
  font-weight: 650;
  color: var(--wg-teal-700);
}
.tr-eta-note {
  font-size: 12px;
  color: var(--wg-ink-400);
}
.tr-progress-bar {
  margin-top: 11px;
  height: 9px;
  border-radius: 99px;
  background: #e8f1f5;
  overflow: hidden;
}
.tr-progress-fill {
  display: block;
  height: 100%;
  border-radius: 99px;
  background: linear-gradient(90deg, #14b8a6, #0ea5e9);
  transition: width 0.6s cubic-bezier(0.22, 0.61, 0.36, 1);
  position: relative;
}
.tr-progress-fill::after {
  content: '';
  position: absolute;
  inset: 0;
  background: linear-gradient(90deg, transparent, rgba(255, 255, 255, 0.45), transparent);
  animation: tr-shine 2.4s linear infinite;
}
@keyframes tr-shine {
  0% {
    transform: translateX(-100%);
  }
  100% {
    transform: translateX(100%);
  }
}
.tr-progress-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 6px 12px;
  margin-top: 8px;
  font-size: 13px;
  color: var(--wg-ink-500);
}
.tr-progress-foot b {
  color: var(--wg-ink-800);
  font-weight: 700;
}
.tr-progress-drone {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
.tr-live-error {
  margin-top: 9px;
}
.tr-map-card {
  padding: 7px;
  border-radius: 19px;
  background: #fff;
  border: 1px solid #e8eff5;
  box-shadow: 0 14px 32px -28px rgba(16, 36, 60, 0.4);
}

.tr-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}
.tr-info-card,
.tr-timeline-card {
  background: #fff;
  border: 1px solid #e8eff5;
  border-radius: 16px;
  padding: 14px 16px;
  min-width: 0;
}
.tr-card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 10px;
}
.tr-card-title {
  font-size: 14px;
  font-weight: 700;
  color: var(--wg-ink-900);
}
.tr-card-meta {
  font-size: 13px;
  color: var(--wg-ink-500);
}
.tr-drone-top {
  display: flex;
  align-items: baseline;
  gap: 8px;
  flex-wrap: wrap;
}
.tr-drone-code {
  font-size: 17px;
  font-weight: 750;
  color: var(--wg-ink-900);
  letter-spacing: 0.01em;
}
.tr-drone-model {
  font-size: 13px;
  color: var(--wg-ink-500);
}
.tr-battery {
  margin-top: 10px;
}
.tr-battery-head {
  display: flex;
  justify-content: space-between;
  font-size: 13px;
  color: var(--wg-ink-600);
  margin-bottom: 5px;
}
.tr-battery-head .num {
  font-weight: 700;
  color: var(--wg-ink-800);
}
.tr-battery-track {
  height: 7px;
  border-radius: 99px;
  background: #e8f1f4;
  overflow: hidden;
}
.tr-battery-fill {
  display: block;
  height: 100%;
  border-radius: 99px;
  background: linear-gradient(90deg, #2dd4bf, #0d9488);
  transition: width 0.4s ease;
}
.tr-battery-fill.is-mid {
  background: linear-gradient(90deg, #fbbf24, #f59e0b);
}
.tr-battery-fill.is-low {
  background: linear-gradient(90deg, #fb7185, #ef4444);
}
.tr-kv-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 8px 12px;
  margin-top: 11px;
}
.tr-kv-grid > div {
  display: flex;
  flex-direction: column;
  gap: 1px;
  min-width: 0;
}
.tr-k {
  font-size: 12px;
  color: var(--wg-ink-400);
  letter-spacing: 0.02em;
}
.tr-v {
  font-size: 13px;
  font-weight: 600;
  color: var(--wg-ink-800);
  line-height: 1.5;
  word-break: break-word;
}
.tr-task-no {
  font-size: 14px;
  font-weight: 700;
  color: var(--wg-ink-800);
  letter-spacing: 0.01em;
  margin-bottom: 2px;
}
.tr-empty-inline {
  font-size: 13px;
  color: var(--wg-ink-500);
  line-height: 1.7;
  padding: 8px 0 2px;
}
.tr-notice {
  font-size: 13px;
}

@media (max-width: 640px) {
  .tr-head {
    padding: 12px 13px;
  }
  .tr-body {
    padding: 10px 10px 16px;
  }
  .tr-grid {
    grid-template-columns: 1fr;
  }
  .tr-head-sub {
    white-space: normal;
  }
  .tr-head-actions .el-button {
    display: none;
  }
  .tr-eta {
    align-items: flex-start;
    text-align: left;
  }
}
</style>
