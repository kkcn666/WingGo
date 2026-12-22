<script setup lang="ts">
import { computed } from 'vue'
import type { OrderStep, StatusTone } from '@/utils/orderStatus'
import { formatClock } from '@/utils/format'

/** 7 步订单进度条：数据由 buildOrderSteps(orderStatus, timeline) 结合后端 timeline 计算。 */
const props = withDefaults(
  defineProps<{
    steps: OrderStep[]
    tone?: StatusTone
  }>(),
  { tone: 'progress' },
)

const currentIndex = computed(() => {
  const index = props.steps.findIndex((step) => step.state === 'current')
  return index === -1 ? props.steps.length - 1 : index
})

const toneClass = computed(() => {
  if (props.tone === 'danger') return 'stepper--danger'
  if (props.tone === 'muted') return 'stepper--muted'
  return ''
})
</script>

<template>
  <ol class="stepper" :class="toneClass" aria-label="订单进度">
    <li
      v-for="(step, index) in props.steps"
      :key="step.key"
      class="stepper__item"
      :class="[`is-${step.state}`]"
      :aria-current="step.state === 'current' ? 'step' : undefined"
    >
      <div class="stepper__track">
        <span
          v-if="index > 0"
          class="stepper__line stepper__line--left"
          :class="{ 'is-filled': index <= currentIndex }"
          aria-hidden="true"
        ></span>
        <span
          v-if="index < props.steps.length - 1"
          class="stepper__line stepper__line--right"
          :class="{ 'is-filled': index < currentIndex }"
          aria-hidden="true"
        ></span>
        <span class="stepper__dot" aria-hidden="true">
          <van-icon v-if="step.state === 'done'" name="success" />
        </span>
      </div>
      <span class="stepper__label">{{ step.label }}</span>
      <span class="stepper__time num">{{ step.time ? formatClock(step.time) : '' }}</span>
    </li>
  </ol>
</template>

<style scoped>
.stepper {
  --step-color: var(--wg-primary);
  --step-soft: rgba(14, 140, 130, 0.13);
  display: flex;
  padding: 2px 0 0;
}

.stepper--danger {
  --step-color: #d75745;
  --step-soft: rgba(226, 87, 69, 0.14);
}

.stepper--muted {
  --step-color: #788d8a;
  --step-soft: rgba(113, 134, 131, 0.16);
}

.stepper__item {
  position: relative;
  display: flex;
  flex: 1;
  flex-direction: column;
  align-items: center;
  min-width: 0;
}

.stepper__track {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  width: 100%;
  height: 26px;
}

.stepper__line {
  position: absolute;
  top: 50%;
  width: 50%;
  height: 2px;
  margin-top: -1px;
  background: #e4eeec;
  transition: background-color 0.25s ease;
}

.stepper__line--left {
  left: 0;
}

.stepper__line--right {
  right: 0;
}

.stepper__line.is-filled {
  background: var(--step-color);
}

.stepper__dot {
  position: relative;
  z-index: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  width: 22px;
  height: 22px;
  border: 2px solid #d7e4e1;
  border-radius: 50%;
  background: #ffffff;
  color: #ffffff;
  font-size: 11px;
  line-height: 1;
  transition:
    border-color 0.25s ease,
    background-color 0.25s ease,
    box-shadow 0.25s ease;
}

.stepper__dot::after {
  content: '';
  display: block;
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #d2e0dd;
}

.stepper__item.is-done .stepper__dot {
  border-color: var(--step-color);
  background: var(--step-color);
}

.stepper__item.is-done .stepper__dot::after {
  display: none;
}

.stepper__item.is-current .stepper__dot {
  border-color: var(--step-color);
  background: #ffffff;
  box-shadow: 0 0 0 4px var(--step-soft);
}

.stepper__item.is-current .stepper__dot::after {
  width: 8px;
  height: 8px;
  background: var(--step-color);
}

.stepper__label {
  margin-top: 7px;
  color: var(--wg-faint);
  font-size: 12px;
  font-weight: 600;
  line-height: 1.3;
  white-space: nowrap;
}

.stepper__item.is-done .stepper__label {
  color: var(--wg-text);
}

.stepper__item.is-current .stepper__label {
  color: var(--step-color);
  font-weight: 750;
}

.stepper__time {
  height: 13px;
  margin-top: 2px;
  color: var(--wg-faint);
  font-size: 11px;
  line-height: 1.35;
  white-space: nowrap;
}

.stepper__item.is-current .stepper__time {
  color: var(--step-color);
  font-weight: 600;
}
</style>
