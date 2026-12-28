<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showConfirmDialog, showFailToast, showSuccessToast, showToast } from 'vant'
import { getErrorMessage } from '@/api/http'
import { orderApi } from '@/api/orders'
import CancelOrderSheet from '@/components/CancelOrderSheet.vue'
import DeliveryMap from '@/components/DeliveryMap.vue'
import DroneGlyph from '@/components/DroneGlyph.vue'
import DroneStatusCard from '@/components/DroneStatusCard.vue'
import EmptyState from '@/components/EmptyState.vue'
import OrderStatusTag from '@/components/OrderStatusTag.vue'
import OrderStepper from '@/components/OrderStepper.vue'
import OrderTimeline from '@/components/OrderTimeline.vue'
import PageHeader from '@/components/PageHeader.vue'
import PriceText from '@/components/PriceText.vue'
import ReviewCard from '@/components/ReviewCard.vue'
import SafeImage from '@/components/SafeImage.vue'
import { usePoller } from '@/composables/usePoller'
import type { OrderDetailVO, TrackingVO } from '@/types/api'
import { copyText } from '@/utils/clipboard'
import { formatDateTime, formatMoney, formatWeight } from '@/utils/format'
import {
  CANCELABLE_ORDER_STATUSES,
  buildOrderSteps,
  getEtaCopy,
  getPhaseCopy,
  isActionAllowed,
  isTerminalOrderStatus,
  orderStatusTone,
  payStatusLabel,
} from '@/utils/orderStatus'

const route = useRoute()
const router = useRouter()

const orderId = computed(() => Number(route.params.id))

const order = ref<OrderDetailVO | null>(null)
const tracking = ref<TrackingVO | null>(null)
const loading = ref(true)
const error = ref('')
const trackingError = ref(false)
const pollFailed = ref(false)
const lastSyncedAt = ref('')
const manualRefreshing = ref(false)
const actionBusy = ref<'' | 'confirm' | 'cancel'>('')
const cancelSheetOpen = ref(false)
const cameFromCheckout = ref(route.query.created === '1')
const createdBanner = ref(route.query.created === '1')
const adjustedBanner = ref(route.query.adjusted === '1')

let requestSeq = 0
let activeLoads = 0

const RING_RADIUS = 35
const ringCircumference = 2 * Math.PI * RING_RADIUS

function nowClock(): string {
  const date = new Date()
  const pad = (n: number): string => String(n).padStart(2, '0')
  return `${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`
}

const isTerminal = computed(() => isTerminalOrderStatus(order.value?.status))
const heroCopy = computed(() => getPhaseCopy(tracking.value?.phase || order.value?.status || '', order.value?.status))
const phaseLabel = computed(() => tracking.value?.phaseLabel || order.value?.statusLabel || '')
const etaCopy = computed(() =>
  getEtaCopy(
    tracking.value?.phase || order.value?.status,
    order.value?.status,
    tracking.value?.estimatedMinutesRemaining,
    tracking.value?.estimatedArrivalAt,
  ),
)
const timeline = computed(() => {
  const fromTracking = tracking.value?.timeline
  if (fromTracking && fromTracking.length > 0) return fromTracking
  return order.value?.timeline ?? []
})
const steps = computed(() => buildOrderSteps(order.value?.status, timeline.value))
const progress = computed(() => {
  const value = Number(tracking.value?.progressPercent ?? 0)
  if (!Number.isFinite(value)) return 0
  return Math.min(100, Math.max(0, Math.round(value)))
})
const ringOffset = computed(() => ringCircumference * (1 - progress.value / 100))
const hasRoute = computed(() => (tracking.value?.route?.length ?? 0) > 0)
const simNotice = computed(
  () => tracking.value?.simulationNotice || '飞行轨迹、位置、电量与预计送达时间均为教学模拟数据，不代表真实飞行。',
)
const syncLabel = computed(() => {
  if (isTerminal.value) return '已停止自动刷新'
  if (pollFailed.value) return '刷新中断 · 正在重试'
  return '每 2 秒自动刷新'
})

/* 动作可用性：取消严格依据 availableActions.cancel（字段缺失时才按状态兜底） */
const canCancel = computed(() => {
  const current = order.value
  if (!current) return false
  return isActionAllowed(
    current.availableActions,
    'cancel',
    CANCELABLE_ORDER_STATUSES.includes(current.status),
  )
})
const canConfirm = computed(() => {
  const current = order.value
  if (!current) return false
  return isActionAllowed(current.availableActions, 'confirmReceipt', current.status === 'DELIVERED')
})
const canReview = computed(() => {
  const current = order.value
  return Boolean(current && current.status === 'COMPLETED' && !current.reviewed && !current.review)
})
const hasBar = computed(() => canCancel.value || canConfirm.value || canReview.value)
const cancelHint = computed(() => {
  if (order.value?.status === 'ASSIGNED') return '取消后自动释放机位并记录模拟退款'
  return '起飞前可取消，模拟退款将记录在订单详情'
})

/** 终态（COMPLETED / CANCELLED）停止轮询；EXCEPTION 仍可能被恢复或关闭，保持轮询。 */
const poller = usePoller({
  interval: 2000,
  shouldRun: () =>
    Boolean(order.value) &&
    (!isTerminal.value || pollFailed.value || trackingError.value) &&
    !actionBusy.value,
  run: async () => {
    await loadAll({ silent: true })
  },
})

/**
 * 并行拉取订单详情 + 追踪数据（各自容错）：
 * - 订单失败且尚无数据 → 展示错误页；已有数据 → 保留旧数据并标记 pollFailed；
 * - 追踪失败 → 保留旧追踪并标记 trackingError，由轮询继续重试；
 * - 请求序号守卫避免慢响应覆盖新状态（如动作成功后的更新）。
 */
async function loadAll(options: { silent?: boolean; manual?: boolean } = {}): Promise<boolean> {
  if (!Number.isInteger(orderId.value) || orderId.value <= 0) {
    error.value = '订单编号无效'
    loading.value = false
    return false
  }
  if (actionBusy.value) return false
  if (options.silent && activeLoads > 0) return false
  if (options.manual && activeLoads > 0) return false

  const seq = ++requestSeq
  activeLoads += 1
  if (!options.silent) {
    loading.value = true
    error.value = ''
  }
  if (options.manual) manualRefreshing.value = true

  try {
    const [orderResult, trackingResult] = await Promise.allSettled([
      orderApi.get(orderId.value),
      orderApi.getTracking(orderId.value),
    ])
    if (seq !== requestSeq) return false

    let orderOk = false
    let trackOk = false

    if (orderResult.status === 'fulfilled') {
      order.value = orderResult.value
      orderOk = true
      error.value = ''
    } else if (!order.value) {
      error.value = getErrorMessage(orderResult.reason, '订单加载失败，请稍后重试')
      return false
    }

    if (trackingResult.status === 'fulfilled') {
      tracking.value = trackingResult.value
      trackingError.value = false
      trackOk = true
    } else {
      trackingError.value = true
    }

    if (orderOk || trackOk) lastSyncedAt.value = nowClock()
    pollFailed.value = !(orderOk && trackOk)
    return orderOk || trackOk
  } finally {
    activeLoads = Math.max(0, activeLoads - 1)
    if (seq === requestSeq) {
      loading.value = false
      manualRefreshing.value = false
      poller.restart()
    }
  }
}

function resetState(): void {
  requestSeq += 1
  order.value = null
  tracking.value = null
  error.value = ''
  loading.value = true
  trackingError.value = false
  pollFailed.value = false
  lastSyncedAt.value = ''
  manualRefreshing.value = false
  actionBusy.value = ''
  cancelSheetOpen.value = false
  cameFromCheckout.value = route.query.created === '1'
  createdBanner.value = route.query.created === '1'
  adjustedBanner.value = route.query.adjusted === '1'
}

async function manualRefresh(): Promise<void> {
  if (manualRefreshing.value || loading.value || actionBusy.value) return
  const ok = await loadAll({ silent: true, manual: true })
  if (!ok) showFailToast('刷新失败，请稍后重试')
}

function dismissCreated(): void {
  createdBanner.value = false
  adjustedBanner.value = false
  if (Object.keys(route.query).length > 0) {
    void router.replace({ path: route.path })
  }
}

async function copyOrderNo(): Promise<void> {
  if (!order.value) return
  const ok = await copyText(order.value.orderNo)
  showToast(ok ? '订单编号已复制' : '复制失败，请长按订单编号复制')
}

function openCancel(): void {
  if (!order.value || actionBusy.value) return
  cancelSheetOpen.value = true
}

async function onConfirmReceipt(): Promise<void> {
  if (!order.value || actionBusy.value) return
  try {
    await showConfirmDialog({
      title: '确认收货',
      message: '请确认已收到餐品。\n确认后订单将完成，并可对本次低空外卖体验进行评价。',
      confirmButtonText: '确认收货',
      cancelButtonText: '再看看',
      confirmButtonColor: '#0E8C82',
    })
  } catch {
    return
  }
  if (!order.value || actionBusy.value) return

  actionBusy.value = 'confirm'
  requestSeq += 1 // 作废在途轮询响应，避免旧状态覆盖
  try {
    const updated = await orderApi.confirm(order.value.id)
    requestSeq += 1
    order.value = updated
    lastSyncedAt.value = nowClock()
    pollFailed.value = false
    try {
      tracking.value = await orderApi.getTracking(order.value.id)
      trackingError.value = false
    } catch {
      trackingError.value = true
    }
    showSuccessToast('已确认收货，快去评价吧')
  } catch (err) {
    showFailToast(getErrorMessage(err, '确认收货失败，请稍后重试'))
    actionBusy.value = ''
    await loadAll({ silent: true }) // 状态可能已被其它端改变，刷新最新状态
    return
  } finally {
    if (actionBusy.value === 'confirm') actionBusy.value = ''
    poller.restart()
  }
}

async function onCancelConfirm(reason: string): Promise<void> {
  if (!order.value || actionBusy.value) return
  actionBusy.value = 'cancel'
  requestSeq += 1
  try {
    const updated = await orderApi.cancel(order.value.id, reason)
    requestSeq += 1
    order.value = updated
    cancelSheetOpen.value = false
    lastSyncedAt.value = nowClock()
    pollFailed.value = false
    try {
      tracking.value = await orderApi.getTracking(order.value.id)
      trackingError.value = false
    } catch {
      trackingError.value = true
    }
    showSuccessToast('订单已取消 · 模拟退款已记录')
  } catch (err) {
    showFailToast(getErrorMessage(err, '取消订单失败，请稍后重试'))
    cancelSheetOpen.value = false
    actionBusy.value = ''
    await loadAll({ silent: true }) // 如已进入配送中，刷新后取消按钮会消失
    return
  } finally {
    if (actionBusy.value === 'cancel') actionBusy.value = ''
    poller.restart()
  }
}

function goReview(): void {
  if (!order.value) return
  void router.push(`/review/${order.value.id}`)
}

watch(orderId, (next, previous) => {
  if (next === previous) return
  resetState()
  void loadAll()
})

onMounted(() => {
  poller.start()
  void loadAll()
})
</script>

<template>
  <div class="od-page page" :class="{ 'page--bar': hasBar && Boolean(order) }">
    <PageHeader
      title="订单追踪"
      eyebrow="ORDER TRACKING"
      back
      fallback="/orders"
      :back-to="cameFromCheckout ? '/orders' : ''"
    >
      <template #right>
        <button
          type="button"
          class="icon-btn icon-btn--surface od-refresh"
          :aria-label="manualRefreshing ? '正在刷新订单追踪' : '手动刷新订单追踪'"
          :disabled="loading || manualRefreshing || Boolean(actionBusy)"
          @click="manualRefresh"
        >
          <van-icon name="replay" :class="{ spin: manualRefreshing }" />
        </button>
      </template>
    </PageHeader>

    <!-- 下单成功提示（来自结算页 created=1） -->
    <div v-if="createdBanner && order" class="od-created page-x" role="status">
      <span class="od-created__icon"><van-icon name="passed" /></span>
      <div class="od-created__body">
        <strong>{{ adjustedBanner ? '下单成功 · 金额已按服务端更新' : '下单成功 · 模拟支付已完成' }}</strong>
        <p>
          {{
            adjustedBanner
              ? '已按服务端最新价格结算，订单详情展示最终金额；等待商家接单。'
              : '已模拟支付成功，等待商家接单；下单后可在本页实时追踪配送。'
          }}
        </p>
      </div>
      <button type="button" class="icon-btn od-created__close" aria-label="关闭下单成功提示" @click="dismissCreated">
        <van-icon name="cross" />
      </button>
    </div>

    <!-- 加载骨架 -->
    <div v-if="loading" class="od-skeleton page-x" aria-hidden="true">
      <div class="sk od-skeleton__hero"></div>
      <div class="sk od-skeleton__card" style="height: 112px"></div>
      <div class="sk od-skeleton__card" style="height: 168px"></div>
      <div class="sk od-skeleton__card" style="height: 224px"></div>
    </div>

    <!-- 无法查看 -->
    <EmptyState
      v-else-if="error || !order"
      class="page-x"
      tone="error"
      icon="warning-o"
      title="无法查看该订单"
      :description="error || '订单不存在，或你没有查看它的权限。'"
    >
      <button type="button" class="wg-btn wg-btn--primary" @click="loadAll()">
        <van-icon name="replay" /> 重新加载
      </button>
      <button type="button" class="wg-btn wg-btn--ghost" @click="router.replace('/orders')">返回订单列表</button>
    </EmptyState>

    <template v-else>
      <div class="page-x">
        <!-- 当前状态 Hero -->
        <section class="track-hero" :class="`track-hero--${heroCopy.tone}`" aria-label="当前配送状态">
          <span class="track-hero__ring-bg" aria-hidden="true"></span>
          <span class="track-hero__ring-bg track-hero__ring-bg--small" aria-hidden="true"></span>

          <div class="track-hero__top">
            <OrderStatusTag :status="order.status" :label="order.statusLabel" size="sm" />
            <span class="track-hero__sync">
              <i class="live-dot" :class="{ 'live-dot--muted': isTerminal }" aria-hidden="true"></i>
              {{ syncLabel }}
            </span>
          </div>

          <div class="track-hero__main">
            <div class="track-hero__copy">
              <h2 class="track-hero__title">{{ heroCopy.title }}</h2>
              <p class="track-hero__desc">{{ heroCopy.subtitle }}</p>
              <p v-if="etaCopy" class="track-hero__eta">
                <van-icon name="clock-o" />
                <span>{{ etaCopy }}<template v-if="tracking?.standardSpeed"> · 模拟速度 {{ tracking.standardSpeed }} 坐标单位/秒</template></span>
                <small>模拟</small>
              </p>
            </div>

            <div v-if="hasRoute" class="track-hero__ring" role="img" :aria-label="`航程进度 ${progress}%`">
              <svg viewBox="0 0 88 88" aria-hidden="true">
                <circle cx="44" cy="44" :r="RING_RADIUS" fill="none" stroke="rgba(255,255,255,.18)" stroke-width="7" />
                <circle
                  cx="44"
                  cy="44"
                  :r="RING_RADIUS"
                  fill="none"
                  stroke="#FFD0AC"
                  stroke-width="7"
                  stroke-linecap="round"
                  :stroke-dasharray="ringCircumference"
                  :stroke-dashoffset="ringOffset"
                  transform="rotate(-90 44 44)"
                />
              </svg>
              <span class="track-hero__ring-value num">{{ progress }}<small>%</small></span>
              <span class="track-hero__ring-label">航程进度</span>
            </div>
            <div v-else class="track-hero__art" aria-hidden="true">
              <DroneGlyph :size="48" />
            </div>
          </div>

          <div class="track-hero__foot">
            <span><van-icon name="clock-o" /> 最近同步 {{ lastSyncedAt || '—' }}</span>
            <span>轨迹 · 位置 · 电量均为模拟</span>
          </div>
        </section>

        <div v-if="pollFailed" class="notice-strip notice-strip--error od-sync-error" role="status">
          <van-icon name="warning-o" />
          <span>实时追踪暂时中断，正在自动重试…</span>
          <button type="button" class="od-sync-error__retry" :disabled="manualRefreshing" @click="manualRefresh">
            立即重试
          </button>
        </div>

        <!-- 7 步进度 -->
        <section class="track-card wg-card od-stepper" aria-label="订单进度">
          <header class="track-card__head">
            <div>
              <p class="eyebrow">ORDER PROGRESS</p>
              <h3 class="track-card__title">订单进度</h3>
            </div>
            <span class="track-card__hint">{{ timeline.length }} 条状态记录</span>
          </header>
          <OrderStepper :steps="steps" :tone="orderStatusTone(order.status)" />
        </section>
      </div>

      <div class="od-stack page-x">
        <!-- 无人机状态 -->
        <DroneStatusCard :drone="tracking?.drone ?? null" :task="tracking?.task ?? null" :order-status="order.status" />

        <!-- SVG 模拟路线 -->
        <section class="track-card wg-card od-map-card" aria-label="无人机配送路线">
          <header class="track-card__head">
            <div>
              <p class="eyebrow">SIMULATED ROUTE</p>
              <h3 class="track-card__title">无人机配送路线</h3>
            </div>
            <span class="track-card__chip"><i class="live-dot live-dot--teal" aria-hidden="true"></i>{{ phaseLabel }}</span>
          </header>

          <template v-if="tracking">
            <DeliveryMap
              :route="tracking.route"
              :traveled="tracking.traveled"
              :current-position="tracking.currentPosition"
              :progress-percent="tracking.progressPercent"
              :phase-label="tracking.phaseLabel"
            />

            <div class="map-caption">
              <div class="map-caption__phase">
                <span class="map-caption__kicker">当前阶段</span>
                <strong>{{ heroCopy.title }}</strong>
                <p>{{ heroCopy.subtitle }}</p>
              </div>
              <p class="map-caption__sim">
                <van-icon name="info-o" />
                <span>{{ simNotice }}</span>
              </p>
            </div>
          </template>

          <div v-else class="od-map-fallback">
            <EmptyState
              tone="error"
              icon="map-marked"
              title="追踪数据暂时不可用"
              description="订单本身已加载成功，正在自动重试获取航线与无人机实时状态。"
            >
              <button type="button" class="wg-btn wg-btn--primary wg-btn--sm" :disabled="manualRefreshing" @click="manualRefresh">
                <van-icon name="replay" /> 重新获取
              </button>
            </EmptyState>
          </div>
        </section>

        <!-- 时间线 -->
        <section class="track-card wg-card" aria-label="配送时间线">
          <header class="track-card__head">
            <div>
              <p class="eyebrow">TIMELINE</p>
              <h3 class="track-card__title">配送时间线</h3>
            </div>
            <span class="track-card__hint">最新状态置顶</span>
          </header>
          <OrderTimeline :items="timeline" />
        </section>

        <!-- 商品清单 -->
        <section class="track-card wg-card" aria-label="商品清单">
          <header class="track-card__head">
            <div>
              <p class="eyebrow">ORDER ITEMS</p>
              <h3 class="track-card__title">商品清单</h3>
            </div>
            <span class="track-card__hint ellipsis">{{ order.merchantName }}</span>
          </header>

          <ul class="od-items">
            <li v-for="item in order.items" :key="item.id" class="od-item">
              <div class="od-item__img">
                <SafeImage :src="item.dishImage" :alt="item.dishName" />
              </div>
              <div class="od-item__body">
                <p class="od-item__name">{{ item.dishName }}</p>
                <p class="od-item__meta num">
                  {{ formatMoney(item.unitPrice, false) }} × {{ item.quantity }} · 约 {{ formatWeight(item.weightGrams) }}
                </p>
              </div>
              <PriceText :value="item.subtotal" size="sm" tone="ink" />
            </li>
          </ul>

          <dl class="od-amounts">
            <div>
              <dt>商品金额</dt>
              <dd class="num">{{ formatMoney(order.productAmount) }}</dd>
            </div>
            <div>
              <dt>配送费 <small>无人机配送（模拟）</small></dt>
              <dd class="num">{{ formatMoney(order.deliveryFee) }}</dd>
            </div>
            <div class="od-amounts__sum">
              <dt>实付金额 <small>模拟支付</small></dt>
              <dd><PriceText :value="order.totalAmount" size="lg" /></dd>
            </div>
          </dl>

          <div v-if="order.remark" class="od-remark">
            <span>订单备注</span>
            <p>{{ order.remark }}</p>
          </div>
        </section>

        <!-- 配送信息 -->
        <section class="track-card wg-card" aria-label="配送信息">
          <header class="track-card__head">
            <div>
              <p class="eyebrow">DELIVERY INFO</p>
              <h3 class="track-card__title">配送信息</h3>
            </div>
            <span class="track-card__hint">无人机送达</span>
          </header>

          <div class="od-places">
            <div class="od-place">
              <span class="od-place__dot od-place__dot--pickup" aria-hidden="true">取</span>
              <div class="od-place__body">
                <p class="od-place__label">取餐点</p>
                <p class="od-place__name">{{ order.pickupName || order.merchantName }}</p>
                <p class="od-place__addr">{{ order.pickupAddress }}</p>
              </div>
            </div>
            <div class="od-place">
              <span class="od-place__dot od-place__dot--delivery" aria-hidden="true">收</span>
              <div class="od-place__body">
                <p class="od-place__label">
                  收货点
                  <span v-if="order.receiverName" class="od-place__who">{{ order.receiverName }} · {{ order.receiverPhone }}</span>
                </p>
                <p class="od-place__name">{{ order.receiverAddress }}</p>
                <p class="od-place__addr num">演示坐标 X {{ order.receiverX }} · Y {{ order.receiverY }}</p>
              </div>
            </div>
          </div>
        </section>

        <!-- 订单 / 支付信息 -->
        <section class="track-card wg-card" aria-label="订单信息">
          <header class="track-card__head">
            <div>
              <p class="eyebrow">ORDER INFO</p>
              <h3 class="track-card__title">订单信息</h3>
            </div>
            <span class="track-card__hint">教学演示</span>
          </header>

          <dl class="od-info">
            <div>
              <dt>订单编号</dt>
              <dd>
                <span class="num">{{ order.orderNo }}</span>
                <button type="button" class="od-copy" aria-label="复制订单编号" @click="copyOrderNo">
                  <van-icon name="records-o" />
                </button>
              </dd>
            </div>
            <div>
              <dt>下单时间</dt>
              <dd class="num">{{ formatDateTime(order.createdAt) }}</dd>
            </div>
            <div>
              <dt>支付状态</dt>
              <dd>
                <span class="od-paid"><van-icon name="passed" /> {{ payStatusLabel(order.payStatus) }}</span>
              </dd>
            </div>
            <div v-if="order.paymentNo">
              <dt>模拟支付流水</dt>
              <dd class="num">{{ order.paymentNo }}</dd>
            </div>
            <div v-if="order.paidAt">
              <dt>支付时间</dt>
              <dd class="num">{{ formatDateTime(order.paidAt) }}</dd>
            </div>
            <div v-if="order.refundNo">
              <dt>模拟退款编号</dt>
              <dd class="num">{{ order.refundNo }}</dd>
            </div>
            <div v-if="order.cancelReason">
              <dt>取消原因</dt>
              <dd>{{ order.cancelReason }}</dd>
            </div>
            <div v-if="order.exceptionReason">
              <dt>异常原因</dt>
              <dd>{{ order.exceptionReason }}</dd>
            </div>
            <div v-if="order.cancelledAt">
              <dt>取消时间</dt>
              <dd class="num">{{ formatDateTime(order.cancelledAt) }}</dd>
            </div>
            <div v-else-if="order.completedAt">
              <dt>完成时间</dt>
              <dd class="num">{{ formatDateTime(order.completedAt) }}</dd>
            </div>
          </dl>

          <p class="od-info__note">
            <van-icon name="info-o" />
            <span>支付、退款与流水编号均为教学模拟数据，不涉及真实资金流转。</span>
          </p>
        </section>

        <!-- 已评价 -->
        <ReviewCard v-if="order.review" :review="order.review" title="我的评价" highlight />

        <p class="od-foot">
          <van-icon name="info-o" />
          <span>{{ simNotice }} 支付与退款亦为模拟。</span>
        </p>
      </div>
    </template>

    <!-- 吸底操作栏（严格依据状态与 availableActions） -->
    <div v-if="hasBar && order" class="od-bar">
      <div class="od-bar__hint">
        <template v-if="canReview">
          <strong>这次体验怎么样？</strong>
          <span>评价将展示昵称与商家</span>
        </template>
        <template v-else-if="canConfirm">
          <strong>餐品已送达</strong>
          <span>确认后订单完成，可评价</span>
        </template>
        <template v-else-if="canCancel">
          <strong>{{ order.status === 'ASSIGNED' ? '无人机尚未起飞' : '还来得及取消' }}</strong>
          <span>{{ cancelHint }}</span>
        </template>
      </div>

      <div class="od-bar__actions">
        <button
          v-if="canCancel"
          type="button"
          class="wg-btn wg-btn--danger od-bar__btn"
          :disabled="Boolean(actionBusy)"
          @click="openCancel"
        >
          <van-icon name="close" /> 取消订单
        </button>
        <button
          v-if="canConfirm"
          type="button"
          class="wg-btn wg-btn--primary od-bar__btn"
          :disabled="Boolean(actionBusy)"
          :aria-busy="actionBusy === 'confirm'"
          @click="onConfirmReceipt"
        >
          <van-loading v-if="actionBusy === 'confirm'" size="16" color="currentColor" />
          <van-icon v-else name="passed" />
          <span>{{ actionBusy === 'confirm' ? '确认中…' : '确认收货' }}</span>
        </button>
        <button v-if="canReview" type="button" class="wg-btn wg-btn--accent od-bar__btn" @click="goReview">
          <van-icon name="star-o" /> 去评价
        </button>
      </div>
    </div>

    <!-- 取消订单弹层 -->
    <CancelOrderSheet
      v-model:show="cancelSheetOpen"
      :loading="actionBusy === 'cancel'"
      :order-status="order?.status ?? ''"
      @confirm="onCancelConfirm"
    />
  </div>
</template>

<style scoped>
.od-page {
  background:
    radial-gradient(90% 22% at 50% 0%, rgba(14, 140, 130, 0.08), transparent 72%),
    var(--wg-bg);
}

.od-refresh {
  color: var(--wg-primary-strong);
}

.od-refresh .van-icon {
  font-size: 19px;
}

/* -------- 下单成功条 -------- */
.od-created {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 10px;
  padding: 9px 4px 9px 11px;
  border: 1px solid rgba(29, 154, 108, 0.2);
  border-radius: 18px;
  background: linear-gradient(140deg, #e8f8f1 0%, #f7fcf9 100%);
  color: #126c4c;
}

.od-created__icon {
  display: inline-flex;
  flex: 0 0 30px;
  align-items: center;
  justify-content: center;
  width: 30px;
  height: 30px;
  border-radius: 10px;
  background: var(--wg-success);
  color: #ffffff;
  font-size: 15px;
}

.od-created__body {
  flex: 1;
  min-width: 0;
}

.od-created__body strong {
  display: block;
  color: #105c42;
  font-size: 12.5px;
  font-weight: 750;
  line-height: 1.4;
}

.od-created__body p {
  margin-top: 1px;
  color: #4b7f6c;
  font-size: 10.5px;
  line-height: 1.5;
}

.od-created__close {
  flex: 0 0 44px;
  width: 44px;
  height: 44px;
  margin: -7px 0 -7px 0;
  color: #5a8e7b;
  font-size: 14px;
}

/* -------- 骨架 -------- */
.od-skeleton {
  display: flex;
  flex-direction: column;
  gap: 11px;
  padding-top: 4px;
}

.od-skeleton__hero {
  height: 196px;
  border-radius: 26px;
}

.od-skeleton__card {
  border-radius: 22px;
}

/* -------- 状态 Hero -------- */
.track-hero {
  position: relative;
  overflow: hidden;
  padding: 15px 16px 12px;
  border-radius: 26px;
  color: #ffffff;
  background: radial-gradient(120% 130% at 92% -10%, #1ea99c 0%, #0c7c73 45%, #063f3b 100%);
  box-shadow: 0 22px 38px -22px rgba(5, 64, 59, 0.62);
}

.track-hero--waiting {
  background: radial-gradient(120% 130% at 92% -10%, #179588 0%, #0b7169 48%, #063f3b 100%);
}

.track-hero--done {
  background: radial-gradient(120% 130% at 92% -10%, #18a292 0%, #0a766c 46%, #06433d 100%);
}

.track-hero--muted {
  background: radial-gradient(120% 130% at 92% -10%, #70817e 0%, #4b5c59 52%, #33423f 100%);
  box-shadow: 0 22px 38px -22px rgba(20, 34, 32, 0.5);
}

.track-hero--danger {
  background: radial-gradient(120% 130% at 92% -10%, #dd8a55 0%, #b45634 52%, #743224 100%);
  box-shadow: 0 22px 38px -22px rgba(96, 42, 25, 0.55);
}

.track-hero::before {
  content: '';
  position: absolute;
  inset: 0;
  background-image: radial-gradient(rgba(255, 255, 255, 0.13) 1px, transparent 1px);
  background-size: 15px 15px;
  opacity: 0.5;
  mask-image: linear-gradient(105deg, transparent 28%, #000 100%);
  -webkit-mask-image: linear-gradient(105deg, transparent 28%, #000 100%);
  pointer-events: none;
}

.track-hero__ring-bg {
  position: absolute;
  top: -80px;
  right: -56px;
  width: 220px;
  height: 220px;
  border: 1px solid rgba(255, 255, 255, 0.14);
  border-radius: 50%;
  pointer-events: none;
}

.track-hero__ring-bg--small {
  top: auto;
  right: auto;
  bottom: -130px;
  left: -70px;
  width: 240px;
  height: 240px;
  border-style: dashed;
  border-color: rgba(255, 255, 255, 0.14);
}

.track-hero__top {
  position: relative;
  z-index: 2;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.track-hero__sync {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  color: rgba(255, 255, 255, 0.8);
  font-size: 9.5px;
  font-weight: 500;
  line-height: 1.4;
  white-space: nowrap;
}

.track-hero__main {
  position: relative;
  z-index: 2;
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 14px;
}

.track-hero__copy {
  flex: 1;
  min-width: 0;
}

.track-hero__title {
  color: #ffffff;
  font-size: 25px;
  font-weight: 800;
  letter-spacing: -0.02em;
  line-height: 1.25;
}

.track-hero__desc {
  margin-top: 6px;
  color: rgba(255, 255, 255, 0.8);
  font-size: 11.5px;
  line-height: 1.6;
}

.track-hero__eta {
  display: flex;
  align-items: center;
  gap: 4px;
  margin-top: 8px;
  color: #ffe0c8;
  font-size: 11px;
  font-weight: 600;
  line-height: 1.45;
}

.track-hero__eta .van-icon {
  font-size: 12px;
}

.track-hero__eta small {
  margin-left: 2px;
  padding: 1px 5px;
  border-radius: 5px;
  background: rgba(255, 255, 255, 0.16);
  color: rgba(255, 255, 255, 0.82);
  font-size: 8px;
  font-weight: 600;
}

.track-hero__ring {
  position: relative;
  flex: 0 0 86px;
  width: 86px;
  height: 86px;
}

.track-hero__ring svg {
  width: 100%;
  height: 100%;
}

.track-hero__ring-value {
  position: absolute;
  top: 24px;
  left: 0;
  display: flex;
  align-items: baseline;
  justify-content: center;
  width: 100%;
  color: #ffffff;
  font-size: 22px;
  font-weight: 800;
  line-height: 1;
}

.track-hero__ring-value small {
  margin-left: 1px;
  color: rgba(255, 255, 255, 0.7);
  font-size: 9px;
  font-weight: 600;
}

.track-hero__ring-label {
  position: absolute;
  right: 0;
  bottom: 15px;
  left: 0;
  color: rgba(255, 255, 255, 0.64);
  font-size: 8px;
  letter-spacing: 0.04em;
  line-height: 1;
  text-align: center;
}

.track-hero__art {
  display: flex;
  flex: 0 0 78px;
  align-items: center;
  justify-content: center;
  width: 78px;
  height: 78px;
  border: 1px solid rgba(255, 255, 255, 0.18);
  border-radius: 25px;
  background: rgba(255, 255, 255, 0.12);
  color: #ffffff;
}

.track-hero__foot {
  position: relative;
  z-index: 2;
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  gap: 3px 8px;
  margin-top: 12px;
  padding-top: 9px;
  border-top: 1px solid rgba(255, 255, 255, 0.14);
  color: rgba(255, 255, 255, 0.62);
  font-size: 9px;
  line-height: 1.5;
}

.track-hero__foot span {
  display: inline-flex;
  align-items: center;
  gap: 3px;
}

.od-sync-error {
  margin-top: 10px;
}

.od-sync-error__retry {
  flex: 0 0 auto;
  min-height: 44px;
  margin: -10px -8px -10px 0;
  padding: 0 10px;
  color: var(--wg-primary-strong);
  font-size: 12px;
  font-weight: 700;
}

/* -------- 通用追踪卡片 -------- */
.track-card {
  padding: 14px;
  border-radius: 22px;
}

.track-card__head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 11px;
}

.track-card__title {
  margin-top: 2px;
  color: var(--wg-ink);
  font-size: 16px;
  font-weight: 800;
  letter-spacing: -0.01em;
  line-height: 1.35;
}

.track-card__hint {
  flex: 0 0 auto;
  max-width: 52%;
  padding-bottom: 2px;
  color: var(--wg-muted);
  font-size: 9.5px;
  line-height: 1.4;
  text-align: right;
}

.track-card__chip {
  display: inline-flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 5px;
  height: 26px;
  padding: 0 9px;
  border-radius: 999px;
  background: var(--wg-primary-soft);
  color: var(--wg-primary-strong);
  font-size: 10.5px;
  font-weight: 700;
  line-height: 1;
  white-space: nowrap;
}

.od-stepper {
  margin-top: 11px;
  padding: 13px 5px 11px;
}

.od-stepper .track-card__head {
  padding: 0 9px;
  margin-bottom: 11px;
}

.od-stack {
  display: flex;
  flex-direction: column;
  gap: 11px;
  margin-top: 11px;
}

/* -------- 路线说明 -------- */
.map-caption {
  margin-top: 10px;
  padding-top: 10px;
  border-top: 1px dashed var(--wg-line);
}

.map-caption__kicker {
  display: block;
  margin-bottom: 2px;
  color: var(--wg-primary-strong);
  font-size: 9px;
  font-weight: 700;
  letter-spacing: 0.12em;
}

.map-caption__phase strong {
  display: block;
  color: var(--wg-ink);
  font-size: 13px;
  font-weight: 750;
  line-height: 1.4;
}

.map-caption__phase p {
  margin-top: 2px;
  color: var(--wg-muted);
  font-size: 11.5px;
  line-height: 1.6;
}

.map-caption__sim {
  display: flex;
  align-items: flex-start;
  gap: 4px;
  margin-top: 7px;
  color: var(--wg-faint);
  font-size: 10px;
  line-height: 1.55;
}

.map-caption__sim .van-icon {
  flex: 0 0 auto;
  margin-top: 2px;
  font-size: 11px;
}

.od-map-fallback {
  padding-bottom: 2px;
}

.od-map-fallback :deep(.empty-state) {
  padding: 10px 6px 4px;
}

/* -------- 商品 -------- */
.od-items {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding-bottom: 11px;
  border-bottom: 1px dashed var(--wg-line);
}

.od-item {
  display: flex;
  align-items: center;
  gap: 9px;
}

.od-item__img {
  flex: 0 0 48px;
  width: 48px;
  height: 48px;
  overflow: hidden;
  border-radius: 12px;
  background: var(--wg-primary-mist);
}

.od-item__body {
  flex: 1;
  min-width: 0;
}

.od-item__name {
  color: var(--wg-ink);
  font-size: 13px;
  font-weight: 650;
  line-height: 1.45;
}

.od-item__meta {
  margin-top: 2px;
  color: var(--wg-muted);
  font-size: 10px;
  line-height: 1.45;
}

.od-amounts {
  display: flex;
  flex-direction: column;
  gap: 7px;
  margin: 0;
  padding-top: 11px;
}

.od-amounts > div {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}

.od-amounts dt {
  color: var(--wg-muted);
  font-size: 11.5px;
  line-height: 1.5;
}

.od-amounts dt small {
  color: var(--wg-faint);
  font-size: 9.5px;
}

.od-amounts dd {
  margin: 0;
  color: var(--wg-ink);
  font-size: 12px;
  font-weight: 600;
  line-height: 1.5;
}

.od-amounts__sum {
  margin-top: 2px;
  padding-top: 9px;
  border-top: 1px dashed var(--wg-line);
}

.od-amounts__sum dt {
  color: var(--wg-ink);
  font-size: 12.5px;
  font-weight: 700;
}

.od-remark {
  margin-top: 11px;
  padding: 9px 10px;
  border-radius: 12px;
  background: #f7faf9;
}

.od-remark span {
  display: block;
  margin-bottom: 2px;
  color: var(--wg-faint);
  font-size: 9px;
  letter-spacing: 0.05em;
}

.od-remark p {
  color: var(--wg-text);
  font-size: 12px;
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-word;
}

/* -------- 配送信息 -------- */
.od-places {
  display: flex;
  flex-direction: column;
}

.od-place {
  display: flex;
  gap: 9px;
}

.od-place + .od-place {
  margin-top: 10px;
  padding-top: 10px;
  border-top: 1px dashed var(--wg-line);
}

.od-place__dot {
  display: inline-flex;
  flex: 0 0 26px;
  align-items: center;
  justify-content: center;
  width: 26px;
  height: 26px;
  border-radius: 9px;
  color: #ffffff;
  font-size: 11px;
  font-weight: 700;
}

.od-place__dot--pickup {
  background: #ee9b2e;
}

.od-place__dot--delivery {
  background: var(--wg-primary);
}

.od-place__body {
  flex: 1;
  min-width: 0;
}

.od-place__label {
  color: var(--wg-faint);
  font-size: 9.5px;
  line-height: 1.4;
}

.od-place__who {
  margin-left: 4px;
  color: var(--wg-muted);
  font-size: 10px;
}

.od-place__name {
  margin-top: 2px;
  color: var(--wg-ink);
  font-size: 13px;
  font-weight: 650;
  line-height: 1.45;
  overflow-wrap: anywhere;
}

.od-place__addr {
  margin-top: 2px;
  color: var(--wg-muted);
  font-size: 11px;
  line-height: 1.55;
  overflow-wrap: anywhere;
}

/* -------- 订单信息 -------- */
.od-info {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin: 0;
}

.od-info > div {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 14px;
}

.od-info dt {
  flex: 0 0 auto;
  color: var(--wg-muted);
  font-size: 11.5px;
  line-height: 1.65;
}

.od-info dd {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: flex-end;
  gap: 2px;
  min-width: 0;
  margin: 0;
  color: var(--wg-text);
  font-size: 11.5px;
  line-height: 1.65;
  text-align: right;
  word-break: break-all;
}

.od-copy {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 44px;
  height: 44px;
  margin: -13px -9px -13px -2px;
  border-radius: 12px;
  color: var(--wg-primary-strong);
  font-size: 15px;
}

.od-copy:active {
  background: var(--wg-primary-mist);
}

.od-paid {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  color: var(--wg-success);
  font-weight: 700;
}

.od-info__note {
  display: flex;
  align-items: flex-start;
  gap: 5px;
  margin-top: 10px;
  padding-top: 9px;
  border-top: 1px dashed var(--wg-line);
  color: var(--wg-faint);
  font-size: 10px;
  line-height: 1.6;
}

.od-info__note .van-icon {
  flex: 0 0 auto;
  margin-top: 2px;
  font-size: 11px;
}

.od-foot {
  display: flex;
  align-items: flex-start;
  gap: 5px;
  padding: 2px 2px 8px;
  color: var(--wg-faint);
  font-size: 10px;
  line-height: 1.65;
}

.od-foot .van-icon {
  flex: 0 0 auto;
  margin-top: 2px;
  font-size: 11px;
}

/* -------- 吸底操作栏 -------- */
.od-bar {
  position: fixed;
  bottom: 0;
  left: 50%;
  z-index: 80;
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  max-width: var(--wg-app-max);
  padding: 10px 14px calc(10px + env(safe-area-inset-bottom));
  border-top: 1px solid rgba(16, 73, 67, 0.08);
  background: rgba(255, 255, 255, 0.96);
  box-shadow: 0 -14px 30px -24px rgba(5, 54, 50, 0.4);
  -webkit-backdrop-filter: blur(16px);
  backdrop-filter: blur(16px);
  transform: translateX(-50%);
}

.od-bar__hint {
  display: flex;
  flex: 1;
  flex-direction: column;
  gap: 1px;
  min-width: 0;
}

.od-bar__hint strong {
  color: var(--wg-ink);
  font-size: 12.5px;
  font-weight: 750;
  line-height: 1.4;
}

.od-bar__hint span {
  color: var(--wg-muted);
  font-size: 9.5px;
  line-height: 1.4;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.od-bar__actions {
  display: flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 7px;
}

.od-bar__btn {
  min-height: 48px;
  padding: 0 14px;
  border-radius: 15px;
  font-size: 13.5px;
  gap: 5px;
}

.od-bar__btn .van-icon {
  font-size: 13px;
}
</style>
