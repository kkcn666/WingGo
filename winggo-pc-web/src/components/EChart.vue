<script setup lang="ts">
/**
 * ECharts 容器：
 * - 统一初始化 / setOption / ResizeObserver + window resize 自适应
 * - onBeforeUnmount 时 disconnect + 移除监听 + dispose，避免内存泄漏
 * - loading 骨架与空态覆盖（空数据不画假图，显示“暂无数据”）
 */
import { nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import * as echarts from 'echarts'
import type { EChartsOption } from 'echarts'
import EmptyState from './EmptyState.vue'

const props = withDefaults(
  defineProps<{
    option: EChartsOption | null
    height?: string
    loading?: boolean
    empty?: boolean
    emptyTitle?: string
    emptyDescription?: string
    ariaLabel?: string
  }>(),
  {
    height: '300px',
    loading: false,
    empty: false,
    emptyTitle: '暂无数据',
    emptyDescription: '',
    ariaLabel: '数据图表',
  },
)

const chartEl = ref<HTMLDivElement | null>(null)
let chart: echarts.ECharts | null = null
let resizeObserver: ResizeObserver | null = null
let rafId = 0
let disposed = false

function ensureChart(): void {
  if (disposed || chart || !chartEl.value) return
  chart = echarts.init(chartEl.value)
}

function applyOption(): void {
  ensureChart()
  if (!chart || !props.option) return
  chart.setOption(props.option, true)
}

function resizeChart(): void {
  if (rafId) cancelAnimationFrame(rafId)
  rafId = requestAnimationFrame(() => {
    rafId = 0
    if (!disposed) chart?.resize()
  })
}

function handleWindowResize(): void {
  resizeChart()
}

onMounted(() => {
  ensureChart()
  applyOption()
  resizeObserver = new ResizeObserver(() => resizeChart())
  if (chartEl.value) resizeObserver.observe(chartEl.value)
  window.addEventListener('resize', handleWindowResize)
})

watch(
  () => props.option,
  () => {
    void nextTick(() => {
      applyOption()
      resizeChart()
    })
  },
  { deep: true },
)

watch(
  () => [props.loading, props.empty],
  () => {
    void nextTick(() => resizeChart())
  },
)

onBeforeUnmount(() => {
  disposed = true
  if (rafId) cancelAnimationFrame(rafId)
  resizeObserver?.disconnect()
  resizeObserver = null
  window.removeEventListener('resize', handleWindowResize)
  chart?.dispose()
  chart = null
})
</script>

<template>
  <div class="echart" :style="{ height }">
    <div ref="chartEl" class="echart-canvas" role="img" :aria-label="ariaLabel"></div>
    <div v-if="loading" class="echart-overlay">
      <div class="chart-skeleton" aria-hidden="true">
        <div v-for="n in 8" :key="n" class="cs-bar" :style="{ height: `${26 + ((n * 17) % 46)}%` }"></div>
      </div>
      <span class="echart-state-text">图表加载中…</span>
    </div>
    <div v-else-if="empty" class="echart-overlay is-empty">
      <EmptyState compact :title="emptyTitle" :description="emptyDescription" />
    </div>
  </div>
</template>

<style scoped>
.echart {
  position: relative;
  width: 100%;
  min-height: 180px;
}
.echart-canvas {
  width: 100%;
  height: 100%;
}
.echart-overlay {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  background: #fff;
  border-radius: 12px;
}
.echart-overlay.is-empty {
  background: rgba(255, 255, 255, 0.86);
}
.echart-state-text {
  font-size: 12px;
  color: var(--wg-ink-400);
  letter-spacing: 0.04em;
}
.chart-skeleton {
  width: min(72%, 420px);
  height: 58%;
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 8px;
  padding: 0 4px;
  border-bottom: 1px solid #edf2f7;
}
.cs-bar {
  flex: 1;
  border-radius: 6px 6px 0 0;
  background: linear-gradient(180deg, #d9f0ed, #eef8f7);
  animation: wg-pulse 1.6s ease-in-out infinite;
}
.cs-bar:nth-child(2n) {
  animation-delay: 0.25s;
}
.cs-bar:nth-child(3n) {
  animation-delay: 0.5s;
}
</style>
