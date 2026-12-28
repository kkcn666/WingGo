<script setup lang="ts">
/**
 * 调度中心（ADMIN）
 * 主链路：待派队列 → 候选解释 → 自动/人工派单 → SVG 模拟航线追踪 → allowedEvents 手动推进 → 异常登记/恢复/关闭
 * 实时性：2s 订单追踪轮询（终态自动停止）、2.5s 机队轮询、5s 队列与候选刷新；页面隐藏暂停、卸载全部清理；
 * 切换订单使用请求序号 + AbortController 丢弃过期响应，避免竞态污染。
 */
import { computed, onBeforeUnmount, onMounted, ref, type Component } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  ArrowRight,
  Bottom,
  Check,
  CircleCheck,
  Clock,
  Compass,
  Cpu,
  InfoFilled,
  Lightning,
  MapLocation,
  Operation,
  Promotion,
  Refresh,
  RefreshLeft,
  Right,
  Tickets,
  Warning,
  WarningFilled,
} from '@element-plus/icons-vue'
import {
  ApiError,
  advanceOrderDelivery,
  dispatchOrderAssign,
  dispatchOrderAuto,
  getAdminDrones,
  getAdminNests,
  getAdminOrders,
  getDispatchActive,
  getDispatchCandidates,
  getDispatchPending,
  getErrorMessage,
  getOrderDetail,
  getOrderTracking,
  registerOrderException,
  resolveOrderException,
} from '@/api'
import type {
  AdvanceEvent,
  CandidateListVO,
  CandidateVO,
  DispatchFailureVO,
  DroneVO,
  ExceptionDecision,
  NestVO,
  OrderDetailVO,
  OrderSummaryVO,
  TrackingVO,
} from '@/api/types'
import CandidateList from '@/components/dispatch/CandidateList.vue'
import DispatchQueue from '@/components/dispatch/DispatchQueue.vue'
import FleetBoard from '@/components/dispatch/FleetBoard.vue'
import EmptyState from '@/components/EmptyState.vue'
import ErrorState from '@/components/ErrorState.vue'
import OrderDetailDrawer from '@/components/OrderDetailDrawer.vue'
import OrderTimeline from '@/components/OrderTimeline.vue'
import PageHeader from '@/components/PageHeader.vue'
import RouteMap from '@/components/RouteMap.vue'
import StatCard from '@/components/StatCard.vue'
import StatusTag from '@/components/StatusTag.vue'
import TrackingDrawer from '@/components/TrackingDrawer.vue'
import {
  ADVANCE_EVENT_META,
  ADVANCE_EVENT_ORDER,
  EXCEPTION_DECISION_META,
  EXCEPTION_QUICK_REASONS,
  type DispatchQueueTab,
} from '@/utils/constants'
import {
  formatDateTime,
  formatMinutes,
  formatMoney,
  formatWaitMinutes,
  formatWeight,
  minutesSince,
} from '@/utils/format'

const route = useRoute()

/* ------------------------------ 常量 ------------------------------ */
const TERMINAL_STATUSES: string[] = ['COMPLETED', 'CANCELLED', 'EXCEPTION']
const FLOW_STEPS: Array<{ key: string; label: string }> = [
  { key: 'LOADING', label: '待装' },
  { key: 'DELIVERING', label: '配送中' },
  { key: 'LANDING', label: '降落中' },
  { key: 'RETURNING', label: '返航中' },
  { key: 'CHARGING', label: '充电中' },
  { key: 'COMPLETED', label: '已完成' },
]
const EVENT_ICONS: Record<AdvanceEvent, Component> = {
  START_DELIVERY: Promotion,
  BEGIN_LANDING: Bottom,
  CONFIRM_DELIVERED: CircleCheck,
  CONFIRM_RETURNED: RefreshLeft,
  COMPLETE_CHARGING: Lightning,
}

/* ------------------------------ 队列与选中状态 ------------------------------ */
const pendingOrders = ref<OrderSummaryVO[]>([])
const activeOrders = ref<OrderSummaryVO[]>([])
const exceptionOrders = ref<OrderSummaryVO[]>([])
const queueTab = ref<DispatchQueueTab>('pending')
const queuesLoading = ref(false)
const queuesError = ref('')
const queueLastUpdated = ref('')

const selectedOrderId = ref<number | null>(null)
const selectedDetail = ref<OrderDetailVO | null>(null)
const tracking = ref<TrackingVO | null>(null)
const detailLoading = ref(false)
const detailError = ref('')
const liveError = ref('')

const initializing = ref(true)
const pageRefreshing = ref(false)

/* ------------------------------ 机队与机巢 ------------------------------ */
const fleetDrones = ref<DroneVO[]>([])
const fleetLoading = ref(false)
const fleetError = ref('')
const fleetLastUpdated = ref('')
const nests = ref<NestVO[]>([])
const nestsLoaded = ref(false)
const nestsError = ref('')

/* ------------------------------ 候选与操作状态 ------------------------------ */
const candidates = ref<CandidateListVO | null>(null)
const candidatesLoading = ref(false)
const candidatesError = ref('')
const selectedCandidateId = ref<number | null>(null)
const autoBusy = ref(false)
const assignBusy = ref(false)
const advancingEvent = ref<AdvanceEvent | null>(null)
const exceptionBusy = ref(false)

/* ------------------------------ 弹层状态 ------------------------------ */
const detailDrawerVisible = ref(false)
const trackingDrawerVisible = ref(false)
const exceptionDialogVisible = ref(false)
const exceptionReason = ref('')
const exceptionFormError = ref('')
const exceptionSubmitting = ref(false)
const failureDialogVisible = ref(false)
const dispatchFailure = ref<DispatchFailureVO | null>(null)

/* ------------------------------ 请求序号 / 定时器 ------------------------------ */
let alive = true
let queueSeq = 0
let traceSeq = 0
let candidateSeq = 0
let fleetSeq = 0
let nestsSeq = 0
let traceAbort: AbortController | null = null
let traceTimer: number | undefined
let fleetTimer: number | undefined
let pollTick = 0
let tracePolling = false
let fleetPolling = false
let queuePolling = false

/* ------------------------------ 计算属性 ------------------------------ */
const isReady = computed(() => selectedDetail.value?.status === 'READY')
const isException = computed(() => selectedDetail.value?.status === 'EXCEPTION')
const orderStatus = computed(() => tracking.value?.orderStatus || selectedDetail.value?.status || '')

const allowedEvents = computed(() => {
  const list = tracking.value?.allowedEvents ?? []
  return ADVANCE_EVENT_ORDER.filter((event) => list.includes(event)).map((event) => ADVANCE_EVENT_META[event])
})

const selectedCandidate = computed<CandidateVO | null>(() => {
  if (selectedCandidateId.value === null) return null
  return candidates.value?.candidates.find((item) => item.droneId === selectedCandidateId.value) ?? null
})
const highlightNestId = computed<number | null>(() => {
  const candidate = selectedCandidate.value
  return candidate && candidate.eligible ? candidate.nestId : null
})

const canRegisterException = computed(() => {
  const detail = selectedDetail.value
  if (!detail) return false
  const flag = detail.availableActions?.exception
  if (typeof flag === 'boolean') return flag
  return ['READY', 'ASSIGNED', 'DELIVERING'].includes(detail.status)
})

const resolveDecisions = computed<ExceptionDecision[]>(() => {
  const detail = selectedDetail.value
  if (!detail || detail.status !== 'EXCEPTION') return []
  const actions = detail.availableActions?.resolveException
  const list = Array.isArray(actions) && actions.length ? actions : detail.exceptionRecoverable ? ['CLOSE', 'REOPEN'] : ['CLOSE']
  return (['REOPEN', 'CLOSE'] as ExceptionDecision[]).filter((decision) => list.includes(decision))
})

const currentFlowIndex = computed(() => {
  const phase = tracking.value?.phase || selectedDetail.value?.status || ''
  return FLOW_STEPS.findIndex((step) => step.key === phase)
})

const progress = computed(() => {
  const value = Number(tracking.value?.progressPercent ?? 0)
  if (!Number.isFinite(value)) return 0
  return Math.max(0, Math.min(100, Math.round(value)))
})

const timelineAll = computed(() => {
  if (tracking.value?.timeline?.length) return tracking.value.timeline
  return selectedDetail.value?.timeline ?? []
})
const timelinePreview = computed(() => timelineAll.value.slice(-3))

const selectedInAnyQueue = computed(() => {
  const id = selectedOrderId.value
  if (id === null) return false
  return [...pendingOrders.value, ...activeOrders.value, ...exceptionOrders.value].some((item) => item.id === id)
})

const controlHint = computed(() => {
  const detail = selectedDetail.value
  if (!detail) return ''
  if (detail.status === 'READY') {
    return '订单尚未派单。请在「智能选机」面板中自动派单或选择候选机人工派单；派单成功后可在此按后端下发的合法动作手动推进。'
  }
  if (detail.status === 'COMPLETED') return '订单已完成，配送链路结束，无可用推进动作。'
  if (detail.status === 'CANCELLED') return '订单已取消，无可用推进动作；相关无人机与任务已按规则释放。'
  if (!tracking.value && detailLoading.value) return '正在同步后端允许的推进动作…'
  if (allowedEvents.value.length === 0) {
    if (detail.task?.status === 'COMPLETED') return '本次配送任务已完成，无人机已恢复待命；订单等待消费者确认收货。'
    return '当前阶段暂无手动推进动作（后端未下发可推进事件），请等待其他角色处理或稍后刷新。'
  }
  return ''
})

const waitInfo = computed(() => {
  const detail = selectedDetail.value
  if (!detail) return { label: '', value: '' }
  if (detail.status === 'READY') {
    const minutes = minutesSince(detail.readyAt)
    return { label: '等待派单', value: minutes === null ? '—' : minutes < 1 ? '刚刚出餐' : formatWaitMinutes(minutes) }
  }
  if (detail.status === 'EXCEPTION') {
    const minutes = minutesSince(detail.exceptionAt)
    return { label: '异常已登记', value: minutes === null ? '—' : formatWaitMinutes(minutes) }
  }
  if (['ASSIGNED', 'DELIVERING', 'DELIVERED'].includes(detail.status)) {
    const minutes = minutesSince(detail.assignedAt)
    return { label: '已派单', value: minutes === null ? '—' : formatWaitMinutes(minutes) }
  }
  return { label: '订单已结束', value: detail.statusLabel }
})

const etaText = computed(() => {
  const item = tracking.value
  if (!item) return '—'
  if (item.phase === 'CHARGING' || item.drone?.status === 'CHARGING') return '已送达 · 无人机充电中'
  if (item.phase === 'RETURNING') return '已送达 · 无人机返航中'
  if (TERMINAL_STATUSES.includes(item.orderStatus)) return '配送已结束'
  if (item.estimatedMinutesRemaining === null || item.estimatedMinutesRemaining === undefined) return '暂无预计到达时间'
  return `预计 ${formatMinutes(item.estimatedMinutesRemaining)}后到达 · ${formatDateTime(item.estimatedArrivalAt, 'clock')}`
})

const standbyCount = computed(() => fleetDrones.value.filter((drone) => drone.status === 'STANDBY').length)
const averageBattery = computed(() => {
  if (fleetDrones.value.length === 0) return '0.0'
  const total = fleetDrones.value.reduce((sum, drone) => sum + (Number(drone.batteryPercent) || 0), 0)
  return (total / fleetDrones.value.length).toFixed(1)
})

const pendingStatValue = computed(() => (queuesError.value && pendingOrders.value.length === 0 ? '—' : String(pendingOrders.value.length)))
const activeStatValue = computed(() => (queuesError.value && activeOrders.value.length === 0 ? '—' : String(activeOrders.value.length)))
const exceptionStatValue = computed(() => (queuesError.value && exceptionOrders.value.length === 0 ? '—' : String(exceptionOrders.value.length)))
const standbyStatValue = computed(() => (fleetError.value && fleetDrones.value.length === 0 ? '—' : String(standbyCount.value)))

const pendingStatHint = computed(() =>
  queuesError.value ? '队列刷新失败，稍后自动重试' : '已出餐 · 等待分配无人机',
)
const activeStatHint = computed(() =>
  queuesError.value ? '队列刷新失败，稍后自动重试' : '已派单 / 配送中 / 已送达',
)
const exceptionStatHint = computed(() =>
  queuesError.value ? '队列刷新失败，稍后自动重试' : '异常订单待恢复或关闭',
)
const standbyStatHint = computed(() => {
  if (fleetError.value && fleetDrones.value.length === 0) return '机队状态加载失败，请稍后刷新'
  if (fleetDrones.value.length === 0) return '暂无无人机档案'
  return `机队共 ${fleetDrones.value.length} 架 · 平均电量 ${averageBattery.value}%`
})

const failureCandidates = computed<CandidateVO[]>(() => dispatchFailure.value?.candidates ?? [])

const exceptionImpact = computed(() => {
  const status = selectedDetail.value?.status
  if (status === 'READY') return '该订单当前为「已出餐 · 待派单」，尚无配送任务：登记后订单进入异常，可恢复为待派单，也可直接关闭取消。'
  if (status === 'ASSIGNED') return '该订单已派单、无人机仍处于装餐阶段（未起飞）：登记后无人机立即回到待命、任务结束为异常，订单可恢复为待派单重新派单。'
  if (status === 'DELIVERING') return '该订单正在配送（或降落中）：登记后无人机将转入返航安全回收、任务异常；空中异常不可恢复，只能关闭异常并取消订单。'
  return '登记后订单进入异常状态，请在异常队列中继续处理。'
})

/* ------------------------------ 基础选择器 ------------------------------ */
function listForTab(tab: DispatchQueueTab): OrderSummaryVO[] {
  if (tab === 'pending') return pendingOrders.value
  if (tab === 'active') return activeOrders.value
  return exceptionOrders.value
}

function findTabOfOrder(orderId: number): DispatchQueueTab | null {
  if (pendingOrders.value.some((item) => item.id === orderId)) return 'pending'
  if (activeOrders.value.some((item) => item.id === orderId)) return 'active'
  if (exceptionOrders.value.some((item) => item.id === orderId)) return 'exception'
  return null
}

function coordFmt(value: number | null | undefined): string {
  if (typeof value !== 'number' || !Number.isFinite(value)) return '—'
  return String(Math.round(value * 100) / 100)
}

function thresholdText(value: number | undefined): string {
  if (typeof value !== 'number' || !Number.isFinite(value)) return '—'
  return Number.isInteger(value) ? String(value) : String(Math.round(value * 10) / 10)
}

function batteryTone(value: number): string {
  if (value < 30) return 'is-low'
  if (value < 60) return 'is-mid'
  return 'is-good'
}

function isDispatchFailure(data: unknown): data is DispatchFailureVO {
  return (
    !!data &&
    typeof data === 'object' &&
    Array.isArray((data as DispatchFailureVO).candidates) &&
    typeof (data as DispatchFailureVO).eligibleCount === 'number'
  )
}

/* ------------------------------ 数据加载 ------------------------------ */
async function loadQueues(silent = false): Promise<boolean> {
  const seq = ++queueSeq
  if (!silent) queuesLoading.value = true
  try {
    const [pendingRes, activeRes, exceptionRes] = await Promise.allSettled([
      getDispatchPending({ silent: true }),
      getDispatchActive({ silent: true }),
      getAdminOrders({ page: 1, size: 100, status: 'EXCEPTION' }, { silent: true }),
    ])
    if (seq !== queueSeq || !alive) return false
    let failed = 0
    if (pendingRes.status === 'fulfilled') pendingOrders.value = pendingRes.value
    else failed += 1
    if (activeRes.status === 'fulfilled') activeOrders.value = activeRes.value
    else failed += 1
    if (exceptionRes.status === 'fulfilled') exceptionOrders.value = exceptionRes.value.items
    else failed += 1
    if (failed === 3) {
      queuesError.value = '调度队列加载失败，请检查网络或后端服务'
      return false
    }
    queuesError.value = failed > 0 ? '部分队列刷新失败，稍后自动重试' : ''
    queueLastUpdated.value = `更新于 ${formatDateTime(new Date(), 'time')}`
    return true
  } catch (err) {
    if (seq !== queueSeq) return false
    queuesError.value = getErrorMessage(err, '调度队列加载失败')
    return false
  } finally {
    if (seq === queueSeq) queuesLoading.value = false
  }
}

async function loadFleet(silent = false): Promise<void> {
  const seq = ++fleetSeq
  if (!silent) fleetLoading.value = true
  try {
    const page = await getAdminDrones({ page: 1, size: 100 }, { silent: true })
    if (seq !== fleetSeq || !alive) return
    fleetDrones.value = page.items
    fleetError.value = ''
    fleetLastUpdated.value = formatDateTime(new Date(), 'time')
  } catch (err) {
    if (seq !== fleetSeq) return
    fleetError.value = fleetDrones.value.length > 0 ? '机队状态刷新失败，正在自动重试' : getErrorMessage(err, '机队状态加载失败')
  } finally {
    if (seq === fleetSeq) fleetLoading.value = false
  }
}

async function loadNests(force = false): Promise<void> {
  if (nestsLoaded.value && !force) return
  const seq = ++nestsSeq
  try {
    const page = await getAdminNests({ page: 1, size: 100 }, { silent: true })
    if (seq !== nestsSeq || !alive) return
    nests.value = page.items
    nestsLoaded.value = true
    nestsError.value = ''
  } catch (err) {
    if (seq !== nestsSeq || !alive) return
    nestsError.value = getErrorMessage(err, '机巢底图加载失败')
  }
}

async function loadSelected(silent = false): Promise<void> {
  const id = selectedOrderId.value
  if (id === null) return
  const seq = ++traceSeq
  traceAbort?.abort()
  const controller = new AbortController()
  traceAbort = controller
  if (!silent) detailLoading.value = true
  try {
    const [detailData, trackingData] = await Promise.all([
      getOrderDetail(id, { silent: true, signal: controller.signal }),
      getOrderTracking(id, { silent: true, signal: controller.signal }),
    ])
    if (seq !== traceSeq || selectedOrderId.value !== id || !alive) return
    const previousStatus = selectedDetail.value?.status
    selectedDetail.value = detailData
    tracking.value = trackingData
    detailError.value = ''
    liveError.value = ''
    if (detailData.status !== 'READY') {
      candidateSeq += 1
      candidates.value = null
      selectedCandidateId.value = null
      candidatesError.value = ''
      candidatesLoading.value = false
    } else if (previousStatus !== 'READY') {
      void loadCandidates()
    }
  } catch (err) {
    if (seq !== traceSeq || selectedOrderId.value !== id) return
    if (!selectedDetail.value) detailError.value = getErrorMessage(err, '订单追踪信息加载失败，请稍后重试')
    else liveError.value = '实时追踪暂时中断，2 秒后自动重试'
  } finally {
    if (seq === traceSeq) detailLoading.value = false
  }
}

async function loadCandidates(silent = false): Promise<void> {
  const detail = selectedDetail.value
  const id = selectedOrderId.value
  if (!detail || id === null || detail.status !== 'READY') return
  const seq = ++candidateSeq
  if (!silent) candidatesLoading.value = true
  try {
    const data = await getDispatchCandidates(id, { silent: true })
    if (seq !== candidateSeq || selectedOrderId.value !== id || selectedDetail.value?.status !== 'READY' || !alive) return
    candidates.value = data
    candidatesError.value = ''
    const current = data.candidates.find((item) => item.droneId === selectedCandidateId.value)
    if (!current || !current.eligible) {
      const top = data.candidates
        .filter((item) => item.eligible)
        .slice()
        .sort((a, b) => (a.rank ?? 999) - (b.rank ?? 999))[0]
      selectedCandidateId.value = top ? top.droneId : null
    }
  } catch (err) {
    if (seq !== candidateSeq || selectedOrderId.value !== id) return
    if (candidates.value) candidatesError.value = '候选列表刷新失败，稍后自动重试'
    else candidatesError.value = getErrorMessage(err, '候选无人机加载失败，请稍后重试')
  } finally {
    if (seq === candidateSeq) candidatesLoading.value = false
  }
}

async function selectOrderById(id: number): Promise<void> {
  if (selectedOrderId.value === id && selectedDetail.value?.id === id && !detailError.value) {
    await loadSelected(true)
    if (selectedDetail.value?.status === 'READY') await loadCandidates(true)
    return
  }
  traceAbort?.abort()
  traceSeq += 1
  candidateSeq += 1
  selectedOrderId.value = id
  selectedDetail.value = null
  tracking.value = null
  candidates.value = null
  selectedCandidateId.value = null
  candidatesError.value = ''
  candidatesLoading.value = false
  detailError.value = ''
  liveError.value = ''
  await loadSelected(false)
}

function jumpToSection(section: 'queue' | 'map' | 'control' | 'side'): void {
  document.getElementById('dispatch-' + section)?.scrollIntoView({ block: 'start' })
}

function handleSelectOrder(order: OrderSummaryVO): void {
  void selectOrderById(order.id)
}

function handleTabChange(tab: DispatchQueueTab): void {
  queueTab.value = tab
  const list = listForTab(tab)
  if (selectedOrderId.value !== null && list.some((item) => item.id === selectedOrderId.value)) return
  if (list.length > 0) void selectOrderById(list[0].id)
}

function handleFleetSelectOrder(orderId: number): void {
  const tab = findTabOfOrder(orderId)
  if (tab) queueTab.value = tab
  void selectOrderById(orderId)
}

function handleSelectCandidate(droneId: number): void {
  const candidate = candidates.value?.candidates.find((item) => item.droneId === droneId)
  if (!candidate || !candidate.eligible) return
  selectedCandidateId.value = droneId
}

/* ------------------------------ 轮询与刷新 ------------------------------ */
function stopPolling(): void {
  if (traceTimer !== undefined) {
    window.clearInterval(traceTimer)
    traceTimer = undefined
  }
  if (fleetTimer !== undefined) {
    window.clearInterval(fleetTimer)
    fleetTimer = undefined
  }
}

async function pollSelected(): Promise<void> {
  if (!alive || document.hidden || selectedOrderId.value === null) return
  if (TERMINAL_STATUSES.includes(orderStatus.value)) return
  if (tracePolling) return
  tracePolling = true
  try {
    await loadSelected(true)
  } finally {
    tracePolling = false
  }
}

async function pollFleetAndQueues(): Promise<void> {
  if (!alive || document.hidden) return
  if (!fleetPolling) {
    fleetPolling = true
    try {
      await loadFleet(true)
    } finally {
      fleetPolling = false
    }
  }
  pollTick += 1
  if (pollTick % 2 !== 0) return
  if (!queuePolling) {
    queuePolling = true
    try {
      await loadQueues(true)
    } finally {
      queuePolling = false
    }
    if (selectedOrderId.value === null) {
      const first = listForTab(queueTab.value)[0] ?? pendingOrders.value[0] ?? activeOrders.value[0] ?? exceptionOrders.value[0] ?? null
      if (first) {
        const tab = findTabOfOrder(first.id)
        if (tab && listForTab(queueTab.value).length === 0) queueTab.value = tab
        void selectOrderById(first.id)
      }
    } else if (selectedDetail.value?.status === 'READY' && !candidatesLoading.value) {
      void loadCandidates(true)
    }
  }
}

function startPolling(): void {
  stopPolling()
  pollTick = 0
  traceTimer = window.setInterval(() => {
    void pollSelected()
  }, 2000)
  fleetTimer = window.setInterval(() => {
    void pollFleetAndQueues()
  }, 2500)
}

async function refreshAll(): Promise<void> {
  if (pageRefreshing.value) return
  pageRefreshing.value = true
  try {
    await Promise.all([loadQueues(false), loadFleet(false), loadNests(true)])
    if (selectedOrderId.value !== null) {
      await loadSelected(false)
      if (selectedDetail.value?.status === 'READY') await loadCandidates()
    } else {
      const first = listForTab(queueTab.value)[0] ?? pendingOrders.value[0] ?? activeOrders.value[0] ?? exceptionOrders.value[0] ?? null
      if (first) {
        const tab = findTabOfOrder(first.id)
        if (tab) queueTab.value = tab
        await selectOrderById(first.id)
      }
    }
  } finally {
    pageRefreshing.value = false
  }
}

function handleVisibilityChange(): void {
  if (document.hidden) {
    stopPolling()
    return
  }
  if (!alive) return
  if (selectedOrderId.value !== null) {
    void loadSelected(true)
    if (selectedDetail.value?.status === 'READY') void loadCandidates(true)
  }
  void loadFleet(true)
  void loadQueues(true)
  startPolling()
}

/* ------------------------------ 派单 ------------------------------ */
async function afterDispatchSuccess(message: string): Promise<void> {
  queueTab.value = 'active'
  candidateSeq += 1
  candidates.value = null
  selectedCandidateId.value = null
  candidatesError.value = ''
  candidatesLoading.value = false
  ElMessage.success(message)
  await Promise.all([loadQueues(true), loadFleet(true)])
  await loadSelected(true)
}

async function handleAutoDispatch(): Promise<void> {
  const order = selectedDetail.value
  if (!order || autoBusy.value || assignBusy.value) return
  if (order.status !== 'READY') {
    ElMessage.warning('仅待派单状态的订单可以派单，请刷新后重试')
    return
  }
  autoBusy.value = true
  try {
    const result = await dispatchOrderAuto(order.id, { silent: true })
    const message = result.idempotent
      ? `订单此前已派单（幂等返回）：${result.droneCode} · ${result.taskNo}`
      : `自动派单成功：${result.droneCode} 已接单，任务 ${result.taskNo}`
    await afterDispatchSuccess(message)
  } catch (err) {
    if (err instanceof ApiError && err.code === 60000) {
      if (isDispatchFailure(err.data)) {
        dispatchFailure.value = err.data
        failureDialogVisible.value = true
      } else {
        ElMessage.warning(err.message || '当前没有满足硬条件的无人机')
      }
      void loadCandidates(true)
    } else if (err instanceof ApiError && err.code === 60001) {
      ElMessage.warning(err.message || '订单当前不是待派单状态，正在刷新队列')
      await refreshAll()
    } else {
      ElMessage.error(getErrorMessage(err, '自动派单失败，请稍后重试'))
      await Promise.all([loadQueues(true), loadFleet(true), loadSelected(true), loadCandidates(true)])
    }
  } finally {
    autoBusy.value = false
  }
}

async function handleAssign(): Promise<void> {
  const order = selectedDetail.value
  const candidate = selectedCandidate.value
  if (!order || !candidate || order.status !== 'READY' || autoBusy.value || assignBusy.value) return
  if (!candidate.eligible) {
    ElMessage.warning('该候选无人机不满足派单条件，请重新选择')
    return
  }
  try {
    await ElMessageBox.confirm(
      `确认将订单 ${order.orderNo} 人工指派给 ${candidate.droneCode}？\n\n所属机巢：${candidate.nestName}（${candidate.nestStatus === 'ENABLED' ? '启用中' : '已停用'}）\n到店距离：${candidate.distanceToPickup} 坐标单位 · 当前电量 ${candidate.batteryPercent}% · 需求电量 ${candidate.requiredEnergy}%\n订单重量：${candidate.orderWeightGrams} g · 载重余量：${candidate.remainingPayloadGrams} g`,
      '人工派单确认',
      { confirmButtonText: '确认派单', cancelButtonText: '再想想', type: 'warning' },
    )
  } catch {
    return
  }
  assignBusy.value = true
  try {
    const result = await dispatchOrderAssign(order.id, { droneId: candidate.droneId }, { silent: true })
    const message = result.idempotent
      ? `订单此前已派单（幂等返回）：${result.droneCode} · ${result.taskNo}`
      : `人工派单成功：${result.droneCode} 已接单，任务 ${result.taskNo}`
    await afterDispatchSuccess(message)
  } catch (err) {
    ElMessage.error(getErrorMessage(err, '人工派单失败，请稍后重试'))
    await Promise.all([loadCandidates(true), loadSelected(true), loadQueues(true), loadFleet(true)])
  } finally {
    assignBusy.value = false
  }
}

function retryAfterFailure(): void {
  failureDialogVisible.value = false
  if (selectedDetail.value?.status === 'READY') void loadCandidates()
}

/* ------------------------------ 手动推进 ------------------------------ */
async function handleAdvance(event: AdvanceEvent): Promise<void> {
  const order = selectedDetail.value
  const meta = ADVANCE_EVENT_META[event]
  if (!order || advancingEvent.value) return
  try {
    await ElMessageBox.confirm(`${meta.confirmDescription}\n\n订单：${order.orderNo}`, meta.confirmTitle, {
      confirmButtonText: meta.title,
      cancelButtonText: '取消',
      type: 'warning',
    })
  } catch {
    return
  }
  advancingEvent.value = event
  try {
    const updated = await advanceOrderDelivery(order.id, { event }, { silent: true })
    selectedDetail.value = updated
    ElMessage.success(`已执行「${meta.title}」`)
    await Promise.all([loadSelected(true), loadQueues(true), loadFleet(true)])
  } catch (err) {
    ElMessage.error(getErrorMessage(err, '状态推进失败，请稍后重试'))
    await Promise.all([loadSelected(true), loadQueues(true), loadFleet(true)])
  } finally {
    advancingEvent.value = null
  }
}

/* ------------------------------ 异常登记 / 恢复 / 关闭 ------------------------------ */
function openExceptionDialog(): void {
  exceptionReason.value = ''
  exceptionFormError.value = ''
  exceptionDialogVisible.value = true
}

function fillExceptionReason(reason: string): void {
  exceptionReason.value = reason
  exceptionFormError.value = ''
}

async function submitException(): Promise<void> {
  const order = selectedDetail.value
  if (!order || exceptionSubmitting.value) return
  const reason = exceptionReason.value.trim()
  if (!reason) {
    exceptionFormError.value = '请填写异常原因（1–200 字）'
    return
  }
  if (reason.length > 200) {
    exceptionFormError.value = '异常原因不能超过 200 字'
    return
  }
  exceptionSubmitting.value = true
  try {
    const updated = await registerOrderException(order.id, { reason }, { silent: true })
    exceptionDialogVisible.value = false
    selectedDetail.value = updated
    queueTab.value = 'exception'
    candidateSeq += 1
    candidates.value = null
    selectedCandidateId.value = null
    candidatesError.value = ''
    ElMessage.success('配送异常已登记，订单已进入异常队列')
    await Promise.all([loadQueues(true), loadFleet(true)])
    await loadSelected(true)
  } catch (err) {
    exceptionFormError.value = getErrorMessage(err, '异常登记失败，请稍后重试')
  } finally {
    exceptionSubmitting.value = false
  }
}

async function handleResolve(decision: ExceptionDecision): Promise<void> {
  const order = selectedDetail.value
  if (!order || order.status !== 'EXCEPTION' || exceptionBusy.value) return
  const meta = EXCEPTION_DECISION_META[decision]
  try {
    await ElMessageBox.confirm(`${meta.confirmDescription}\n\n订单：${order.orderNo}`, meta.confirmTitle, {
      confirmButtonText: meta.confirmButton,
      cancelButtonText: '取消',
      type: decision === 'CLOSE' ? 'warning' : 'info',
    })
  } catch {
    return
  }
  exceptionBusy.value = true
  try {
    const updated = await resolveOrderException(order.id, { decision }, { silent: true })
    selectedDetail.value = updated
    if (decision === 'REOPEN') {
      queueTab.value = 'pending'
      ElMessage.success('订单已恢复为待派单，可重新自动或人工派单')
      await Promise.all([loadQueues(true), loadFleet(true)])
      await loadSelected(true)
      await loadCandidates()
    } else {
      candidateSeq += 1
      candidates.value = null
      selectedCandidateId.value = null
      ElMessage.success('异常已关闭：订单已取消，并生成模拟退款编号')
      await Promise.all([loadQueues(true), loadFleet(true)])
      await loadSelected(true)
    }
  } catch (err) {
    ElMessage.error(getErrorMessage(err, '异常处理失败，请稍后重试'))
    await Promise.all([loadSelected(true), loadQueues(true), loadFleet(true)])
  } finally {
    exceptionBusy.value = false
  }
}

function openTrackingFromDetail(): void {
  detailDrawerVisible.value = false
  trackingDrawerVisible.value = true
}

/* ------------------------------ 生命周期 ------------------------------ */
onMounted(async () => {
  alive = true
  const tabQuery = String(route.query.tab ?? '')
  const hasTabQuery = tabQuery === 'pending' || tabQuery === 'active' || tabQuery === 'exception'
  if (hasTabQuery) queueTab.value = tabQuery as DispatchQueueTab
  void loadNests()
  try {
    await Promise.all([loadQueues(false), loadFleet(false)])
    if (!alive) return
    const orderIdQuery = Number(route.query.orderId)
    if (Number.isFinite(orderIdQuery) && orderIdQuery > 0) {
      const foundTab = findTabOfOrder(orderIdQuery)
      if (foundTab) queueTab.value = foundTab
      selectedOrderId.value = orderIdQuery
      await loadSelected(false)
    } else {
      const currentList = listForTab(queueTab.value)
      const first =
        currentList[0] ??
        (!hasTabQuery ? pendingOrders.value[0] ?? activeOrders.value[0] ?? exceptionOrders.value[0] ?? null : null)
      if (first) {
        const tab = findTabOfOrder(first.id)
        if (tab && currentList.length === 0) queueTab.value = tab
        await selectOrderById(first.id)
      }
    }
    if (!alive) return
    startPolling()
    document.addEventListener('visibilitychange', handleVisibilityChange)
  } finally {
    initializing.value = false
  }
})

onBeforeUnmount(() => {
  alive = false
  stopPolling()
  document.removeEventListener('visibilitychange', handleVisibilityChange)
  traceAbort?.abort()
  queueSeq += 1
  traceSeq += 1
  candidateSeq += 1
  fleetSeq += 1
  nestsSeq += 1
})
const showMapDetails = ref(false)
</script>

<template>
  <div class="page dispatch-page">
    <PageHeader
      eyebrow="AIR OPS · 调度中心"
      title="调度中心"
      description="选择订单，匹配无人机，跟踪配送进度并处理异常。"
    >
      <template #actions>
        <span class="dispatch-live"><span class="live-dot"></span>轨迹每 2 秒更新 · 机队每 2.5 秒更新</span>
        <el-button :icon="Refresh" :loading="pageRefreshing" @click="refreshAll">刷新全部</el-button>
      </template>
    </PageHeader>

    <!-- 顶部关键数量 -->
    <div class="dstat-grid">
      <StatCard
        label="待派订单"
        :value="pendingStatValue"
        suffix="单"
        :hint="pendingStatHint"
        :icon="Tickets"
        tone="teal"
        :loading="initializing"
      />
      <StatCard
        label="进行中配送"
        :value="activeStatValue"
        suffix="单"
        :hint="activeStatHint"
        :icon="Promotion"
        tone="sky"
        :loading="initializing"
      />
      <StatCard
        label="异常订单"
        :value="exceptionStatValue"
        suffix="单"
        :hint="exceptionStatHint"
        :icon="WarningFilled"
        tone="rose"
        :loading="initializing"
      />
      <StatCard
        label="待命无人机"
        :value="standbyStatValue"
        suffix="架"
        :hint="standbyStatHint"
        :icon="Cpu"
        tone="indigo"
        :loading="initializing || (fleetLoading && fleetDrones.length === 0)"
      />
    </div>

    <nav class="dispatch-jump" aria-label="调度分区">
      <button type="button" @click="jumpToSection('queue')">订单队列</button>
      <button type="button" @click="jumpToSection('map')">地图</button>
      <button type="button" :disabled="!selectedDetail" @click="jumpToSection('side')">{{ isReady ? '选机派单' : '订单追踪' }}</button>
      <button type="button" :disabled="!selectedDetail" @click="jumpToSection('control')">配送控制</button>
    </nav>
    <section class="dispatch-grid">
      <!-- 左：调度队列 -->
      <div id="dispatch-queue" class="area-queue">
        <DispatchQueue
          :pending="pendingOrders"
          :active="activeOrders"
          :exceptions="exceptionOrders"
          :tab="queueTab"
          :selected-id="selectedOrderId"
          :loading="queuesLoading"
          :error="queuesError"
          :last-updated="queueLastUpdated"
          @update:tab="handleTabChange"
          @select="handleSelectOrder"
          @refresh="loadQueues(false)"
        />
      </div>

      <!-- 中：模拟地图 + 配送控制 -->
      <div class="area-center">
        <section id="dispatch-map" class="map-card surface-card">
          <header class="map-head">
            <div class="mh-left">
              <span class="mh-icon" aria-hidden="true"><el-icon><MapLocation /></el-icon></span>
              <div class="mh-text">
                <div class="mh-title-row">
                  <h2 class="mh-title">重庆邮电大学</h2>
                  <span class="mh-badge">模拟配送</span>
                </div>

              </div>
            </div>
            <div class="mh-actions">
              <el-button size="small" :aria-pressed="showMapDetails" @click="showMapDetails = !showMapDetails">
                {{ showMapDetails ? '精简地图' : '显示图层' }}
              </el-button>
              <el-button size="small" :icon="Tickets" :disabled="!selectedDetail" @click="detailDrawerVisible = true">订单详情</el-button>
              <el-button size="small" type="primary" plain :icon="Compass" :disabled="!selectedDetail" @click="trackingDrawerVisible = true">轨迹与时间线</el-button>
            </div>
          </header>

          <div class="map-wrap">
            <RouteMap campus :simplified="!showMapDetails" :detail="selectedDetail" :tracking="tracking" :nests="nests" :highlight-nest-id="highlightNestId" />
            <div v-if="selectedOrderId !== null && detailLoading && !selectedDetail" class="map-overlay-state">
              <span class="map-spinner" aria-hidden="true"></span>
              <span>正在加载订单与模拟航迹…</span>
            </div>
            <div v-else-if="selectedOrderId !== null && detailError && !selectedDetail" class="map-overlay-state is-error">
              <ErrorState compact title="订单追踪加载失败" :message="detailError" :retrying="detailLoading" @retry="loadSelected(false)" />
            </div>
          </div>

          <div v-if="nestsError" class="map-warn">
            <el-icon><WarningFilled /></el-icon>
            <span>机巢底图加载失败：{{ nestsError }}</span>
            <button type="button" class="link-text" @click="loadNests(true)">重新加载</button>
          </div>

          <div v-if="selectedDetail" class="map-order-strip">
            <div class="mos-main">
              <div class="mos-row1">
                <span class="mos-no mono">{{ selectedDetail.orderNo }}</span>
                <StatusTag kind="order" :value="selectedDetail.status" :label="selectedDetail.statusLabel" size="sm" />
                <span v-if="tracking?.drone" class="mos-drone">
                  <span class="mos-drone-dot"></span>{{ tracking.drone.code }} 执飞
                </span>
              </div>
              <div class="mos-route">
                <span class="mos-point is-pickup">
                  <i></i>{{ selectedDetail.pickupName || selectedDetail.merchantName }}
                  <em class="num">({{ coordFmt(selectedDetail.pickupX) }}, {{ coordFmt(selectedDetail.pickupY) }})</em>
                </span>
                <el-icon class="mos-arrow"><Right /></el-icon>
                <span class="mos-point is-receiver">
                  <i></i>{{ selectedDetail.receiverName }} · {{ selectedDetail.receiverAddress }}
                  <em class="num">({{ coordFmt(selectedDetail.receiverX) }}, {{ coordFmt(selectedDetail.receiverY) }})</em>
                </span>
              </div>
              <div class="mos-meta">
                <span>金额 <b class="num">{{ formatMoney(selectedDetail.totalAmount) }}</b></span>
                <span>重量 <b>{{ formatWeight(selectedDetail.totalWeightGrams) }}</b></span>
                <span>商品 {{ selectedDetail.itemCount }} 件</span>
                <span v-if="selectedDetail.remark" class="mos-remark">备注：{{ selectedDetail.remark }}</span>
              </div>
            </div>
            <div class="mos-time">
              <span class="mos-time-label">{{ waitInfo.label }}</span>
              <span class="mos-time-value num">{{ waitInfo.value }}</span>
            </div>
          </div>
        </section>

        <!-- 配送控制 -->
        <section v-if="selectedDetail" id="dispatch-control" class="control-card surface-card">
          <header class="ctrl-head">
            <div class="ctrl-heading">
              <span class="ctrl-icon" aria-hidden="true"><el-icon><Operation /></el-icon></span>
              <div class="ctrl-text">
                <div class="ctrl-title-row">
                  <h2 class="ctrl-title">配送控制</h2>
                  <span class="ctrl-badge">合法动作由后端下发</span>
                </div>
                <p class="ctrl-sub">每次推进都会二次确认，并写入状态日志与模拟轨迹点；不允许跳级或回退。</p>
              </div>
            </div>
            <el-button v-if="canRegisterException" size="small" type="danger" plain :icon="Warning" @click="openExceptionDialog">登记异常</el-button>
          </header>

          <div class="ctrl-body">
            <!-- 异常订单 -->
            <template v-if="isException">
              <div class="exc-panel">
                <div class="exc-head">
                  <span class="exc-icon" aria-hidden="true"><el-icon><WarningFilled /></el-icon></span>
                  <div class="exc-text">
                    <p class="exc-title">订单处于异常状态</p>
                    <p class="exc-reason">{{ selectedDetail.exceptionReason || '管理员已登记异常' }}</p>
                    <p class="exc-meta">
                      登记时间 {{ formatDateTime(selectedDetail.exceptionAt, 'minute') }} ·
                      <span :class="selectedDetail.exceptionRecoverable ? 'is-ok' : 'is-no'">
                        {{ selectedDetail.exceptionRecoverable ? '当前阶段可恢复为待派单（无人机已释放）' : '空中异常不可恢复，只能关闭取消' }}
                      </span>
                    </p>
                  </div>
                </div>
                <div class="exc-actions">
                  <el-button
                    v-if="resolveDecisions.includes('REOPEN')"
                    type="primary"
                    :icon="RefreshLeft"
                    :loading="exceptionBusy"
                    :disabled="exceptionBusy"
                    @click="handleResolve('REOPEN')"
                  >
                    恢复为待派单
                  </el-button>
                  <el-button
                    v-if="resolveDecisions.includes('CLOSE')"
                    type="danger"
                    plain
                    :loading="exceptionBusy"
                    :disabled="exceptionBusy"
                    @click="handleResolve('CLOSE')"
                  >
                    关闭异常并取消订单
                  </el-button>
                  <span class="exc-actions-note">恢复 = 回到待派单可重新派单；关闭 = 订单取消并生成模拟退款。</span>
                </div>
              </div>
            </template>

            <template v-else>
              <ol class="flow-steps" aria-label="配送任务阶段">
                <li
                  v-for="(step, index) in FLOW_STEPS"
                  :key="step.key"
                  class="flow-step"
                  :class="{
                    'is-done': currentFlowIndex >= 0 && index < currentFlowIndex,
                    'is-current': currentFlowIndex === index,
                    'is-pending': currentFlowIndex >= 0 && index > currentFlowIndex,
                  }"
                >
                  <span class="fs-node">
                    <el-icon v-if="currentFlowIndex >= 0 && index < currentFlowIndex"><Check /></el-icon>
                    <template v-else>{{ index + 1 }}</template>
                  </span>
                  <span class="fs-label">{{ step.label }}</span>
                  <span v-if="index < FLOW_STEPS.length - 1" class="fs-line" aria-hidden="true"></span>
                </li>
              </ol>

              <template v-if="allowedEvents.length > 0">
                <div class="advance-grid">
                  <button
                    v-for="meta in allowedEvents"
                    :key="meta.event"
                    type="button"
                    class="advance-btn"
                    :class="[`tone-${meta.tone}`, { 'is-busy': advancingEvent === meta.event }]"
                    :disabled="advancingEvent !== null"
                    :aria-busy="advancingEvent === meta.event"
                    @click="handleAdvance(meta.event)"
                  >
                    <span class="adv-icon" aria-hidden="true">
                      <el-icon v-if="advancingEvent === meta.event" class="is-spin"><Refresh /></el-icon>
                      <el-icon v-else><component :is="EVENT_ICONS[meta.event]" /></el-icon>
                    </span>
                    <span class="adv-text">
                      <b>{{ meta.title }}</b>
                      <small>{{ meta.description }}</small>
                    </span>
                    <span v-if="advancingEvent === meta.event" class="adv-busy">提交中…</span>
                    <el-icon v-else class="adv-arrow"><Right /></el-icon>
                  </button>
                </div>
                <p class="ctrl-footnote">
                  仅展示后端下发的合法推进动作（allowedEvents，当前 {{ allowedEvents.length }} 项）；推进后自动刷新，失效动作立即消失。
                </p>
              </template>
              <div v-else class="ctrl-hint">
                <el-icon><Clock /></el-icon>
                <span>{{ controlHint }}</span>
              </div>
            </template>
          </div>
        </section>
      </div>

      <!-- 右：智能选机 / 订单追踪 -->
      <div id="dispatch-side" class="area-side">
        <template v-if="selectedOrderId === null && !detailLoading">
          <section class="side-empty surface-card">
            <EmptyState
              compact
              title="尚未选择订单"
              description="从左侧调度队列选择一笔订单：待派订单展示候选选机，进行中订单展示实时追踪与推进控制。"
            />
          </section>
        </template>

        <template v-else-if="detailLoading && !selectedDetail">
          <section class="side-skeleton surface-card" aria-label="正在加载订单">
            <div class="side-sk-head">
              <div class="sk" style="width: 36px; height: 36px; border-radius: 11px"></div>
              <div class="side-sk-col">
                <div class="sk sk-line" style="width: 46%; height: 14px"></div>
                <div class="sk sk-line" style="width: 62%; height: 10px"></div>
              </div>
            </div>
            <div class="sk" style="height: 74px; border-radius: 12px"></div>
            <div class="sk" style="height: 118px; border-radius: 13px"></div>
            <div class="sk" style="height: 96px; border-radius: 13px"></div>
          </section>
        </template>

        <template v-else-if="detailError && !selectedDetail">
          <section class="side-error surface-card">
            <ErrorState compact title="订单信息加载失败" :message="detailError" :retrying="detailLoading" @retry="loadSelected(false)" />
          </section>
        </template>

        <template v-else-if="selectedDetail && isReady">
          <CandidateList
            :candidates="candidates"
            :loading="candidatesLoading"
            :error="candidatesError"
            :selected-drone-id="selectedCandidateId"
            :auto-busy="autoBusy"
            :assign-busy="assignBusy"
            @refresh="loadCandidates()"
            @auto="handleAutoDispatch"
            @assign="handleAssign"
            @select="handleSelectCandidate"
          />
        </template>

        <template v-else-if="selectedDetail">
          <section class="side-track surface-card" aria-label="订单追踪">
            <header class="side-head">
              <div class="side-heading">
                <span class="side-icon" aria-hidden="true"><el-icon><Compass /></el-icon></span>
                <div>
                  <h2 class="side-title">订单追踪</h2>
                  <p class="side-sub mono">{{ selectedDetail.orderNo }}</p>
                </div>
              </div>
              <button
                type="button"
                class="side-refresh"
                :class="{ 'is-loading': detailLoading }"
                aria-label="刷新当前订单追踪"
                title="刷新当前订单"
                @click="loadSelected(false)"
              >
                <el-icon><Refresh /></el-icon>
              </button>
            </header>

            <div class="side-body">
              <div v-if="!selectedInAnyQueue" class="inline-alert is-info side-orphan">
                <el-icon><InfoFilled /></el-icon>
                <span>该订单已不在当前调度队列中（当前状态：{{ selectedDetail.statusLabel }}），详情仍保留展示；可从左侧选择其他订单。</span>
              </div>
              <div v-if="liveError" class="inline-alert is-warn side-live-error">
                <el-icon><WarningFilled /></el-icon><span>{{ liveError }}</span>
              </div>

              <div class="st-progress">
                <div class="stp-top">
                  <div>
                    <span class="stp-kicker">当前阶段</span>
                    <b class="stp-phase">{{ tracking?.phaseLabel || selectedDetail.statusLabel }}</b>
                  </div>
                  <div class="stp-eta">
                    <span>{{ etaText }}</span>
                    <small v-if="tracking?.standardSpeed">{{ tracking.automaticFlight ? '自动模拟' : '手动演示' }} · 标准速度 {{ tracking.standardSpeed }} 坐标单位/秒</small>
                    <small>阶段估算 · 教学模拟</small>
                  </div>
                </div>
                <div class="stp-bar" role="progressbar" :aria-valuenow="progress" aria-valuemin="0" aria-valuemax="100" aria-label="航迹进度">
                  <span :style="{ width: `${progress}%` }"></span>
                </div>
                <div class="stp-foot">
                  <span>航迹进度 <b class="num">{{ progress }}%</b></span>
                  <span>{{ tracking?.traveled?.length ?? 0 }} / {{ tracking?.route?.length ?? 0 }} 航点</span>
                </div>
              </div>

              <!-- 无人机信息 -->
              <div class="st-block">
                <div class="st-block-head">
                  <h3>执飞无人机</h3>
                  <StatusTag v-if="tracking?.drone" kind="drone" :value="tracking.drone.status" :label="tracking.drone.statusLabel" size="sm" />
                </div>
                <template v-if="tracking?.drone">
                  <div class="st-drone-top">
                    <span class="st-drone-code mono">{{ tracking.drone.code }}</span>
                    <span class="st-drone-model">{{ tracking.drone.model }}</span>
                  </div>
                  <div class="st-battery">
                    <div class="st-battery-head">
                      <span>当前电量</span>
                      <span class="num">{{ tracking.drone.batteryPercent }}%</span>
                    </div>
                    <div class="st-battery-track">
                      <span
                        class="st-battery-fill"
                        :class="batteryTone(tracking.drone.batteryPercent)"
                        :style="{ width: `${Math.max(0, Math.min(100, tracking.drone.batteryPercent))}%` }"
                      ></span>
                    </div>
                  </div>
                  <div class="st-kv">
                    <div><span>所属机巢</span><b>{{ tracking.drone.nestName }}</b></div>
                    <div><span>当前载重</span><b>{{ tracking.drone.currentLoadGrams }} / {{ tracking.drone.maxPayloadGrams }} g</b></div>
                    <div><span>当前任务</span><b class="mono">{{ tracking.task?.taskNo || '—' }}</b></div>
                    <div>
                      <span>当前位置</span>
                      <b class="num">{{ tracking.currentPosition ? `${coordFmt(tracking.currentPosition.x)}, ${coordFmt(tracking.currentPosition.y)}` : '—' }}</b>
                    </div>
                  </div>
                </template>
                <p v-else class="st-empty-text">该订单暂无关联无人机（尚未派单或资源已释放）。</p>
              </div>

              <!-- 时间线预览 -->
              <div class="st-block st-timeline">
                <div class="st-block-head">
                  <h3>状态时间线</h3>
                  <span class="st-count">共 {{ timelineAll.length }} 条</span>
                </div>
                <OrderTimeline :items="timelinePreview" compact />
                <button v-if="timelineAll.length > 3" type="button" class="st-more" @click="trackingDrawerVisible = true">
                  查看全部 {{ timelineAll.length }} 条流转记录
                  <el-icon><ArrowRight /></el-icon>
                </button>
              </div>

              <div class="inline-alert is-info st-notice">
                <el-icon><InfoFilled /></el-icon>
                <span>{{ tracking?.simulationNotice || '飞行轨迹、位置、电量与预计送达时间均为教学模拟数据，不代表真实飞行。' }}</span>
              </div>
            </div>
          </section>
        </template>
      </div>
    </section>

    <!-- 机队实时状态 -->
    <FleetBoard
      :drones="fleetDrones"
      :loading="fleetLoading"
      :error="fleetError"
      :last-updated="fleetLastUpdated"
      :highlight-order-id="selectedOrderId"
      @refresh="loadFleet(false)"
      @select-order="handleFleetSelectOrder"
    />

    <!-- 异常登记弹窗 -->
    <el-dialog v-model="exceptionDialogVisible" title="登记配送异常" width="540px" :close-on-click-modal="false" append-to-body>
      <div class="exc-dialog">
        <div class="inline-alert is-warn">
          <el-icon><WarningFilled /></el-icon>
          <span>{{ exceptionImpact }}</span>
        </div>
        <div class="ed-field">
          <div class="ed-label-row">
            <label for="exception-reason" class="ed-label">异常原因 <em>*</em></label>
            <span class="ed-count num">{{ exceptionReason.trim().length }} / 200</span>
          </div>
          <el-input
            id="exception-reason"
            v-model="exceptionReason"
            type="textarea"
            :rows="4"
            maxlength="200"
            placeholder="请描述异常情况（1–200 字），例如：收货点临时无法安全降落…"
            @input="exceptionFormError = ''"
          />
          <p v-if="exceptionFormError" class="ed-error" role="alert">{{ exceptionFormError }}</p>
        </div>
        <div class="ed-quick">
          <span class="ed-quick-label">快捷原因</span>
          <button
            v-for="reason in EXCEPTION_QUICK_REASONS"
            :key="reason"
            type="button"
            class="ed-chip"
            :class="{ 'is-on': exceptionReason.trim() === reason }"
            @click="fillExceptionReason(reason)"
          >
            {{ reason }}
          </button>
        </div>
        <p class="ed-note">登记后将写入异常记录与状态日志；仅 READY / 装餐阶段可恢复为待派单，空中异常将由无人机安全返航且只能关闭取消。</p>
      </div>
      <template #footer>
        <el-button :disabled="exceptionSubmitting" @click="exceptionDialogVisible = false">取消</el-button>
        <el-button type="danger" :loading="exceptionSubmitting" @click="submitException">确认登记异常</el-button>
      </template>
    </el-dialog>

    <!-- 无候选解释弹窗（来自后端 409 / 60000 的 DispatchFailureVO） -->
    <el-dialog v-model="failureDialogVisible" title="无法自动派单" width="640px" append-to-body>
      <div v-if="dispatchFailure" class="failure-body">
        <div class="failure-hero">
          <span class="failure-icon" aria-hidden="true"><el-icon><WarningFilled /></el-icon></span>
          <div>
            <p class="failure-title">{{ dispatchFailure.reason || '当前没有满足硬条件的无人机' }}</p>
            <p class="failure-sub">
              订单 <span class="mono">{{ dispatchFailure.orderNo }}</span> · 订单重量 {{ selectedDetail?.totalWeightGrams ?? '—' }} g ·
              满足条件候选 {{ dispatchFailure.eligibleCount ?? 0 }} 架。本次未修改订单与任何无人机状态。
            </p>
          </div>
        </div>

        <div v-if="failureCandidates.length > 0" class="failure-list">
          <div class="failure-list-head">
            <span>逐机未通过原因</span>
            <span>共 {{ failureCandidates.length }} 架候选</span>
          </div>
          <ul>
            <li v-for="candidate in failureCandidates" :key="candidate.droneId">
              <div class="fc-head">
                <span class="fc-code mono">{{ candidate.droneCode }}</span>
                <StatusTag kind="drone" :value="candidate.status" :label="candidate.statusLabel" size="sm" />
                <span class="fc-nest">{{ candidate.nestName }}</span>
                <span class="fc-battery num">电量 {{ candidate.batteryPercent }}%</span>
              </div>
              <ul class="fc-reasons">
                <li v-for="(reason, index) in candidate.reasons" :key="index">{{ reason }}</li>
                <li v-if="!candidate.reasons || candidate.reasons.length === 0">不满足派单硬条件</li>
              </ul>
            </li>
          </ul>
        </div>
        <div v-else class="inline-alert">
          <el-icon><InfoFilled /></el-icon>
          <span>机队暂无可评估的候选档案，请检查「机队与机巢」是否已录入无人机。</span>
        </div>

        <div v-if="dispatchFailure.thresholds" class="failure-thresholds">
          <span>本次阈值</span>
          <span>单位耗电 {{ thresholdText(dispatchFailure.thresholds.energyPer100Units) }}%</span>
          <span>起飞 {{ thresholdText(dispatchFailure.thresholds.takeoffEnergyPercent) }}%</span>
          <span>降落 {{ thresholdText(dispatchFailure.thresholds.landingEnergyPercent) }}%</span>
          <span>安全余量 {{ thresholdText(dispatchFailure.thresholds.safetyMarginPercent) }}%</span>
          <span>充电目标 {{ thresholdText(dispatchFailure.thresholds.chargingTargetPercent) }}%</span>
        </div>
        <p class="failure-note">可等待无人机充电 / 返航完成、启用机巢后重试；也可展开右侧候选列表核对判定明细。</p>
      </div>
      <template #footer>
        <el-button @click="failureDialogVisible = false">知道了</el-button>
        <el-button type="primary" :icon="Refresh" @click="retryAfterFailure">刷新候选并重试</el-button>
      </template>
    </el-dialog>

    <!-- 只读详情与完整轨迹抽屉 -->
    <OrderDetailDrawer v-model="detailDrawerVisible" :order-id="selectedOrderId" mode="admin" @trace="openTrackingFromDetail" />
    <TrackingDrawer v-model="trackingDrawerVisible" :order-id="selectedOrderId" />
  </div>
</template>

<style scoped>
.dispatch-page {
  gap: 16px;
}
.dispatch-live {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 6px 11px;
  border-radius: 999px;
  background: #eefaf8;
  border: 1px solid #cdeee9;
  color: var(--wg-teal-700);
  font-size: 13px;
  font-weight: 600;
  white-space: nowrap;
}
.dispatch-live .live-dot {
  width: 6px;
  height: 6px;
}
.dstat-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 14px;
}

/* 三栏/两栏/单栏布局 */
.dispatch-grid {
  display: grid;
  grid-template-columns: 288px minmax(0, 1fr) 356px;
  grid-template-areas: 'queue center side';
  gap: 14px;
  align-items: start;
}
.area-queue {
  grid-area: queue;
  min-width: 0;
}
.area-center {
  grid-area: center;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 16px;
}
.area-side {
  grid-area: side;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 16px;
}
@media (max-width: 1439px) {
  .dispatch-grid {
    grid-template-columns: 278px minmax(0, 1fr);
    grid-template-areas:
      'queue center'
      'side side';
  }
}
@media (min-width: 1440px) {
  /* 三栏布局下候选面板内部滚动，避免 8 架候选把整页拉得过长 */
  .area-side :deep(.cand-panel) {
    max-height: calc(100vh - 128px);
  }
  .area-side :deep(.cand-panel .cp-head) {
    flex: none;
  }
  .area-side :deep(.cand-panel .cp-body) {
    flex: 1;
    min-height: 0;
    overflow-y: auto;
    overscroll-behavior: contain;
    padding-right: 10px;
    margin-right: -6px;
  }
  .area-side :deep(.cand-panel .cp-body) > * {
    flex-shrink: 0;
  }
}
@media (max-width: 1023px) {
  .dispatch-grid {
    grid-template-columns: minmax(0, 1fr);
    grid-template-areas:
      'queue'
      'center'
      'side';
  }
}
@media (max-width: 1100px) {
  .dstat-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

/* ------------------------------ 地图卡 ------------------------------ */
.map-card {
  overflow: hidden;
}
.map-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
  padding: 14px 18px 10px;
}
.mh-left {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}
.mh-icon {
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
.mh-text {
  min-width: 0;
}
.mh-title-row {
  display: flex;
  align-items: center;
  gap: 7px;
  flex-wrap: wrap;
}
.mh-title {
  font-size: 16px;
  font-weight: 750;
  color: var(--wg-ink-900);
  letter-spacing: -0.01em;
  line-height: 1.35;
}
.mh-badge {
  padding: 1px 7px;
  border-radius: 6px;
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 0.04em;
  color: var(--wg-teal-700);
  background: #e8f9f6;
  border: 1px solid #cdeee9;
}
.mh-sub {
  margin-top: 2px;
  font-size: 12px;
  color: var(--wg-ink-500);
}
.mh-actions {
  display: flex;
  align-items: center;
  gap: 7px;
  flex-wrap: wrap;
}
.map-wrap {
  position: relative;
  padding: 0 12px;
}
.map-overlay-state {
  position: absolute;
  inset: 0;
  z-index: 5;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
  border-radius: 16px;
  background: rgba(246, 251, 253, 0.88);
  backdrop-filter: blur(5px);
  color: var(--wg-ink-600);
  font-size: 14px;
  font-weight: 600;
}
.map-overlay-state.is-error {
  background: rgba(255, 251, 252, 0.94);
}
.map-spinner {
  width: 28px;
  height: 28px;
  border-radius: 50%;
  border: 2.5px solid #d3ecea;
  border-top-color: var(--wg-teal-600);
  animation: wg-spin 0.8s linear infinite;
}
.map-warn {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  margin: 8px 18px 0;
  padding: 7px 10px;
  border-radius: 9px;
  background: #fff8ec;
  border: 1px solid #f8e9ce;
  font-size: 12px;
  color: #92540a;
}
.map-warn .el-icon {
  font-size: 13px;
}
.map-warn .link-text {
  font-size: 12px;
}
.map-order-strip {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  margin: 10px 12px 12px;
  padding: 11px 13px;
  border-radius: 13px;
  background: linear-gradient(150deg, #f6fbfd 0%, #ffffff 70%);
  border: 1px solid #e7eff5;
}
.mos-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 5px;
}
.mos-row1 {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
}
.mos-no {
  font-size: 13px;
  font-weight: 650;
  color: var(--wg-ink-700);
  letter-spacing: 0.01em;
}
.mos-drone {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  font-weight: 600;
  color: var(--wg-teal-700);
  padding: 1px 7px;
  border-radius: 999px;
  background: #e9f9f6;
}
.mos-drone-dot {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: var(--wg-teal-500);
}
.mos-route {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 4px 6px;
  font-size: 14px;
  font-weight: 600;
  color: var(--wg-ink-800);
  line-height: 1.55;
}
.mos-point {
  display: inline-flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 4px;
  min-width: 0;
}
.mos-point i {
  flex: none;
  width: 7px;
  height: 7px;
  border-radius: 50%;
  border: 2px solid #fff;
  box-shadow: 0 0 0 1px #b9cfde;
}
.mos-point.is-pickup i {
  background: #f59e0b;
}
.mos-point.is-receiver i {
  background: #0ea5e9;
}
.mos-point em {
  font-style: normal;
  font-weight: 500;
  font-size: 12px;
  color: var(--wg-ink-400);
}
.mos-arrow {
  color: var(--wg-ink-300);
  font-size: 13px;
  flex: none;
}
.mos-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 3px 12px;
  font-size: 12px;
  color: var(--wg-ink-500);
  line-height: 1.55;
}
.mos-meta b {
  color: var(--wg-ink-800);
  font-weight: 650;
}
.mos-remark {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 100%;
}
.mos-time {
  flex: none;
  display: flex;
  flex-direction: column;
  justify-content: center;
  align-items: flex-end;
  gap: 1px;
  min-width: 90px;
  padding-left: 12px;
  border-left: 1px dashed #e3ecf3;
}
.mos-time-label {
  font-size: 12px;
  color: var(--wg-ink-400);
  letter-spacing: 0.02em;
}
.mos-time-value {
  font-size: 15px;
  font-weight: 750;
  color: var(--wg-teal-700);
  letter-spacing: -0.01em;
}

/* ------------------------------ 配送控制 ------------------------------ */
.control-card {
  overflow: hidden;
}
.ctrl-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
  padding: 15px 18px 10px;
}
.ctrl-heading {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}
.ctrl-icon {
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
.ctrl-text {
  min-width: 0;
}
.ctrl-title-row {
  display: flex;
  align-items: center;
  gap: 7px;
  flex-wrap: wrap;
}
.ctrl-title {
  font-size: 16px;
  font-weight: 750;
  color: var(--wg-ink-900);
  letter-spacing: -0.01em;
  line-height: 1.35;
}
.ctrl-badge {
  padding: 1px 7px;
  border-radius: 6px;
  font-size: 12px;
  font-weight: 600;
  color: var(--wg-ink-500);
  background: #f2f6fa;
  border: 1px solid #e8eff5;
  white-space: nowrap;
}
.ctrl-sub {
  margin-top: 2px;
  font-size: 12px;
  color: var(--wg-ink-500);
  line-height: 1.5;
}
.ctrl-body {
  padding: 0 18px 16px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.flow-steps {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 0;
  padding: 10px 12px 8px;
  border-radius: 13px;
  background: #f8fbfc;
  border: 1px solid #edf3f7;
  overflow-x: auto;
  margin: 0;
  list-style: none;
}
.flow-step {
  position: relative;
  flex: 1;
  min-width: 70px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  text-align: center;
}
.fs-node {
  position: relative;
  z-index: 1;
  width: 24px;
  height: 24px;
  border-radius: 50%;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  font-weight: 700;
  background: #fff;
  border: 1.6px solid #d5e1eb;
  color: #546c84;
  line-height: 1;
  transition: all 0.2s ease;
}
.fs-label {
  font-size: 12px;
  font-weight: 600;
  color: #546c84;
  white-space: nowrap;
}
.fs-line {
  position: absolute;
  top: 11.5px;
  left: calc(50% + 16px);
  right: calc(-50% + 16px);
  height: 1.5px;
  background: #dde8f0;
  z-index: 0;
}
.flow-step.is-done .fs-node {
  background: #0d9488;
  border-color: #0d9488;
  color: #fff;
}
.flow-step.is-done .fs-label {
  color: var(--wg-teal-700);
}
.flow-step.is-done .fs-line {
  background: #9edcd4;
}
.flow-step.is-current .fs-node {
  background: #e9faf7;
  border-color: var(--wg-teal-500);
  color: var(--wg-teal-700);
  box-shadow: 0 0 0 4px rgba(20, 184, 166, 0.13);
}
.flow-step.is-current .fs-label {
  color: var(--wg-ink-900);
  font-weight: 700;
}

.advance-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(230px, 1fr));
  gap: 9px;
}
.advance-btn {
  --adv-accent: #0d9488;
  --adv-soft: rgba(13, 148, 136, 0.11);
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  padding: 10px 12px;
  border-radius: 13px;
  border: 1px solid #d9ebe8;
  background: linear-gradient(150deg, #f8fdfc, #ffffff);
  cursor: pointer;
  text-align: left;
  font-family: inherit;
  transition:
    border-color 0.18s ease,
    background 0.18s ease,
    box-shadow 0.18s ease,
    transform 0.18s ease;
}
.advance-btn.tone-teal {
  --adv-accent: #0d9488;
  --adv-soft: rgba(13, 148, 136, 0.11);
  border-color: #cfeae7;
}
.advance-btn.tone-sky {
  --adv-accent: #0284c7;
  --adv-soft: rgba(14, 165, 233, 0.12);
  border-color: #d5e9f5;
}
.advance-btn.tone-indigo {
  --adv-accent: #4f46e5;
  --adv-soft: rgba(99, 102, 241, 0.12);
  border-color: #dde0f7;
}
.advance-btn.tone-amber {
  --adv-accent: #b45309;
  --adv-soft: rgba(245, 158, 11, 0.14);
  border-color: #f2e4cb;
}
.advance-btn.tone-emerald {
  --adv-accent: #059669;
  --adv-soft: rgba(16, 185, 129, 0.12);
  border-color: #cdeade;
}
.advance-btn:hover:not(:disabled) {
  border-color: var(--adv-accent);
  background: #fff;
  transform: translateY(-1px);
  box-shadow: 0 16px 28px -22px rgba(13, 148, 136, 0.65);
}
.advance-btn:disabled {
  cursor: not-allowed;
  opacity: 0.62;
}
.advance-btn.is-busy {
  opacity: 1;
  border-color: var(--adv-accent);
}
.adv-icon {
  flex: none;
  width: 34px;
  height: 34px;
  border-radius: 10px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 17px;
  color: var(--adv-accent);
  background: var(--adv-soft);
}
.adv-text {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 1px;
}
.adv-text b {
  font-size: 13px;
  font-weight: 700;
  color: var(--wg-ink-900);
  line-height: 1.45;
}
.adv-text small {
  font-size: 12px;
  color: var(--wg-ink-500);
  line-height: 1.5;
}
.adv-arrow {
  flex: none;
  color: var(--adv-accent);
  font-size: 14px;
}
.adv-busy {
  flex: none;
  font-size: 12px;
  font-weight: 600;
  color: var(--adv-accent);
}
.is-spin {
  animation: wg-spin 0.8s linear infinite;
}
.ctrl-footnote {
  font-size: 12px;
  color: var(--wg-ink-400);
  line-height: 1.55;
}
.ctrl-footnote code {
  font-family: var(--wg-font-mono);
  font-size: 12px;
  padding: 1px 4px;
  border-radius: 4px;
  background: #f1f5f9;
  color: var(--wg-ink-600);
}
.ctrl-hint {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  padding: 10px 12px;
  border-radius: 11px;
  background: #f7fafc;
  border: 1px dashed #e2ebf2;
  font-size: 13px;
  line-height: 1.65;
  color: var(--wg-ink-600);
}
.ctrl-hint .el-icon {
  flex: none;
  margin-top: 2px;
  color: var(--wg-ink-400);
  font-size: 14px;
}

/* 异常面板 */
.exc-panel {
  display: flex;
  flex-direction: column;
  gap: 11px;
}
.exc-head {
  display: flex;
  gap: 11px;
  padding: 11px 12px;
  border-radius: 13px;
  background: #fff5f7;
  border: 1px solid #fbdde3;
}
.exc-icon {
  flex: none;
  width: 36px;
  height: 36px;
  border-radius: 10px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 18px;
  color: #e11d48;
  background: #ffe4e9;
}
.exc-text {
  min-width: 0;
}
.exc-title {
  font-size: 14px;
  font-weight: 700;
  color: #9f1239;
  letter-spacing: 0.01em;
}
.exc-reason {
  margin-top: 2px;
  font-size: 14px;
  font-weight: 600;
  color: #6b1c30;
  line-height: 1.55;
  word-break: break-word;
}
.exc-meta {
  margin-top: 4px;
  font-size: 12px;
  color: #9c5b6b;
  line-height: 1.6;
}
.exc-meta .is-ok {
  color: var(--wg-teal-700);
  font-weight: 600;
}
.exc-meta .is-no {
  color: #be123c;
  font-weight: 600;
}
.exc-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}
.exc-actions-note {
  flex: 1 1 200px;
  font-size: 12px;
  color: var(--wg-ink-400);
  line-height: 1.55;
}

/* ------------------------------ 侧栏 ------------------------------ */
.side-empty {
  overflow: hidden;
}
.side-skeleton {
  padding: 16px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.side-sk-head {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 4px;
}
.side-sk-col {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.side-error {
  overflow: hidden;
}
.side-track {
  overflow: hidden;
}
.side-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 15px 16px 10px;
}
.side-heading {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}
.side-icon {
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
.side-title {
  font-size: 16px;
  font-weight: 750;
  color: var(--wg-ink-900);
  letter-spacing: -0.01em;
  line-height: 1.35;
}
.side-sub {
  margin-top: 2px;
  font-size: 12px;
  color: var(--wg-ink-500);
  letter-spacing: 0.01em;
}
.side-refresh {
  flex: none;
  width: 32px;
  height: 32px;
  border-radius: 10px;
  border: 1px solid #e5edf5;
  background: #fbfdfe;
  color: var(--wg-ink-500);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 14px;
  cursor: pointer;
  transition: all 0.18s ease;
}
.side-refresh:hover {
  color: var(--wg-teal-700);
  border-color: #c2e5e1;
  background: #f3fbfa;
}
.side-refresh.is-loading .el-icon {
  animation: wg-spin 0.9s linear infinite;
}
.side-body {
  padding: 0 14px 15px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.side-orphan,
.side-live-error {
  font-size: 12px;
  padding: 8px 10px;
  line-height: 1.6;
}
.st-progress {
  padding: 11px 12px;
  border-radius: 12px;
  background: linear-gradient(150deg, #f2fbfa, #f9fdfd);
  border: 1px solid #e1f1ef;
}
.stp-top {
  display: flex;
  justify-content: space-between;
  align-items: flex-end;
  gap: 8px;
  flex-wrap: wrap;
}
.stp-kicker {
  display: block;
  font-size: 12px;
  color: var(--wg-ink-500);
  letter-spacing: 0.03em;
  line-height: 1.5;
}
.stp-phase {
  display: block;
  font-size: 15px;
  font-weight: 750;
  color: var(--wg-ink-900);
  letter-spacing: -0.01em;
  line-height: 1.35;
}
.stp-eta {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  text-align: right;
  gap: 1px;
  font-size: 12px;
  font-weight: 650;
  color: var(--wg-teal-700);
  line-height: 1.5;
}
.stp-eta small {
  font-size: 12px;
  font-weight: 500;
  color: var(--wg-ink-400);
}
.stp-bar {
  height: 7px;
  margin-top: 8px;
  border-radius: 99px;
  background: #dbedef;
  overflow: hidden;
}
.stp-bar span {
  display: block;
  height: 100%;
  border-radius: 99px;
  background: linear-gradient(90deg, #14b8a6, #0ea5e9);
  transition: width 0.5s cubic-bezier(0.22, 0.61, 0.36, 1);
}
.stp-foot {
  display: flex;
  justify-content: space-between;
  gap: 8px;
  margin-top: 5px;
  font-size: 12px;
  color: var(--wg-ink-500);
}
.stp-foot b {
  color: var(--wg-ink-800);
  font-weight: 700;
}
.st-block {
  padding: 11px 12px;
  border-radius: 12px;
  border: 1px solid #eaf0f5;
  background: #fcfdfe;
}
.st-block-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 8px;
}
.st-block-head h3 {
  font-size: 14px;
  font-weight: 700;
  color: var(--wg-ink-900);
  letter-spacing: 0.01em;
}
.st-count {
  font-size: 12px;
  color: var(--wg-ink-400);
}
.st-drone-top {
  display: flex;
  align-items: baseline;
  gap: 7px;
  flex-wrap: wrap;
}
.st-drone-code {
  font-size: 16px;
  font-weight: 750;
  color: var(--wg-ink-900);
  letter-spacing: 0.01em;
}
.st-drone-model {
  font-size: 12px;
  color: var(--wg-ink-500);
}
.st-battery {
  margin-top: 8px;
}
.st-battery-head {
  display: flex;
  justify-content: space-between;
  font-size: 12px;
  color: var(--wg-ink-600);
  margin-bottom: 4px;
}
.st-battery-head .num {
  font-weight: 700;
  color: var(--wg-ink-800);
}
.st-battery-track {
  height: 6px;
  border-radius: 99px;
  background: #e8f1f4;
  overflow: hidden;
}
.st-battery-fill {
  display: block;
  height: 100%;
  border-radius: 99px;
  background: linear-gradient(90deg, #2dd4bf, #0d9488);
  transition: width 0.4s ease;
}
.st-battery-fill.is-mid {
  background: linear-gradient(90deg, #fbbf24, #f59e0b);
}
.st-battery-fill.is-low {
  background: linear-gradient(90deg, #fb7185, #ef4444);
}
.st-kv {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 7px 10px;
  margin-top: 9px;
}
.st-kv > div {
  display: flex;
  flex-direction: column;
  gap: 1px;
  min-width: 0;
}
.st-kv span {
  font-size: 12px;
  color: var(--wg-ink-400);
  line-height: 1.5;
}
.st-kv b {
  font-size: 13px;
  font-weight: 600;
  color: var(--wg-ink-800);
  line-height: 1.5;
  word-break: break-word;
}
.st-empty-text {
  font-size: 13px;
  color: var(--wg-ink-500);
  line-height: 1.65;
}
.st-timeline {
  padding-bottom: 9px;
}
.st-timeline :deep(.tl-body) {
  padding-bottom: 12px;
}
.st-more {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  margin-top: 6px;
  padding: 0;
  border: 0;
  background: transparent;
  color: var(--wg-teal-700);
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
}
.st-more:hover {
  color: var(--wg-teal-600);
}
.st-notice {
  font-size: 12px;
  padding: 8px 10px;
  line-height: 1.6;
}

/* ------------------------------ 弹窗 ------------------------------ */
.exc-dialog {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.ed-label-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 5px;
}
.ed-label {
  font-size: 14px;
  font-weight: 650;
  color: var(--wg-ink-700);
}
.ed-label em {
  color: #e11d48;
  font-style: normal;
}
.ed-count {
  font-size: 12px;
  color: var(--wg-ink-400);
}
.ed-error {
  margin-top: 5px;
  font-size: 13px;
  color: #be123c;
  line-height: 1.5;
}
.ed-quick {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
}
.ed-quick-label {
  font-size: 12px;
  color: var(--wg-ink-500);
  margin-right: 2px;
}
.ed-chip {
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
.ed-chip:hover {
  border-color: #a7ddd7;
  color: var(--wg-teal-700);
}
.ed-chip.is-on {
  background: #eafaf7;
  border-color: #8fd4cd;
  color: var(--wg-teal-800);
  font-weight: 600;
}
.ed-note {
  font-size: 12px;
  color: var(--wg-ink-400);
  line-height: 1.65;
}

.failure-body {
  display: flex;
  flex-direction: column;
  gap: 11px;
}
.failure-hero {
  display: flex;
  gap: 11px;
  padding: 11px 12px;
  border-radius: 13px;
  background: #fff6f8;
  border: 1px solid #fbdde3;
}
.failure-icon {
  flex: none;
  width: 38px;
  height: 38px;
  border-radius: 11px;
  background: #ffe4e9;
  color: #e11d48;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 19px;
}
.failure-title {
  font-size: 14px;
  font-weight: 700;
  color: #9f1239;
  line-height: 1.5;
}
.failure-sub {
  margin-top: 3px;
  font-size: 13px;
  color: #8a5060;
  line-height: 1.65;
}
.failure-list {
  border: 1px solid #e9eff5;
  border-radius: 12px;
  overflow: hidden;
}
.failure-list-head {
  display: flex;
  justify-content: space-between;
  padding: 8px 12px;
  background: #f7fafc;
  font-size: 12px;
  font-weight: 650;
  color: var(--wg-ink-600);
}
.failure-list > ul {
  max-height: 230px;
  overflow-y: auto;
}
.failure-list > ul > li {
  padding: 9px 12px;
  border-top: 1px solid #f0f4f8;
}
.fc-head {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  font-size: 13px;
}
.fc-code {
  font-size: 13px;
  font-weight: 700;
  color: var(--wg-ink-900);
}
.fc-nest {
  font-size: 12px;
  color: var(--wg-ink-500);
}
.fc-battery {
  margin-left: auto;
  font-size: 12px;
  color: var(--wg-ink-500);
}
.fc-reasons {
  display: flex;
  flex-direction: column;
  gap: 2px;
  margin-top: 5px;
}
.fc-reasons li {
  position: relative;
  padding-left: 11px;
  font-size: 12px;
  color: #a5283f;
  line-height: 1.6;
  word-break: break-word;
}
.fc-reasons li::before {
  content: '!';
  position: absolute;
  left: 0;
  top: 0;
  font-weight: 700;
  color: #e35a72;
}
.failure-thresholds {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 6px;
  font-size: 12px;
  color: var(--wg-ink-500);
}
.failure-thresholds > span:first-child {
  font-weight: 700;
  color: var(--wg-ink-600);
}
.failure-thresholds > span:not(:first-child) {
  padding: 1px 7px;
  border-radius: 6px;
  background: #f5f9fb;
  border: 1px solid #eaf0f5;
}
.failure-note {
  font-size: 12px;
  color: var(--wg-ink-400);
  line-height: 1.65;
}

/* ------------------------------ 响应式 ------------------------------ */
@media (max-width: 767px) {
  .map-head {
    padding: 12px 13px 8px;
  }
  .map-wrap {
    padding: 0 8px;
  }
  .map-order-strip {
    margin: 8px 8px 10px;
    padding: 10px 11px;
  }
  .mos-time {
    border-left: 0;
    padding-left: 0;
    flex-direction: row;
    align-items: baseline;
    gap: 6px;
    min-width: 0;
  }
  .ctrl-head {
    padding: 13px 13px 8px;
  }
  .ctrl-body {
    padding: 0 13px 13px;
  }
  .advance-grid {
    grid-template-columns: 1fr;
  }
  .side-head {
    padding: 13px 13px 9px;
  }
  .side-body {
    padding: 0 12px 13px;
  }
  .dstat-grid {
    gap: 10px;
  }
  .dstat-grid :deep(.stat-card) {
    padding: 14px 13px 13px;
  }
  .dstat-grid :deep(.sc-value) {
    font-size: 24px;
  }
  .dstat-grid :deep(.sc-hint) {
    display: none;
  }
}

.dispatch-jump { display: none; }
@media (max-width: 767px) {
  .dispatch-jump {
    display: grid;
    grid-template-columns: 1fr .7fr 1fr 1fr;
    position: sticky;
    top: 60px;
    z-index: 32;
    background: #fff;
    border: 1px solid #d8e6ed;
    border-radius: 14px;
    box-shadow: 0 4px 12px #1332470c;
  }
  .dispatch-jump button {
    min-height: 44px;
    padding: 0;
    border: 0;
    border-radius: 13px;
    background: transparent;
    color: #046b63;
    font-size: 13px;
    font-weight: 650;
  }
  .dispatch-jump button:disabled { color: #718393; }
  .dispatch-jump button:active:not(:disabled) { background: #dcf7ef; }
  .dispatch-grid [id^="dispatch-"] { scroll-margin-top: 118px; }
  .dispatch-grid :deep(button) { scroll-margin-top: 118px; }
}
</style>
