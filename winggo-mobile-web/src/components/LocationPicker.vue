<script setup lang="ts">
import { computed } from 'vue'
import { CAMPUS_SPOTS } from '@/utils/campusSpots'
import type { PickupSpot } from '@/utils/campusSpots'

/** 楼栋点位选择 + 0–1000 归一化坐标微调（地址 / 商家取餐点复用）。 */
const props = withDefaults(
  defineProps<{
    modelValue: { x: number; y: number }
    error?: string
    presets?: PickupSpot[]
  }>(),
  { error: '', presets: () => CAMPUS_SPOTS },
)

const emit = defineEmits<{ 'update:modelValue': [value: { x: number; y: number }] }>()

const list = computed(() => props.presets ?? CAMPUS_SPOTS)

function isActive(spot: PickupSpot): boolean {
  return Math.abs(Number(props.modelValue.x) - spot.x) < 0.01 && Math.abs(Number(props.modelValue.y) - spot.y) < 0.01
}

function choose(spot: PickupSpot): void {
  emit('update:modelValue', { x: spot.x, y: spot.y })
}

function onCoordInput(axis: 'x' | 'y', event: Event): void {
  const raw = (event.target as HTMLInputElement).value
  const value = raw === '' ? Number.NaN : Number(raw)
  emit('update:modelValue', {
    x: axis === 'x' ? value : Number(props.modelValue.x),
    y: axis === 'y' ? value : Number(props.modelValue.y),
  })
}

function displayCoord(value: number): string {
  return Number.isFinite(Number(value)) ? String(value) : ''
}
</script>

<template>
  <div class="loc-picker">
    <div class="loc-picker__grid" role="group" aria-label="常用楼栋点位">
      <button
        v-for="spot in list"
        :key="spot.name"
        type="button"
        class="loc-chip"
        :class="{ 'is-active': isActive(spot) }"
        :aria-pressed="isActive(spot)"
        @click="choose(spot)"
      >
        <van-icon name="location-o" />
        <span class="ellipsis">{{ spot.name }}</span>
        <van-icon v-if="isActive(spot)" name="success" class="loc-chip__check" />
      </button>
    </div>

    <div class="loc-picker__coords">
      <label class="loc-coord">
        <span>点位 X <small>0–1000</small></span>
        <input
          :value="displayCoord(props.modelValue.x)"
          type="number"
          inputmode="decimal"
          min="0"
          max="1000"
          step="10"
          placeholder="0–1000"
          aria-label="点位 X 坐标"
          @input="onCoordInput('x', $event)"
        />
      </label>
      <label class="loc-coord">
        <span>点位 Y <small>0–1000</small></span>
        <input
          :value="displayCoord(props.modelValue.y)"
          type="number"
          inputmode="decimal"
          min="0"
          max="1000"
          step="10"
          placeholder="0–1000"
          aria-label="点位 Y 坐标"
          @input="onCoordInput('y', $event)"
        />
      </label>
    </div>

    <p v-if="props.error" class="loc-picker__error" role="alert">
      <van-icon name="warning-o" /> {{ props.error }}
    </p>
    <p v-else class="loc-picker__hint">点位与坐标为教学演示数据，用于模拟无人机航线起点 / 终点。</p>
  </div>
</template>

<style scoped>
.loc-picker {
  display: flex;
  flex-direction: column;
  gap: 9px;
}

.loc-picker__grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 7px;
}

.loc-chip {
  display: flex;
  align-items: center;
  gap: 5px;
  min-width: 0;
  min-height: 44px;
  padding: 0 9px;
  border: 1px solid var(--wg-line);
  border-radius: 13px;
  background: #f7faf9;
  color: var(--wg-text);
  font-size: 12px;
  font-weight: 550;
  text-align: left;
  transition:
    border-color 0.18s ease,
    background-color 0.18s ease,
    color 0.18s ease;
}

.loc-chip > .van-icon:first-child {
  flex: 0 0 auto;
  color: var(--wg-faint);
  font-size: 14px;
}

.loc-chip span {
  flex: 1;
  min-width: 0;
}

.loc-chip__check {
  flex: 0 0 auto;
  color: var(--wg-primary);
  font-size: 12px;
}

.loc-chip.is-active {
  border-color: var(--wg-primary);
  background: var(--wg-primary-soft);
  color: var(--wg-primary-strong);
  font-weight: 700;
}

.loc-chip.is-active > .van-icon:first-child {
  color: var(--wg-primary);
}

.loc-picker__coords {
  display: flex;
  gap: 8px;
}

.loc-coord {
  display: flex;
  flex: 1;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
  color: var(--wg-muted);
  font-size: 10.5px;
  line-height: 1.35;
}

.loc-coord span {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 4px;
  font-weight: 600;
}

.loc-coord small {
  color: var(--wg-faint);
  font-size: 9.5px;
  font-weight: 400;
}

.loc-coord input {
  width: 100%;
  height: 42px;
  padding: 0 10px;
  border: 1px solid var(--wg-line);
  border-radius: 12px;
  outline: 0;
  background: #f7faf9;
  color: var(--wg-ink);
  font-family: var(--wg-font-num);
  font-size: 15px;
  font-variant-numeric: tabular-nums;
  transition:
    border-color 0.18s ease,
    box-shadow 0.18s ease;
  appearance: textfield;
  -moz-appearance: textfield;
}

.loc-coord input::-webkit-outer-spin-button,
.loc-coord input::-webkit-inner-spin-button {
  margin: 0;
  -webkit-appearance: none;
}

.loc-coord input:focus {
  border-color: var(--wg-primary);
  background: #ffffff;
  box-shadow: 0 0 0 3px rgba(14, 140, 130, 0.1);
}

.loc-picker__hint {
  color: var(--wg-faint);
  font-size: 10.5px;
  line-height: 1.5;
}

.loc-picker__error {
  display: flex;
  align-items: center;
  gap: 4px;
  color: var(--wg-danger);
  font-size: 11.5px;
  line-height: 1.45;
}
</style>
