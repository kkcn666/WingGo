<script setup lang="ts">
/**
 * 订单详情抽屉（管理员订单总览 / 商家工作台共用，只读）
 * - 每次打开或切换订单重新请求 GET /orders/{id}（详情含 items / timeline / drone / task / availableActions）
 * - 使用请求序号丢弃过期响应；关闭时重置并失效在途请求
 * - 管理员模式可在页脚打开“轨迹追踪”抽屉（由父级承接）
 */
import { computed, ref, watch } from 'vue'
import {
  Close,
  Clock,
  Location,
  Phone,
  Promotion,
  StarFilled,
  Tickets,
  User,
} from '@element-plus/icons-vue'
import { getErrorMessage, getOrderDetail, type OrderDetailVO } from '@/api'
import ErrorState from './ErrorState.vue'
import OrderTimeline from './OrderTimeline.vue'
import SmartImage from './SmartImage.vue'
import StatusTag from './StatusTag.vue'
import { FALLBACK_DISH_IMAGE } from '@/utils/constants'
import { formatDateTime, formatGrams, formatMoney, formatWeight } from '@/utils/format'

const props = withDefaults(
  defineProps<{
    modelValue: boolean
    orderId: number | null
    mode?: 'admin' | 'merchant'
  }>(),
  { mode: 'admin' },
)

const emit = defineEmits<{
  (event: 'update:modelValue', value: boolean): void
  (event: 'trace', orderId: number): void
}>()

const detail = ref<OrderDetailVO | null>(null)
const loading = ref(false)
const error = ref('')
let requestSeq = 0

async function load(): Promise<void> {
  const id = props.orderId
  if (!id) return
  const seq = ++requestSeq
  loading.value = true
  error.value = ''
  if (detail.value && detail.value.id !== id) detail.value = null
  try {
    const data = await getOrderDetail(id, { silent: true })
    if (seq !== requestSeq) return
    detail.value = data
  } catch (err) {
    if (seq !== requestSeq) return
    error.value = getErrorMessage(err, '订单详情加载失败，请稍后重试')
  } finally {
    if (seq === requestSeq) loading.value = false
  }
}

function close(): void {
  emit('update:modelValue', false)
}

function handleVisible(value: boolean): void {
  if (!value) close()
}

function handleClosed(): void {
  requestSeq += 1
  detail.value = null
  error.value = ''
  loading.value = false
}

watch(
  () => [props.modelValue, props.orderId] as const,
  ([open, id]) => {
    if (open && id) {
      detail.value = null
      error.value = ''
      void load()
    }
  },
  { immediate: true },
)

defineExpose({ reload: load })

const batteryTone = computed(() => {
  const value = detail.value?.drone?.batteryPercent ?? 0
  if (value < 30) return 'is-low'
  if (value < 60) return 'is-mid'
  return 'is-good'
})

const payLabel = computed(() => {
  const payStatus = detail.value?.payStatus
  if (!payStatus) return '—'
  return payStatus === 'SIMULATED_PAID' ? '模拟支付成功' : '已支付'
})

function coordText(x: number | null | undefined, y: number | null | undefined): string {
  if (typeof x !== 'number' || typeof y !== 'number' || !Number.isFinite(x) || !Number.isFinite(y)) return '—'
  return `${Math.round(x * 100) / 100}, ${Math.round(y * 100) / 100}`
}

function openTrace(): void {
  if (detail.value) emit('trace', detail.value.id)
}
</script>

<template>
  <el-drawer
    :model-value="modelValue"
    :with-header="false"
    size="min(720px, 100vw)"
    class="order-detail-drawer"
    @update:model-value="handleVisible"
    @closed="handleClosed"
  >
    <div class="drawer-shell">
      <header class="drawer-head">
        <div class="dh-main">
          <span class="dh-icon" aria-hidden="true"><el-icon><Tickets /></el-icon></span>
          <div class="dh-text">
            <div class="dh-title-row">
              <h2 class="dh-title">订单详情</h2>
              <StatusTag v-if="detail" kind="order" :value="detail.status" :label="detail.statusLabel" />
            </div>
            <p class="dh-sub">
              <span class="mono">{{ detail?.orderNo || '加载中…' }}</span>
              <span v-if="detail" class="dh-sub-dot">·</span>
              <span v-if="detail">下单于 {{ formatDateTime(detail.createdAt, 'minute') }}</span>
            </p>
          </div>
        </div>
        <button type="button" class="dh-close" aria-label="关闭订单详情" @click="close">
          <el-icon><Close /></el-icon>
        </button>
      </header>

      <div class="drawer-body">
        <!-- 首次加载骨架 -->
        <template v-if="loading && !detail">
          <div class="od-skeleton">
            <div class="sk sk-hero"></div>
            <div class="sk-card">
              <div class="sk sk-line" style="width: 30%; height: 14px"></div>
              <div v-for="n in 2" :key="n" class="sk-row">
                <div class="sk sk-thumb"></div>
                <div class="sk-col">
                  <div class="sk sk-line" style="width: 46%"></div>
                  <div class="sk sk-line" style="width: 26%; height: 10px"></div>
                </div>
                <div class="sk sk-line" style="width: 56px"></div>
              </div>
            </div>
            <div class="sk-card">
              <div class="sk sk-line" style="width: 26%; height: 14px"></div>
              <div class="sk sk-line" style="width: 82%; margin-top: 14px"></div>
              <div class="sk sk-line" style="width: 64%; margin-top: 9px"></div>
            </div>
          </div>
        </template>

        <ErrorState
          v-else-if="error && !detail"
          title="订单详情加载失败"
          :message="error"
          :retrying="loading"
          @retry="load"
        />

        <template v-else-if="detail">
          <!-- 异常 / 取消提示 -->
          <div v-if="detail.status === 'EXCEPTION'" class="inline-alert is-danger">
            <el-icon><Promotion /></el-icon>
            <div>
              <strong>配送异常：</strong>{{ detail.exceptionReason || '管理员已登记异常' }}
              <span class="alert-extra">
                登记时间 {{ formatDateTime(detail.exceptionAt, 'minute') }}
                <template v-if="detail.exceptionRecoverable"> · 可恢复为待派单</template>
                <template v-else> · 不可恢复，仅可关闭异常</template>
              </span>
            </div>
          </div>
          <div v-else-if="detail.status === 'CANCELLED'" class="inline-alert">
            <el-icon><Clock /></el-icon>
            <div>
              <strong>订单已取消：</strong>{{ detail.cancelReason || '未填写取消原因' }}
              <span v-if="detail.refundNo" class="alert-extra">模拟退款编号 <span class="mono">{{ detail.refundNo }}</span></span>
            </div>
          </div>
          <div v-else-if="detail.status === 'DELIVERED'" class="inline-alert is-info">
            <el-icon><Clock /></el-icon>
            <div>餐品已送达，等待消费者在点餐平台确认收货；无人机返航 / 充电可继续在调度中心推进。</div>
          </div>

          <!-- 商品明细 -->
          <section class="od-card">
            <div class="od-card-head">
              <h3 class="od-card-title">商品明细</h3>
              <span class="od-card-meta">{{ detail.itemCount }} 件 · 共 {{ formatWeight(detail.totalWeightGrams) }}</span>
            </div>
            <ul class="od-items">
              <li v-for="item in detail.items" :key="item.id" class="od-item">
                <span class="od-item-img">
                  <SmartImage :src="item.dishImage" :alt="item.dishName" :fallback="FALLBACK_DISH_IMAGE" />
                </span>
                <span class="od-item-main">
                  <span class="od-item-name">{{ item.dishName }}</span>
                  <span class="od-item-meta">
                    {{ formatMoney(item.unitPrice) }} × {{ item.quantity }}
                    <span class="dot-sep">·</span>
                    {{ formatGrams(item.weightGrams) }} / 份
                  </span>
                </span>
                <span class="od-item-subtotal num">{{ formatMoney(item.subtotal) }}</span>
              </li>
            </ul>
            <div class="od-amounts">
              <div class="od-amount-row"><span>商品金额</span><span class="num">{{ formatMoney(detail.productAmount) }}</span></div>
              <div class="od-amount-row"><span>配送费</span><span class="num">{{ formatMoney(detail.deliveryFee) }}</span></div>
              <div class="od-amount-row is-total"><span>实付合计（模拟支付）</span><span class="num">{{ formatMoney(detail.totalAmount) }}</span></div>
            </div>
            <div v-if="detail.remark" class="od-remark">
              <span class="od-remark-label">顾客备注</span>
              <span>{{ detail.remark }}</span>
            </div>
          </section>

          <!-- 取餐 / 收货信息 -->
          <section class="od-card">
            <div class="od-card-head">
              <h3 class="od-card-title">取餐与收货信息</h3>
              <span class="od-card-meta">坐标范围 0–1000（教学模拟）</span>
            </div>
            <div class="od-address-grid">
              <div class="od-addr">
                <div class="od-addr-head">
                  <span class="od-addr-icon is-pickup"><el-icon><Location /></el-icon></span>
                  <span class="od-addr-type">取餐点</span>
                </div>
                <p class="od-addr-name">{{ detail.pickupName || detail.merchantName || '—' }}</p>
                <p class="od-addr-detail">{{ detail.pickupAddress || '—' }}</p>
                <p class="od-addr-meta">坐标 X / Y：<span class="num">{{ coordText(detail.pickupX, detail.pickupY) }}</span></p>
              </div>
              <div class="od-addr">
                <div class="od-addr-head">
                  <span class="od-addr-icon is-receiver"><el-icon><User /></el-icon></span>
                  <span class="od-addr-type">收货点</span>
                </div>
                <p class="od-addr-name">
                  {{ detail.receiverName || '—' }}
                  <span v-if="detail.receiverPhone" class="od-addr-phone"><el-icon><Phone /></el-icon>{{ detail.receiverPhone }}</span>
                </p>
                <p class="od-addr-detail">{{ detail.receiverAddress || '—' }}</p>
                <p class="od-addr-meta">坐标 X / Y：<span class="num">{{ coordText(detail.receiverX, detail.receiverY) }}</span></p>
              </div>
            </div>
          </section>

          <!-- 配送任务 -->
          <section class="od-card">
            <div class="od-card-head">
              <h3 class="od-card-title">配送任务</h3>
              <StatusTag v-if="detail.task" kind="task" :value="detail.task.status" :label="detail.task.statusLabel" size="sm" />
            </div>
            <template v-if="detail.drone || detail.task">
              <div class="od-delivery-grid">
                <div class="od-drone">
                  <div class="od-drone-head">
                    <span class="od-drone-code mono">{{ detail.drone?.code || detail.task?.droneId || '—' }}</span>
                    <StatusTag v-if="detail.drone" kind="drone" :value="detail.drone.status" :label="detail.drone.statusLabel" size="sm" />
                  </div>
                  <p v-if="detail.drone" class="od-drone-model">{{ detail.drone.model }} · {{ detail.drone.nestName }}</p>
                  <div v-if="detail.drone" class="od-battery">
                    <div class="od-battery-head">
                      <span>当前电量</span>
                      <span class="num">{{ detail.drone.batteryPercent }}%</span>
                    </div>
                    <div class="od-battery-track">
                      <span class="od-battery-fill" :class="batteryTone" :style="{ width: `${Math.max(0, Math.min(100, detail.drone.batteryPercent))}%` }"></span>
                    </div>
                  </div>
                </div>
                <dl class="od-task-meta">
                  <div><dt>任务编号</dt><dd class="mono">{{ detail.task?.taskNo || '—' }}</dd></div>
                  <div><dt>任务状态</dt><dd>{{ detail.task?.statusLabel || '—' }}</dd></div>
                  <div><dt>起飞时间</dt><dd>{{ formatDateTime(detail.task?.startedAt, 'minute') }}</dd></div>
                  <div><dt>送达时间</dt><dd>{{ formatDateTime(detail.task?.deliveredAt, 'minute') }}</dd></div>
                  <div><dt>返航到位</dt><dd>{{ formatDateTime(detail.task?.returnedAt, 'minute') }}</dd></div>
                  <div><dt>充电完成</dt><dd>{{ formatDateTime(detail.task?.completedAt, 'minute') }}</dd></div>
                </dl>
              </div>
              <div class="od-pay-strip">
                <span><el-icon><Clock /></el-icon> 下单 {{ formatDateTime(detail.createdAt, 'minute') }}</span>
                <span>接单 {{ formatDateTime(detail.acceptedAt, 'minute') }}</span>
                <span>出餐 {{ formatDateTime(detail.readyAt, 'minute') }}</span>
                <span>派单 {{ formatDateTime(detail.assignedAt, 'minute') }}</span>
                <span>送达 {{ formatDateTime(detail.deliveredAt, 'minute') }}</span>
              </div>
            </template>
            <div v-else class="od-no-task">
              <span class="od-no-task-icon"><el-icon><Promotion /></el-icon></span>
              <span>该订单尚未派单，暂无配送任务与无人机信息。</span>
            </div>
          </section>

          <!-- 支付信息 -->
          <section class="od-card od-pay">
            <div class="od-card-head">
              <h3 class="od-card-title">支付与退款（模拟）</h3>
              <span class="soft-pill is-teal">演示数据</span>
            </div>
            <div class="od-pay-grid">
              <div><span class="od-k">支付状态</span><span class="od-v">{{ payLabel }}</span></div>
              <div><span class="od-k">支付流水号</span><span class="od-v mono">{{ detail.paymentNo || '—' }}</span></div>
              <div><span class="od-k">支付时间</span><span class="od-v">{{ formatDateTime(detail.paidAt, 'minute') }}</span></div>
              <div><span class="od-k">退款编号</span><span class="od-v mono">{{ detail.refundNo || '—' }}</span></div>
            </div>
          </section>

          <!-- 评价 -->
          <section v-if="detail.review" class="od-card">
            <div class="od-card-head">
              <h3 class="od-card-title">消费者评价</h3>
              <span class="od-card-meta">{{ formatDateTime(detail.review.createdAt, 'minute') }}</span>
            </div>
            <div class="od-review">
              <div class="od-review-stars" :aria-label="`评分 ${detail.review.rating} 星`">
                <el-icon v-for="n in 5" :key="n" :class="{ 'is-on': n <= detail.review.rating }"><StarFilled /></el-icon>
                <span class="od-review-score num">{{ detail.review.rating }}.0</span>
              </div>
              <p class="od-review-content">{{ detail.review.content || '消费者未填写文字评价' }}</p>
              <div v-if="detail.review.tags.length" class="od-review-tags">
                <span v-for="tag in detail.review.tags" :key="tag" class="soft-pill is-teal">{{ tag }}</span>
              </div>
            </div>
          </section>

          <!-- 状态时间线 -->
          <section class="od-card">
            <div class="od-card-head">
              <h3 class="od-card-title">状态时间线</h3>
              <span class="od-card-meta">共 {{ detail.timeline.length }} 条流转记录</span>
            </div>
            <OrderTimeline :items="detail.timeline" compact />
          </section>
        </template>
      </div>

      <footer v-if="detail" class="drawer-foot">
        <span class="df-note">只读视图 · 状态推进请前往调度中心</span>
        <div class="df-actions">
          <el-button v-if="mode === 'admin'" type="primary" plain :icon="Promotion" @click="openTrace">查看轨迹追踪</el-button>
          <el-button @click="close">关闭</el-button>
        </div>
      </footer>
    </div>
  </el-drawer>
</template>

<style scoped>
.drawer-shell {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  background: #f7fafc;
}
.drawer-head {
  flex: none;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 17px 22px;
  background: #ffffff;
  border-bottom: 1px solid #edf2f7;
}
.dh-main {
  display: flex;
  align-items: center;
  gap: 11px;
  min-width: 0;
}
.dh-icon {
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
.dh-text {
  min-width: 0;
}
.dh-title-row {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.dh-title {
  font-size: 17px;
  font-weight: 750;
  color: var(--wg-ink-900);
  letter-spacing: -0.01em;
  line-height: 1.35;
}
.dh-sub {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 3px;
  font-size: 12px;
  color: var(--wg-ink-500);
}
.dh-sub .mono {
  font-weight: 600;
  color: var(--wg-ink-700);
  font-size: 12px;
}
.dh-sub-dot {
  color: var(--wg-ink-300);
}
.dh-close {
  flex: none;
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
  transition: all 0.18s ease;
}
.dh-close:hover {
  background: #f2f6fa;
  color: var(--wg-ink-800);
}

.drawer-body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 16px 20px 20px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.od-card {
  background: #fff;
  border: 1px solid #e8eff5;
  border-radius: 16px;
  padding: 15px 16px 16px;
}
.od-card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
  margin-bottom: 11px;
}
.od-card-title {
  font-size: 14px;
  font-weight: 700;
  color: var(--wg-ink-900);
  letter-spacing: 0.01em;
}
.od-card-meta {
  font-size: 13px;
  color: var(--wg-ink-500);
}
.alert-extra {
  display: inline-block;
  margin-left: 6px;
  font-size: 12px;
  opacity: 0.8;
}

/* 商品 */
.od-items {
  display: flex;
  flex-direction: column;
}
.od-item {
  display: flex;
  align-items: center;
  gap: 11px;
  padding: 8px 0;
  border-bottom: 1px dashed #edf2f7;
}
.od-item:first-child {
  padding-top: 2px;
}
.od-item-img {
  flex: none;
  width: 52px;
  height: 42px;
  border-radius: 10px;
  overflow: hidden;
  background: #edf4f8;
}
.od-item-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.od-item-name {
  font-size: 14px;
  font-weight: 650;
  color: var(--wg-ink-800);
  line-height: 1.45;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.od-item-meta {
  font-size: 13px;
  color: var(--wg-ink-500);
}
.dot-sep {
  margin: 0 3px;
  color: var(--wg-ink-300);
}
.od-item-subtotal {
  flex: none;
  font-size: 14px;
  font-weight: 700;
  color: var(--wg-ink-900);
}
.od-amounts {
  margin-top: 10px;
  padding: 10px 12px;
  border-radius: 11px;
  background: #f8fbfc;
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.od-amount-row {
  display: flex;
  justify-content: space-between;
  font-size: 13px;
  color: var(--wg-ink-600);
}
.od-amount-row.is-total {
  padding-top: 7px;
  margin-top: 1px;
  border-top: 1px dashed #e3ecf3;
  font-size: 14px;
  font-weight: 700;
  color: var(--wg-ink-900);
}
.od-amount-row.is-total .num {
  font-size: 17px;
  font-weight: 800;
  color: var(--wg-teal-700);
  letter-spacing: -0.01em;
}
.od-remark {
  display: flex;
  gap: 8px;
  margin-top: 10px;
  padding: 8px 10px;
  border-radius: 10px;
  background: #fffaf0;
  border: 1px solid #f9ecd2;
  font-size: 13px;
  line-height: 1.6;
  color: #7c5316;
}
.od-remark-label {
  flex: none;
  font-weight: 700;
}

/* 地址 */
.od-address-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 10px;
}
.od-addr {
  padding: 11px 12px;
  border-radius: 12px;
  background: #f8fbfc;
  border: 1px solid #edf3f8;
  min-width: 0;
}
.od-addr-head {
  display: flex;
  align-items: center;
  gap: 7px;
  margin-bottom: 6px;
}
.od-addr-icon {
  width: 24px;
  height: 24px;
  border-radius: 8px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 13px;
}
.od-addr-icon.is-pickup {
  color: #b45309;
  background: #fff2dd;
}
.od-addr-icon.is-receiver {
  color: #0369a1;
  background: #e5f4fe;
}
.od-addr-type {
  font-size: 13px;
  font-weight: 650;
  color: var(--wg-ink-500);
  letter-spacing: 0.04em;
}
.od-addr-name {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 5px;
  font-size: 14px;
  font-weight: 700;
  color: var(--wg-ink-900);
  line-height: 1.5;
}
.od-addr-phone {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  font-size: 13px;
  font-weight: 500;
  color: var(--wg-ink-500);
}
.od-addr-phone .el-icon {
  font-size: 12px;
}
.od-addr-detail {
  margin-top: 3px;
  font-size: 13px;
  line-height: 1.6;
  color: var(--wg-ink-700);
  word-break: break-word;
}
.od-addr-meta {
  margin-top: 6px;
  font-size: 12px;
  color: var(--wg-ink-500);
}

/* 配送 */
.od-delivery-grid {
  display: grid;
  grid-template-columns: minmax(0, 0.9fr) minmax(0, 1.1fr);
  gap: 12px;
}
.od-drone {
  padding: 11px 12px;
  border-radius: 12px;
  background: linear-gradient(150deg, #f0faf9, #f7fcfd);
  border: 1px solid #e0f0ef;
}
.od-drone-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
}
.od-drone-code {
  font-size: 15px;
  font-weight: 700;
  color: var(--wg-ink-900);
  letter-spacing: 0.02em;
}
.od-drone-model {
  margin-top: 4px;
  font-size: 13px;
  color: var(--wg-ink-500);
}
.od-battery {
  margin-top: 11px;
}
.od-battery-head {
  display: flex;
  justify-content: space-between;
  font-size: 13px;
  color: var(--wg-ink-600);
  margin-bottom: 5px;
}
.od-battery-head .num {
  font-weight: 700;
  color: var(--wg-ink-800);
}
.od-battery-track {
  height: 7px;
  border-radius: 99px;
  background: #e8f1f4;
  overflow: hidden;
}
.od-battery-fill {
  display: block;
  height: 100%;
  border-radius: 99px;
  background: linear-gradient(90deg, #2dd4bf, #0d9488);
  transition: width 0.4s ease;
}
.od-battery-fill.is-mid {
  background: linear-gradient(90deg, #fbbf24, #f59e0b);
}
.od-battery-fill.is-low {
  background: linear-gradient(90deg, #fb7185, #ef4444);
}
.od-task-meta {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 7px 12px;
  align-content: start;
  margin: 0;
}
.od-task-meta > div {
  min-width: 0;
}
.od-task-meta dt {
  font-size: 12px;
  color: var(--wg-ink-400);
  letter-spacing: 0.03em;
  margin-bottom: 1px;
}
.od-task-meta dd {
  margin: 0;
  font-size: 13px;
  font-weight: 600;
  color: var(--wg-ink-800);
  line-height: 1.5;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.od-pay-strip {
  display: flex;
  flex-wrap: wrap;
  gap: 5px 14px;
  margin-top: 11px;
  padding-top: 10px;
  border-top: 1px dashed #e7eef5;
  font-size: 13px;
  color: var(--wg-ink-500);
}
.od-pay-strip .el-icon {
  vertical-align: -1px;
  margin-right: 2px;
}
.od-no-task {
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 12px;
  border-radius: 11px;
  background: #f8fbfc;
  font-size: 13px;
  color: var(--wg-ink-500);
}
.od-no-task-icon {
  width: 28px;
  height: 28px;
  border-radius: 9px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: var(--wg-teal-700);
  background: var(--wg-teal-50);
}

/* 支付 */
.od-pay-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 9px 16px;
}
.od-pay-grid > div {
  display: flex;
  flex-direction: column;
  gap: 1px;
  min-width: 0;
}
.od-k {
  font-size: 12px;
  color: var(--wg-ink-400);
  letter-spacing: 0.03em;
}
.od-v {
  font-size: 13px;
  font-weight: 600;
  color: var(--wg-ink-800);
  word-break: break-all;
}

/* 评价 */
.od-review-stars {
  display: flex;
  align-items: center;
  gap: 2px;
  color: #dbe4ec;
  font-size: 16px;
}
.od-review-stars .is-on {
  color: #f5b301;
}
.od-review-score {
  margin-left: 5px;
  font-size: 13px;
  font-weight: 700;
  color: var(--wg-ink-800);
}
.od-review-content {
  margin-top: 8px;
  font-size: 13px;
  line-height: 1.7;
  color: var(--wg-ink-700);
}
.od-review-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 5px;
  margin-top: 8px;
}

/* 底部 */
.drawer-foot {
  flex: none;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
  padding: 12px 20px;
  background: #ffffff;
  border-top: 1px solid #edf2f7;
}
.df-note {
  font-size: 13px;
  color: var(--wg-ink-400);
}
.df-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

/* 骨架 */
.od-skeleton {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.sk-hero {
  height: 64px;
  border-radius: 14px;
}
.sk-card {
  background: #fff;
  border: 1px solid #e8eff5;
  border-radius: 16px;
  padding: 16px;
}
.sk-row {
  display: flex;
  align-items: center;
  gap: 11px;
  margin-top: 14px;
}
.sk-thumb {
  width: 52px;
  height: 42px;
  border-radius: 10px;
  flex: none;
}
.sk-col {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

@media (max-width: 620px) {
  .drawer-head {
    padding: 13px 14px;
  }
  .drawer-body {
    padding: 12px 12px 16px;
  }
  .drawer-foot {
    padding: 10px 12px;
  }
  .od-address-grid,
  .od-delivery-grid {
    grid-template-columns: 1fr;
  }
  .df-note {
    display: none;
  }
  .df-actions {
    width: 100%;
    justify-content: flex-end;
  }
}
</style>
