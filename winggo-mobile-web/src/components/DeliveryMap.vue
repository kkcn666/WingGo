<script setup lang="ts">
import { computed, useId } from 'vue'
import type { Position, RoutePoint, TraveledPoint } from '@/types/api'
import { buildSmoothPath, clampToMap, getHeadingDegrees, getRouteMarkers } from '@/utils/route'

/**
 * 配送模拟地图（纯 SVG，无地图 SDK / 无外网资源）：
 * - 完整航线 route（虚线）、已走航迹 traveled（渐变实线）、当前位置动点（脉冲 + 航向箭头）；
 * - 取餐点 / 收货点 / 机巢标记与图例；
 * - 所有坐标与进度均来自 GET /orders/{id}/tracking，前端不模拟飞行。
 */
const props = withDefaults(
  defineProps<{
    route: RoutePoint[]
    traveled: TraveledPoint[]
    currentPosition: Position | null
    progressPercent?: number
    phaseLabel?: string
  }>(),
  { progressPercent: 0, phaseLabel: '' },
)

const rawUid = useId()
const uid = rawUid.replace(/[^a-zA-Z0-9_-]/g, '')
const routeGradientId = `wg-route-${uid}`
const mapBgId = `wg-mapbg-${uid}`
const dotPatternId = `wg-mapdots-${uid}`

const hasRoute = computed(() => props.route.length > 0)
const progress = computed(() => {
  const value = Number(props.progressPercent)
  if (!Number.isFinite(value)) return 0
  return Math.min(100, Math.max(0, Math.round(value)))
})
const fullPath = computed(() => buildSmoothPath(props.route))
const traveledPath = computed(() => buildSmoothPath(props.traveled))
const heading = computed(() => (props.traveled.length >= 2 ? getHeadingDegrees(props.traveled) : 0))

const current = computed<Position | null>(() => {
  if (!props.currentPosition) return null
  const x = Number(props.currentPosition.x)
  const y = Number(props.currentPosition.y)
  if (!Number.isFinite(x) || !Number.isFinite(y)) return null
  return { x: clampToMap(x, 40, 960), y: clampToMap(y, 40, 960) }
})

interface MapMarker {
  key: string
  x: number
  y: number
  glyph: string
  label: string
  color: string
  labelX: number
  labelY: number
}

const markers = computed<MapMarker[]>(() => {
  const points = getRouteMarkers(props.route)
  const make = (key: string, point: Position | null, glyph: string, label: string, color: string): MapMarker | null => {
    if (!point) return null
    const x = clampToMap(Number(point.x), 0, 1000)
    const y = clampToMap(Number(point.y), 0, 1000)
    // 标签避让：取餐点 / 机巢默认在上方，收货点默认在下方；靠边时翻转到另一侧
    let labelY: number
    if (key === 'delivery') labelY = y > 800 ? -96 : 96
    else labelY = y < 190 ? 96 : -96
    return {
      key,
      x,
      y,
      glyph,
      label,
      color,
      // 标签水平居中于点位并夹取在地图内
      labelX: clampToMap(x, 82, 918) - x,
      labelY,
    }
  }
  return [
    make('pickup', points.pickup, '取', '取餐点', '#EE9B2E'),
    make('delivery', points.delivery, '收', '收货点', '#0E8C82'),
    make('nest', points.nest, '巢', '机巢', '#1E3F3C'),
  ].filter((item): item is MapMarker => item !== null)
})

const ariaLabel = computed(() => {
  if (!hasRoute.value) return '校园示意地图：尚未生成配送航线'
  const phase = props.phaseLabel ? `，当前阶段${props.phaseLabel}` : ''
  return `校园示意地图：无人机配送模拟航线，航程进度 ${progress.value}%${phase}`
})
</script>

<template>
  <div class="dmap" :class="{ 'dmap--empty': !hasRoute }">
    <div class="dmap__canvas">
      <svg class="dmap__svg" viewBox="0 0 1000 1000" preserveAspectRatio="xMidYMid meet" role="img" :aria-label="ariaLabel">
        <defs>
          <linearGradient :id="mapBgId" x1="0" y1="0" x2="1" y2="1">
            <stop offset="0" stop-color="#EDF7F4" />
            <stop offset="0.55" stop-color="#F4FAF7" />
            <stop offset="1" stop-color="#EEF7EF" />
          </linearGradient>
          <linearGradient :id="routeGradientId" gradientUnits="userSpaceOnUse" x1="80" y1="120" x2="900" y2="880">
            <stop offset="0" stop-color="#17B3A3" />
            <stop offset="1" stop-color="#0A776E" />
          </linearGradient>
          <pattern :id="dotPatternId" width="52" height="52" patternUnits="userSpaceOnUse">
            <circle cx="26" cy="26" r="2.4" fill="#C9DFDA" />
          </pattern>
        </defs>

        <!-- 静态校园示意图（非真实地理） -->
        <rect width="1000" height="1000" :fill="`url(#${mapBgId})`" />
        <rect width="1000" height="1000" :fill="`url(#${dotPatternId})`" opacity=".55" />
        <path d="M-40 70 C 150 20 330 80 320 250 C 310 400 130 440 -40 400 Z" fill="#DCF1E8" />
        <path d="M 740 600 C 820 520 980 540 1060 620 L 1060 1010 C 900 1030 760 920 730 800 Z" fill="#DDF2EA" opacity=".85" />
        <path
          d="M -40 600 C 180 560 330 650 540 620 C 760 590 860 540 1050 590"
          fill="none"
          stroke="#ffffff"
          stroke-width="56"
          stroke-linecap="round"
        />
        <path
          d="M 220 -40 C 235 180 160 360 235 560 C 290 720 270 880 250 1050"
          fill="none"
          stroke="#ffffff"
          stroke-width="40"
          stroke-linecap="round"
        />
        <path
          d="M 660 -40 C 630 160 760 280 740 450 C 720 620 640 760 690 1050"
          fill="none"
          stroke="#ffffff"
          stroke-width="34"
          stroke-linecap="round"
          opacity=".9"
        />
        <g fill="#E3EFEC">
          <rect x="50" y="110" width="135" height="88" rx="22" />
          <rect x="430" y="110" width="160" height="96" rx="24" />
          <rect x="810" y="250" width="128" height="98" rx="24" />
          <rect x="95" y="690" width="160" height="110" rx="26" />
          <rect x="455" y="740" width="120" height="92" rx="22" />
          <rect x="815" y="760" width="135" height="110" rx="24" />
          <rect x="820" y="100" width="90" height="70" rx="18" opacity=".8" />
        </g>
        <g fill="#F2F9F7" opacity=".9">
          <rect x="68" y="128" width="99" height="16" rx="8" />
          <rect x="448" y="128" width="124" height="16" rx="8" />
          <rect x="828" y="268" width="92" height="16" rx="8" />
          <rect x="115" y="708" width="120" height="16" rx="8" />
          <rect x="473" y="758" width="84" height="16" rx="8" />
          <rect x="833" y="778" width="99" height="16" rx="8" />
        </g>
        <g class="dmap__zone-label" fill="#9DB9B4" text-anchor="middle">
          <text x="118" y="180">教学区</text>
          <text x="510" y="184">图书馆</text>
          <text x="874" y="322">体育馆</text>
          <text x="175" y="760">宿舍区</text>
          <text x="515" y="804">生活区</text>
          <text x="882" y="836">运动场</text>
        </g>
        <text x="964" y="962" text-anchor="end" class="dmap__watermark" fill="#93B1AB">校园示意 · 非真实地图</text>

        <!-- 动态航线（后端 16 点 route + traveled + currentPosition） -->
        <g v-if="hasRoute">
          <path
            class="dmap__route"
            :d="fullPath"
            fill="none"
            :stroke="`url(#${routeGradientId})`"
            stroke-width="11"
            stroke-linecap="round"
            stroke-linejoin="round"
            stroke-dasharray="2 26"
            opacity=".5"
          />
          <path
            v-if="props.traveled.length"
            class="dmap__traveled"
            :d="traveledPath"
            fill="none"
            :stroke="`url(#${routeGradientId})`"
            stroke-width="20"
            stroke-linecap="round"
            stroke-linejoin="round"
          />

          <g v-for="marker in markers" :key="marker.key" :transform="`translate(${marker.x} ${marker.y})`">
            <circle r="46" fill="#ffffff" opacity=".92" />
            <circle r="35" :fill="marker.color" />
            <circle r="35" fill="none" stroke="#ffffff" stroke-width="5" />
            <text y="12" text-anchor="middle" class="dmap__marker-glyph">{{ marker.glyph }}</text>
            <g :transform="`translate(${marker.labelX} ${marker.labelY})`">
              <rect x="-68" y="-27" width="136" height="54" rx="27" :fill="marker.color" />
              <text y="10" text-anchor="middle" class="dmap__marker-label">{{ marker.label }}</text>
            </g>
          </g>

          <g v-if="current" class="dmap__current" :transform="`translate(${current.x} ${current.y})`">
            <circle class="dmap__pulse dmap__pulse--a" r="46" fill="#FF7A3D" />
            <circle class="dmap__pulse dmap__pulse--b" r="46" fill="#FF7A3D" />
            <circle r="35" fill="#ffffff" opacity=".96" />
            <circle r="27" fill="#FF7A3D" />
            <g :transform="`rotate(${heading})`">
              <path d="M0 -15 L12 11 L0 5 L-12 11 Z" fill="#ffffff" />
            </g>
          </g>
        </g>
      </svg>

      <div class="dmap__chips">
        <span class="dmap__chip">
          <i v-if="hasRoute" class="live-dot live-dot--teal" aria-hidden="true"></i>
          {{ hasRoute ? `航程 ${progress}%` : '校园示意地图' }}
        </span>
        <span class="dmap__chip dmap__chip--ghost">{{ hasRoute ? '模拟航线' : '待派单' }}</span>
      </div>

      <div v-if="!hasRoute" class="dmap__empty">
        <span class="dmap__empty-icon"><van-icon name="map-marked" /></span>
        <p class="dmap__empty-title">等待派单后生成航线</p>
        <p class="dmap__empty-desc">派单成功后，这里会展示完整航线、已走航迹与无人机当前位置</p>
      </div>
    </div>

    <div v-if="hasRoute" class="dmap__legend" aria-label="地图图例">
      <span class="dmap__legend-item"><i class="lg-dot" style="background: #ee9b2e"></i>取餐点</span>
      <span class="dmap__legend-item"><i class="lg-dot" style="background: #0e8c82"></i>收货点</span>
      <span class="dmap__legend-item"><i class="lg-dot" style="background: #1e3f3c"></i>机巢</span>
      <span class="dmap__legend-item"><i class="lg-line lg-line--dashed"></i>计划航线</span>
      <span class="dmap__legend-item"><i class="lg-line lg-line--solid"></i>已走航迹</span>
      <span class="dmap__legend-item"><i class="lg-current"></i>当前位置</span>
    </div>
  </div>
</template>

<style scoped>
.dmap {
  width: 100%;
}

.dmap__canvas {
  position: relative;
  overflow: hidden;
  width: 100%;
  aspect-ratio: 1.24 / 1;
  border-radius: 18px;
  background: #eaf5f2;
  isolation: isolate;
}

.dmap__svg {
  display: block;
  width: 100%;
  height: 100%;
}

.dmap__zone-label text {
  font-family: var(--wg-font);
  font-size: 28px;
  font-weight: 600;
  letter-spacing: 3px;
}

.dmap__watermark {
  font-family: var(--wg-font);
  font-size: 25px;
  font-weight: 500;
  letter-spacing: 1px;
}

.dmap__marker-glyph {
  fill: #ffffff;
  font-family: var(--wg-font);
  font-size: 33px;
  font-weight: 700;
}

.dmap__marker-label {
  fill: #ffffff;
  font-family: var(--wg-font);
  font-size: 29px;
  font-weight: 600;
  letter-spacing: 2px;
}

.dmap__pulse {
  transform-box: fill-box;
  transform-origin: center;
  animation: wg-map-pulse 2.4s ease-out infinite;
}

.dmap__pulse--b {
  animation-delay: 1.2s;
}

.dmap__chips {
  position: absolute;
  top: 10px;
  right: 10px;
  left: 10px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  pointer-events: none;
}

.dmap__chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 28px;
  padding: 0 10px;
  border: 1px solid rgba(255, 255, 255, 0.9);
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.9);
  color: var(--wg-primary-strong);
  font-size: 11px;
  font-weight: 700;
  line-height: 1;
  box-shadow: 0 5px 14px -8px rgba(6, 66, 60, 0.35);
  -webkit-backdrop-filter: blur(8px);
  backdrop-filter: blur(8px);
}

.dmap__chip--ghost {
  color: var(--wg-text);
}

.dmap__empty {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 34px 26px 10px;
  background: linear-gradient(180deg, rgba(243, 249, 247, 0.55), rgba(243, 249, 247, 0.86));
  text-align: center;
}

.dmap__empty-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 50px;
  height: 50px;
  margin-bottom: 9px;
  border-radius: 17px;
  background: #ffffff;
  color: var(--wg-primary);
  font-size: 24px;
  box-shadow: 0 12px 24px -14px rgba(8, 94, 86, 0.45);
}

.dmap__empty-title {
  color: var(--wg-ink);
  font-size: 14px;
  font-weight: 750;
  line-height: 1.4;
}

.dmap__empty-desc {
  max-width: 240px;
  margin-top: 4px;
  color: var(--wg-muted);
  font-size: 11.5px;
  line-height: 1.6;
}

.dmap__legend {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 7px 13px;
  padding: 12px 4px 2px;
  color: var(--wg-muted);
  font-size: 11px;
  line-height: 1.3;
}

.dmap__legend-item {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  white-space: nowrap;
}

.lg-dot {
  display: inline-block;
  width: 8px;
  height: 8px;
  border-radius: 50%;
  box-shadow: 0 0 0 2px rgba(255, 255, 255, 0.9);
}

.lg-line {
  display: inline-block;
  width: 18px;
  height: 0;
  border-top: 3px solid var(--wg-primary);
  border-radius: 3px;
}

.lg-line--dashed {
  border-top-style: dotted;
  opacity: 0.65;
}

.lg-line--solid {
  border-top-width: 4px;
}

.lg-current {
  position: relative;
  display: inline-block;
  width: 9px;
  height: 9px;
  border-radius: 50%;
  background: #ff7a3d;
  box-shadow: 0 0 0 3px rgba(255, 122, 61, 0.2);
}
</style>
