<script setup lang="ts">
import { computed } from 'vue'
import type { TrackingDroneVO, TrackingTaskVO } from '@/types/api'
import DroneGlyph from './DroneGlyph.vue'

/** 无人机状态卡：编号 / 型号 / 状态 / 电量条 / 机巢 / 当前载重 / 任务号。无任务时展示待命占位。 */
const props = withDefaults(
  defineProps<{
    drone: TrackingDroneVO | null
    task?: TrackingTaskVO | null
    orderStatus?: string | null
  }>(),
  { task: null, orderStatus: '' },
)

const battery = computed(() => {
  const value = Number(props.drone?.batteryPercent ?? 0)
  return Math.min(100, Math.max(0, Math.round(Number.isFinite(value) ? value : 0)))
})

const batteryColor = computed(() => {
  if (battery.value >= 50) return '#12a392'
  if (battery.value >= 25) return '#e99a2d'
  return '#e25745'
})

const statusTone = computed(() => {
  switch (props.drone?.status) {
    case 'DELIVERING':
    case 'LANDING':
      return 'progress'
    case 'LOADING':
    case 'RETURNING':
    case 'CHARGING':
      return 'busy'
    default:
      return 'idle'
  }
})

const loadText = computed(() => {
  if (!props.drone) return ''
  const current = Math.max(0, Math.round(Number(props.drone.currentLoadGrams ?? 0)))
  const max = Math.max(0, Math.round(Number(props.drone.maxPayloadGrams ?? 0)))
  return `${current}g / ${max}g`
})

const emptyCopy = computed(() => {
  if (props.orderStatus === 'CANCELLED') return '订单已取消，本单未安排无人机。'
  if (props.orderStatus === 'EXCEPTION') return '当前没有执飞无人机，平台正在处理异常。'
  return '订单派单后，这里将展示执飞无人机编号、状态与电量。'
})
</script>

<template>
  <section v-if="props.drone" class="drone-card wg-card" aria-label="执飞无人机状态">
    <header class="drone-card__head">
      <span class="drone-card__icon"><DroneGlyph :size="38" /></span>
      <div class="drone-card__title">
        <p class="eyebrow">DELIVERY DRONE</p>
        <h3 class="drone-card__code num">{{ props.drone.code }}</h3>
        <p class="drone-card__model">{{ props.drone.model || '翼递配送无人机' }}</p>
      </div>
      <span class="drone-card__status" :class="`is-${statusTone}`">
        <i aria-hidden="true"></i>{{ props.drone.statusLabel }}
      </span>
    </header>

    <div class="drone-card__battery">
      <div class="drone-card__battery-head">
        <span class="drone-card__label">电池电量 <small>模拟</small></span>
        <strong class="num" :style="{ color: batteryColor }">{{ battery }}%</strong>
      </div>
      <div
        class="battery"
        role="meter"
        aria-label="无人机电量"
        aria-valuemin="0"
        aria-valuemax="100"
        :aria-valuenow="battery"
      >
        <div class="battery__body">
          <div class="battery__fill" :style="{ width: `${battery}%`, background: batteryColor }"></div>
        </div>
        <i class="battery__cap" aria-hidden="true"></i>
      </div>
    </div>

    <dl class="drone-card__meta">
      <div class="drone-card__meta-item">
        <dt>所在机巢</dt>
        <dd class="ellipsis">{{ props.drone.nestName }}</dd>
      </div>
      <div class="drone-card__meta-item">
        <dt>当前载重</dt>
        <dd class="num">{{ loadText }}</dd>
      </div>
    </dl>

    <div v-if="props.task" class="drone-card__task">
      <span class="num">任务 {{ props.task.taskNo }}</span>
      <span class="drone-card__task-status">{{ props.task.statusLabel }}</span>
    </div>

    <p class="drone-card__note">
      <van-icon name="info-o" />
      <span>无人机替代骑手配送；编号、位置、电量与轨迹均为教学模拟数据，不代表真实飞行。</span>
    </p>
  </section>

  <section v-else class="drone-card drone-card--empty wg-card" aria-label="无人机待命">
    <span class="drone-card__icon drone-card__icon--muted"><DroneGlyph :size="34" /></span>
    <div class="drone-card__empty-body">
      <h3>无人机待命中</h3>
      <p>{{ emptyCopy }}</p>
    </div>
  </section>
</template>

<style scoped>
.drone-card {
  padding: 16px;
  border-radius: 22px;
}

.drone-card__head {
  display: flex;
  align-items: flex-start;
  gap: 11px;
}

.drone-card__icon {
  display: inline-flex;
  flex: 0 0 52px;
  align-items: center;
  justify-content: center;
  width: 52px;
  height: 52px;
  border-radius: 17px;
  background: linear-gradient(145deg, #e2f5f1 0%, #f5fbfa 100%);
  color: var(--wg-primary-strong);
}

.drone-card__icon--muted {
  background: #f3f7f6;
  color: var(--wg-faint);
}

.drone-card__title {
  flex: 1;
  min-width: 0;
}

.drone-card__code {
  margin-top: 1px;
  color: var(--wg-ink);
  font-size: 19px;
  font-weight: 800;
  letter-spacing: 0.01em;
  line-height: 1.25;
}

.drone-card__model {
  margin-top: 1px;
  color: var(--wg-muted);
  font-size: 12px;
  line-height: 1.4;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.drone-card__status {
  display: inline-flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 5px;
  height: 26px;
  padding: 0 9px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 700;
  white-space: nowrap;
}

.drone-card__status i {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: currentColor;
}

.drone-card__status.is-progress {
  background: var(--wg-primary-soft);
  color: var(--wg-primary-strong);
}

.drone-card__status.is-busy {
  background: var(--wg-amber-soft);
  color: #96610f;
}

.drone-card__status.is-idle {
  background: #edf2f1;
  color: #647875;
}

.drone-card__battery {
  margin-top: 14px;
  padding: 11px 12px;
  border-radius: 15px;
  background: #f7faf9;
  border: 1px solid rgba(16, 73, 67, 0.05);
}

.drone-card__battery-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 7px;
}

.drone-card__label {
  color: var(--wg-text);
  font-size: 13px;
  font-weight: 600;
}

.drone-card__label small {
  margin-left: 2px;
  color: var(--wg-faint);
  font-size: 11px;
  font-weight: 400;
}

.drone-card__battery-head strong {
  font-size: 16px;
  font-weight: 800;
  line-height: 1;
}

.battery {
  display: flex;
  align-items: center;
  gap: 3px;
}

.battery__body {
  position: relative;
  flex: 1;
  height: 9px;
  border-radius: 999px;
  background: #e7f0ee;
  overflow: hidden;
}

.battery__fill {
  height: 100%;
  border-radius: 999px;
  transition:
    width 0.6s ease,
    background-color 0.3s ease;
}

.battery__cap {
  width: 3px;
  height: 5px;
  border-radius: 0 2px 2px 0;
  background: #cedddb;
}

.drone-card__meta {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 10px;
  margin: 12px 0 0;
}

.drone-card__meta-item {
  min-width: 0;
  padding: 9px 11px;
  border-radius: 13px;
  background: #fbfcfc;
  border: 1px solid var(--wg-line);
}

.drone-card__meta-item dt {
  color: var(--wg-faint);
  font-size: 11px;
  line-height: 1.4;
}

.drone-card__meta-item dd {
  margin: 2px 0 0;
  color: var(--wg-ink);
  font-size: 12.5px;
  font-weight: 650;
  line-height: 1.4;
}

.drone-card__task {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-top: 10px;
  padding: 8px 11px;
  border-radius: 12px;
  background: var(--wg-primary-mist);
  color: var(--wg-primary-strong);
  font-size: 12px;
  line-height: 1.4;
}

.drone-card__task-status {
  flex: 0 0 auto;
  font-weight: 700;
}

.drone-card__note {
  display: flex;
  align-items: flex-start;
  gap: 5px;
  margin-top: 11px;
  color: var(--wg-muted);
  font-size: 12px;
  line-height: 1.55;
}

.drone-card__note .van-icon {
  flex: 0 0 auto;
  margin-top: 2px;
  font-size: 13px;
  color: var(--wg-primary);
}

.drone-card--empty {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 15px 16px;
}

.drone-card__empty-body {
  min-width: 0;
}

.drone-card__empty-body h3 {
  color: var(--wg-ink);
  font-size: 14.5px;
  font-weight: 750;
  line-height: 1.4;
}

.drone-card__empty-body p {
  margin-top: 3px;
  color: var(--wg-muted);
  font-size: 13px;
  line-height: 1.55;
}
</style>
