<script setup lang="ts">
import { computed, ref } from 'vue'
import { Location } from '@element-plus/icons-vue'
import { clampCoord } from '@/utils/format'

/**
 * 校园示意坐标拾取器（0–1000 归一化坐标，教学模拟，非真实地理定位）
 * 点击或拖动示意图即可设置 x / y，也可在右侧数字输入框精确录入。
 */
const props = withDefaults(defineProps<{ x: number; y: number; disabled?: boolean }>(), { disabled: false })
const emit = defineEmits<{ (event: 'update:x', value: number): void; (event: 'update:y', value: number): void }>()

const canvasRef = ref<HTMLDivElement | null>(null)
const dragging = ref(false)

const pctX = computed(() => `${Math.min(100, Math.max(0, Number(props.x) || 0)) / 10}%`)
const pctY = computed(() => `${Math.min(100, Math.max(0, Number(props.y) || 0)) / 10}%`)

const xModel = computed<number>({
  get: () => Math.round((Number(props.x) || 0) * 100) / 100,
  set: (value) => emit('update:x', clampCoord(Number(value ?? 0))),
})
const yModel = computed<number>({
  get: () => Math.round((Number(props.y) || 0) * 100) / 100,
  set: (value) => emit('update:y', clampCoord(Number(value ?? 0))),
})

function pointFromEvent(event: PointerEvent | MouseEvent): { x: number; y: number } | null {
  const el = canvasRef.value
  if (!el) return null
  const rect = el.getBoundingClientRect()
  if (rect.width <= 0 || rect.height <= 0) return null
  const rx = Math.min(1, Math.max(0, (event.clientX - rect.left) / rect.width))
  const ry = Math.min(1, Math.max(0, (event.clientY - rect.top) / rect.height))
  return { x: Math.round(rx * 1000), y: Math.round(ry * 1000) }
}

function applyPoint(event: PointerEvent | MouseEvent): void {
  if (props.disabled) return
  const point = pointFromEvent(event)
  if (!point) return
  emit('update:x', point.x)
  emit('update:y', point.y)
}

function onPointerDown(event: PointerEvent): void {
  if (props.disabled) return
  dragging.value = true
  applyPoint(event)
  ;(event.currentTarget as HTMLElement | null)?.setPointerCapture?.(event.pointerId)
}

function onPointerMove(event: PointerEvent): void {
  if (dragging.value) applyPoint(event)
}

function onPointerUp(event: PointerEvent): void {
  if (!dragging.value) return
  dragging.value = false
  ;(event.currentTarget as HTMLElement | null)?.releasePointerCapture?.(event.pointerId)
}

function onKeyPick(event: KeyboardEvent): void {
  if (props.disabled) return
  const step = event.shiftKey ? 50 : 10
  if (event.key === 'ArrowLeft') emit('update:x', clampCoord(props.x - step))
  else if (event.key === 'ArrowRight') emit('update:x', clampCoord(props.x + step))
  else if (event.key === 'ArrowUp') emit('update:y', clampCoord(props.y - step))
  else if (event.key === 'ArrowDown') emit('update:y', clampCoord(props.y + step))
  else return
  event.preventDefault()
}
</script>

<template>
  <div class="coord-picker" :class="{ 'is-disabled': disabled }">
    <div
      ref="canvasRef"
      class="cp-canvas"
      role="application"
      tabindex="0"
      aria-label="校园示意坐标拾取：点击、拖动或使用方向键设置 x、y（0–1000）"
      @pointerdown="onPointerDown"
      @pointermove="onPointerMove"
      @pointerup="onPointerUp"
      @pointercancel="onPointerUp"
      @keydown="onKeyPick"
    >
      <div class="cp-pattern" aria-hidden="true"></div>
      <div class="cp-block cp-b1" aria-hidden="true"></div>
      <div class="cp-block cp-b2" aria-hidden="true"></div>
      <div class="cp-block cp-b3" aria-hidden="true"></div>
      <div class="cp-park cp-p1" aria-hidden="true"></div>
      <div class="cp-park cp-p2" aria-hidden="true"></div>
      <span class="cp-road cp-road-h" aria-hidden="true"></span>
      <span class="cp-road cp-road-v" aria-hidden="true"></span>
      <span class="cp-axis cp-axis-origin" aria-hidden="true">0, 0</span>
      <span class="cp-axis cp-axis-end" aria-hidden="true">1000, 1000</span>
      <span class="cp-readout num" aria-hidden="true">X {{ xModel }} · Y {{ yModel }}</span>
      <span class="cp-cross cp-cross-x" :style="{ left: pctX }" aria-hidden="true"></span>
      <span class="cp-cross cp-cross-y" :style="{ top: pctY }" aria-hidden="true"></span>
      <span class="cp-marker" :style="{ left: pctX, top: pctY }" aria-hidden="true">
        <i class="cp-pulse"></i>
        <i class="cp-dot"><el-icon><Location /></el-icon></i>
      </span>
    </div>
    <div class="cp-inputs">
      <label class="cp-field">
        <span class="cp-label">X 坐标</span>
        <el-input-number v-model="xModel" :min="0" :max="1000" :step="10" :disabled="disabled" controls-position="right" />
      </label>
      <label class="cp-field">
        <span class="cp-label">Y 坐标</span>
        <el-input-number v-model="yModel" :min="0" :max="1000" :step="10" :disabled="disabled" controls-position="right" />
      </label>
    </div>
    <p class="cp-hint">
      <el-icon><Location /></el-icon>
      教学模拟坐标（0–1000），用于示意取餐点位与模拟航线，不代表真实地理定位；点击示意图或拖动标记可快速拾取。
    </p>
  </div>
</template>

<style scoped>
.coord-picker {
  display: flex;
  flex-direction: column;
  gap: 11px;
  min-width: 0;
}
.cp-canvas {
  position: relative;
  width: 100%;
  aspect-ratio: 2.75 / 1;
  min-height: 150px;
  border-radius: 14px;
  overflow: hidden;
  cursor: crosshair;
  background:
    radial-gradient(60% 90% at 88% 12%, rgba(45, 212, 191, 0.16), transparent 65%),
    linear-gradient(150deg, #eff8fb 0%, #e4f1f8 52%, #edf7f8 100%);
  border: 1px solid #d8e7f0;
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, 0.8);
  touch-action: none;
  user-select: none;
}
.cp-canvas:focus-visible {
  outline: 2px solid var(--wg-teal-500);
  outline-offset: 2px;
}
.cp-pattern {
  position: absolute;
  inset: 0;
  background-image:
    linear-gradient(rgba(120, 160, 185, 0.14) 1px, transparent 1px),
    linear-gradient(90deg, rgba(120, 160, 185, 0.14) 1px, transparent 1px);
  background-size: 10% 20%;
  opacity: 0.8;
}
.cp-block {
  position: absolute;
  border-radius: 10px;
  background: linear-gradient(150deg, #dbe8f1, #cddeea);
  box-shadow: 0 4px 10px -6px rgba(30, 70, 100, 0.35);
  opacity: 0.9;
}
.cp-b1 {
  left: 9%;
  top: 12%;
  width: 19%;
  height: 34%;
}
.cp-b2 {
  right: 11%;
  top: 14%;
  width: 21%;
  height: 29%;
}
.cp-b3 {
  left: 46%;
  bottom: 11%;
  width: 17%;
  height: 27%;
}
.cp-park {
  position: absolute;
  border-radius: 50%;
  background: radial-gradient(circle at 35% 30%, #d4efdf, #bfe4d2);
  opacity: 0.88;
}
.cp-p1 {
  left: 12%;
  bottom: 9%;
  width: 20%;
  height: 34%;
}
.cp-p2 {
  right: 16%;
  bottom: 6%;
  width: 25%;
  height: 38%;
}
.cp-road {
  position: absolute;
  background: rgba(255, 255, 255, 0.72);
  box-shadow: 0 0 0 1px rgba(190, 210, 225, 0.4);
}
.cp-road-h {
  left: 0;
  right: 0;
  top: 50%;
  height: 9%;
  transform: translateY(-50%);
}
.cp-road-v {
  top: 0;
  bottom: 0;
  left: 38%;
  width: 5%;
  transform: translateX(-50%);
}
.cp-axis {
  position: absolute;
  font-size: 9.5px;
  font-weight: 600;
  letter-spacing: 0.02em;
  color: rgba(75, 104, 130, 0.62);
  padding: 1px 5px;
  border-radius: 5px;
  background: rgba(255, 255, 255, 0.6);
  pointer-events: none;
}
.cp-axis-origin {
  left: 5px;
  top: 5px;
}
.cp-axis-end {
  right: 5px;
  bottom: 5px;
}
.cp-readout {
  position: absolute;
  right: 7px;
  top: 7px;
  padding: 2px 8px;
  border-radius: 7px;
  background: rgba(10, 33, 59, 0.82);
  color: #d8f7f2;
  font-size: 10.5px;
  font-weight: 600;
  letter-spacing: 0.02em;
  pointer-events: none;
  backdrop-filter: blur(4px);
}
.cp-cross {
  position: absolute;
  pointer-events: none;
  background: rgba(13, 148, 136, 0.36);
}
.cp-cross-x {
  top: 0;
  bottom: 0;
  width: 1px;
  transform: translateX(-0.5px);
}
.cp-cross-y {
  left: 0;
  right: 0;
  height: 1px;
  transform: translateY(-0.5px);
}
.cp-marker {
  position: absolute;
  transform: translate(-50%, -50%);
  pointer-events: none;
  display: flex;
  align-items: center;
  justify-content: center;
}
.cp-pulse {
  position: absolute;
  width: 36px;
  height: 36px;
  border-radius: 50%;
  background: rgba(20, 184, 166, 0.2);
  border: 1px solid rgba(20, 184, 166, 0.35);
  animation: wg-pulse 2.2s ease-in-out infinite;
}
.cp-dot {
  position: relative;
  width: 26px;
  height: 26px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  background: #fff;
  border: 2px solid var(--wg-teal-500);
  color: var(--wg-teal-700);
  font-size: 14px;
  box-shadow: 0 8px 16px -8px rgba(8, 60, 70, 0.55);
}
.cp-inputs {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}
.cp-field {
  display: flex;
  flex-direction: column;
  gap: 5px;
  min-width: 0;
}
.cp-label {
  font-size: 12px;
  font-weight: 600;
  color: var(--wg-ink-600);
}
.cp-hint {
  display: flex;
  align-items: flex-start;
  gap: 5px;
  font-size: 11.5px;
  line-height: 1.6;
  color: var(--wg-ink-500);
}
.cp-hint .el-icon {
  flex: none;
  margin-top: 2px;
  color: var(--wg-teal-600);
}
.is-disabled .cp-canvas {
  cursor: not-allowed;
  filter: grayscale(0.35);
  opacity: 0.8;
}
@media (max-width: 520px) {
  .cp-inputs {
    grid-template-columns: 1fr;
  }
}
</style>
