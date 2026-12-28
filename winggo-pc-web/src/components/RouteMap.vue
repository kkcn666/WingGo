<script setup lang="ts">
/**
 * 校园低空配送模拟地图（原生 SVG · 教学示意，不接任何地图 SDK / Key）
 * - 坐标：后端归一化 0–1000，直接映射到 1000×1000 画布；viewBox 留出标签安全边距
 * - 展示：校园示意底图 / 机巢 / 取餐点 / 收货点 / 完整 16 点航线 / 已走路迹 / 无人机当前位置
 * - 待派订单：支持候选机巢 → 取餐点 → 收货点的示意预览
 * - 自适应：SVG viewBox + 百分比容器，宽度变化自动缩放，不依赖 window resize 计算
 */
import { computed, ref } from 'vue'
import type { NestVO, OrderDetailVO, TrackingVO } from '@/api/types'
import { clampCoord } from '@/utils/format'

interface Point {
  x: number
  y: number
}

const props = withDefaults(
  defineProps<{
    campus?: boolean
    simplified?: boolean
    detail?: OrderDetailVO | null
    tracking?: TrackingVO | null
    nests?: NestVO[]
    /** 候选机巢高亮（待派订单选中候选无人机时） */
    highlightNestId?: number | null
    /** 可选固定高度（追踪抽屉等场景）；不传则按 1190:1060 比例自适应 */
    height?: string
  }>(),
  { detail: null, tracking: null, nests: () => [], highlightNestId: null, height: '' },
)

// 南岸校区中心（高德 GCJ-02），Web Mercator 像素映射到现有航线画布。
// 订单与机巢仍使用教学坐标，不作为校内真实定位。
const mapFailed = ref(false)
const campusTiles = computed(() => {
  const zoom = 17
  const world = 256 * 2 ** zoom
  const lat = 29.5316 * Math.PI / 180
  const scale = 1190 / 960
  const left = world * (106.6082 + 180) / 360 - 595 / scale
  const top = world * (1 - Math.asinh(Math.tan(lat)) / Math.PI) / 2 - 532 / scale
  const tiles = []
  for (let x = Math.floor(left / 256); x * 256 < left + 1190 / scale; x++) {
    for (let y = Math.floor(top / 256); y * 256 < top + 1064 / scale; y++) {
      tiles.push({
        x: (x * 256 - left) * scale - 95,
        y: (y * 256 - top) * scale - 32,
        size: 256 * scale + 0.8,
        url: `https://webrd01.is.autonavi.com/appmaptile?lang=zh_cn&size=1&scale=1&style=7&x=${x}&y=${y}&z=${zoom}`,
      })
    }
  }
  return tiles
})

const GRID = [100, 200, 300, 400, 500, 600, 700, 800, 900]
const TREES: Array<[number, number, number]> = [
  [58, 205, 7],
  [92, 228, 5],
  [128, 208, 6],
  [196, 92, 5],
  [72, 236, 4],
  [700, 800, 8],
  [726, 824, 6],
  [680, 842, 5],
  [842, 750, 7],
  [876, 782, 5],
  [820, 838, 5],
  [930, 162, 7],
  [962, 186, 5],
  [884, 186, 5],
  [84, 880, 6],
  [60, 926, 5],
  [222, 930, 6],
  [258, 902, 4],
  [118, 332, 5],
  [86, 356, 4],
]

function validPoint(x: unknown, y: unknown): Point | null {
  if (typeof x !== 'number' || typeof y !== 'number') return null
  if (!Number.isFinite(x) || !Number.isFinite(y)) return null
  return { x: clampCoord(x), y: clampCoord(y) }
}

function asPoint(x: unknown, y: unknown): Point | null {
  return validPoint(x, y)
}

const validNests = computed(() =>
  props.nests
    .filter((nest) => Number.isFinite(nest.x) && Number.isFinite(nest.y))
    .map((nest) => ({ ...nest, x: clampCoord(nest.x), y: clampCoord(nest.y) })),
)

const pickupPoint = computed<Point | null>(() => asPoint(props.detail?.pickupX, props.detail?.pickupY))
const receiverPoint = computed<Point | null>(() => asPoint(props.detail?.receiverX, props.detail?.receiverY))

const candidateNest = computed(() => {
  if (props.highlightNestId === null || props.highlightNestId === undefined) return null
  return validNests.value.find((nest) => nest.id === props.highlightNestId) ?? null
})

const routePoints = computed<Point[]>(() => {
  const raw = props.tracking?.route ?? []
  const points: Point[] = []
  for (const item of raw) {
    const point = asPoint(item.x, item.y)
    if (point) points.push(point)
  }
  return points
})

const traveledPoints = computed<Point[]>(() => {
  const raw = props.tracking?.traveled ?? []
  return raw
    .filter((item) => Number.isFinite(item.x) && Number.isFinite(item.y) && Number.isFinite(item.seq))
    .slice()
    .sort((a, b) => a.seq - b.seq)
    .map((item) => ({ x: clampCoord(item.x), y: clampCoord(item.y) }))
})

const currentPoint = computed<Point | null>(() => {
  const live = props.tracking?.currentPosition
  const point = live ? asPoint(live.x, live.y) : null
  if (point) return point
  const last = traveledPoints.value[traveledPoints.value.length - 1]
  return last || null
})

const routePolyline = computed(() => routePoints.value.map((p) => `${p.x},${p.y}`).join(' '))
const traveledPolyline = computed(() => traveledPoints.value.map((p) => `${p.x},${p.y}`).join(' '))
const hasRoute = computed(() => routePoints.value.length > 0)

const orderStatus = computed(() => props.tracking?.orderStatus || props.detail?.status || '')
const isTerminal = computed(() => ['COMPLETED', 'CANCELLED', 'EXCEPTION'].includes(orderStatus.value))
const isLive = computed(() => hasRoute.value && !isTerminal.value)

const progress = computed(() => {
  const value = Number(props.tracking?.progressPercent ?? 0)
  if (!Number.isFinite(value)) return 0
  return Math.max(0, Math.min(100, Math.round(value)))
})
const showProgress = computed(() => hasRoute.value && !!props.tracking)

const caption = computed(() => {
  if (!props.detail) return '等待选择订单'
  if (hasRoute.value) {
    if (isTerminal.value) return orderStatus.value === 'EXCEPTION' ? '模拟航线 · 异常留痕' : '模拟航线 · 已结束'
    return '模拟航线 · 实时追踪'
  }
  if (props.detail.status === 'READY') return '待派单 · 尚未生成航线'
  if (props.detail.status === 'EXCEPTION') return '异常订单 · 无活跃航线'
  if (props.detail.status === 'CANCELLED') return '已取消 · 未生成航线'
  return '订单点位示意'
})

const pickupName = computed(() => props.detail?.pickupName || props.detail?.merchantName || '取餐点')
const receiverName = computed(() => props.detail?.receiverName || '收货点')
const pickupTitle = computed(() => [props.detail?.pickupName, props.detail?.pickupAddress].filter(Boolean).join(' · ') || '取餐点')
const receiverTitle = computed(
  () => [props.detail?.receiverName, props.detail?.receiverAddress, props.detail?.receiverPhone].filter(Boolean).join(' · ') || '收货点',
)

const droneCode = computed(() => props.tracking?.drone?.code || props.detail?.drone?.code || '')
const battery = computed<number | null>(() => {
  const value = props.tracking?.drone?.batteryPercent ?? props.detail?.drone?.batteryPercent
  return typeof value === 'number' && Number.isFinite(value) ? value : null
})
const hasDrone = computed(() => !!currentPoint.value && !!droneCode.value)
const droneChipText = computed(() => {
  const code = droneCode.value || '无人机'
  return battery.value === null ? code : `${code} · ${Math.round(battery.value)}%`
})
const droneChipWidth = computed(() => Math.max(112, Math.round(droneChipText.value.length * 9.6 + 36)))
const droneChipAbove = computed(() => (currentPoint.value ? currentPoint.value.y >= 100 : true))
// 无人机停在取餐点 / 收货点时，把编号电量浮签再抬高，避免压住点位名称
const droneChipY = computed(() => {
  const point = currentPoint.value
  if (!point) return -62
  if (!droneChipAbove.value) return 31
  const near = (marker: Point | null): boolean =>
    !!marker && Math.abs(point.x - marker.x) < 42 && Math.abs(point.y - marker.y) < 42
  return near(pickupPoint.value) || near(receiverPoint.value) ? -104 : -62
})

function labelY(point: Point, aboveOffset = 45, belowOffset = 52): number {
  return point.y < 104 ? point.y + belowOffset : point.y - aboveOffset
}
function subLabelY(point: Point, aboveOffset = 26, belowOffset = 72): number {
  return point.y < 104 ? point.y + belowOffset : point.y - aboveOffset
}

const pickupNameY = computed(() => (pickupPoint.value ? labelY(pickupPoint.value) : 0))
const pickupSubY = computed(() => (pickupPoint.value ? subLabelY(pickupPoint.value) : 0))
const receiverNameY = computed(() => (receiverPoint.value ? labelY(receiverPoint.value) : 0))
const receiverSubY = computed(() => (receiverPoint.value ? subLabelY(receiverPoint.value) : 0))
</script>

<template>
  <div class="route-map" :class="{ 'is-simple': simplified, 'has-fixed-height': !!height }" :style="height ? { height } : undefined">
    <svg
      class="rm-svg"
      viewBox="-95 -32 1190 1064"
      preserveAspectRatio="xMidYMid meet"
      role="img"
      aria-label="校园低空配送模拟地图：展示机巢、取餐点、收货点、模拟航线与无人机位置，教学示意不代表真实地理信息"
    >
      <title>校园配送模拟航线</title>
      <defs>
        <linearGradient id="rm-bg" x1="0" y1="0" x2="1" y2="1">
          <stop offset="0" stop-color="#f7fbfd" />
          <stop offset="0.55" stop-color="#eff7fb" />
          <stop offset="1" stop-color="#eaf5f8" />
        </linearGradient>
        <linearGradient id="rm-route" x1="0" y1="0" x2="1" y2="1">
          <stop offset="0" stop-color="#0d9488" />
          <stop offset="1" stop-color="#0ea5e9" />
        </linearGradient>
        <radialGradient id="rm-lawn" cx="45%" cy="35%" r="70%">
          <stop offset="0" stop-color="#eaf8f1" />
          <stop offset="1" stop-color="#dff2e8" />
        </radialGradient>
        <filter id="rm-shadow" x="-50%" y="-50%" width="200%" height="200%">
          <feDropShadow dx="0" dy="4" stdDeviation="4" flood-color="#0a2a44" flood-opacity="0.26" />
        </filter>
        <filter id="rm-route-glow" x="-20%" y="-20%" width="140%" height="140%">
          <feGaussianBlur stdDeviation="6" />
        </filter>
        <pattern id="rm-dots" width="28" height="28" patternUnits="userSpaceOnUse">
          <circle cx="2" cy="2" r="1.1" fill="#a9c6d8" opacity="0.45" />
        </pattern>
      </defs>

      <g v-if="campus && !mapFailed" class="campus-tiles">
        <image v-for="tile in campusTiles" :key="tile.url" :href="tile.url"
          :x="tile.x" :y="tile.y" :width="tile.size" :height="tile.size"
          preserveAspectRatio="none" @error="mapFailed = true" />
      </g>
      <g v-else>
      <rect x="-95" y="-32" width="1190" height="1064" fill="url(#rm-bg)" />
      <rect v-if="!simplified" x="-95" y="-32" width="1190" height="1064" fill="url(#rm-dots)" opacity="0.5" />

      <!-- 坐标参考网格（0–1000） -->
      <g v-if="!simplified" stroke="#c8dce9" stroke-width="1" opacity="0.55">
        <line v-for="v in GRID" :key="`gx-${v}`" :x1="v" y1="0" :x2="v" y2="1000" />
        <line v-for="v in GRID" :key="`gy-${v}`" x1="0" :y1="v" x2="1000" :y2="v" />
      </g>
      <rect x="0" y="0" width="1000" height="1000" fill="none" stroke="#bfd6e4" stroke-width="1.4" stroke-dasharray="2 8" opacity="0.8" />

      <!-- 道路骨架（示意） -->
      <g fill="none" stroke-linecap="round">
        <path d="M-95 490H1095" stroke="#e4edf4" stroke-width="48" />
        <path d="M-95 490H1095" stroke="#ffffff" stroke-width="2" stroke-dasharray="10 14" opacity="0.9" />
        <path d="M470 -32V1032" stroke="#e4edf4" stroke-width="44" />
        <path d="M470 -32V1032" stroke="#ffffff" stroke-width="2" stroke-dasharray="10 14" opacity="0.9" />
        <path d="M-95 860H1095" stroke="#e4edf4" stroke-width="40" />
        <path d="M-95 860H1095" stroke="#ffffff" stroke-width="2" stroke-dasharray="10 14" opacity="0.9" />
      </g>

      <!-- 绿地 / 湖面 -->
      <g>
        <ellipse cx="150" cy="150" rx="122" ry="84" fill="url(#rm-lawn)" />
        <ellipse cx="150" cy="150" rx="122" ry="84" fill="none" stroke="#c6e4d5" stroke-width="1.5" />
        <ellipse cx="836" cy="766" rx="122" ry="88" fill="url(#rm-lawn)" />
        <ellipse cx="836" cy="766" rx="122" ry="88" fill="none" stroke="#c6e4d5" stroke-width="1.5" />
        <ellipse cx="910" cy="130" rx="94" ry="62" fill="#e6f5ec" />
        <ellipse cx="132" cy="954" rx="140" ry="82" fill="#e0f2ec" />
        <ellipse cx="128" cy="964" rx="86" ry="40" fill="#cfeaf6" stroke="#b3dced" stroke-width="1.5" />
        <text x="128" y="969" text-anchor="middle" class="rm-water-label">镜 湖</text>
      </g>

      <!-- 校园建筑（示意底图，非真实地理信息） -->
      <g>
        <rect x="72" y="78" width="150" height="94" rx="16" class="rm-building" />
        <text x="147" y="131" text-anchor="middle" class="rm-building-label">博学楼</text>

        <rect x="596" y="64" width="176" height="116" rx="18" class="rm-building" />
        <text x="684" y="129" text-anchor="middle" class="rm-building-label">图书馆</text>

        <rect x="212" y="372" width="170" height="112" rx="18" class="rm-building" />
        <text x="330" y="466" text-anchor="middle" class="rm-building-label">东区食堂</text>

        <rect x="566" y="660" width="160" height="110" rx="18" class="rm-building" />
        <text x="646" y="753" text-anchor="middle" class="rm-building-label">西区生活广场</text>

        <rect x="650" y="530" width="140" height="124" rx="18" class="rm-building" />
        <text x="666" y="552" class="rm-building-label rm-building-label--start">学生公寓</text>

        <rect x="242" y="700" width="164" height="104" rx="18" class="rm-building" />
        <text x="324" y="792" text-anchor="middle" class="rm-building-label">西区教学楼</text>

        <rect x="800" y="818" width="150" height="108" rx="18" class="rm-building" />
        <text x="875" y="913" text-anchor="middle" class="rm-building-label">实验楼</text>

        <rect x="482" y="806" width="158" height="98" rx="20" class="rm-building" />
        <text x="561" y="862" text-anchor="middle" class="rm-building-label">体育馆</text>

        <ellipse cx="535" cy="342" rx="50" ry="34" fill="#edf5f9" stroke="#d2e2ed" stroke-width="1.4" stroke-dasharray="3 6" />
        <text x="535" y="346" text-anchor="middle" class="rm-plaza-label">南广场</text>
      </g>

      <!-- 树木点缀 -->
      <g>
        <circle v-for="([tx, ty, tr], index) in TREES" :key="`tree-${index}`" :cx="tx" :cy="ty" :r="tr" class="rm-tree" />
      </g>

      <!-- 指北针（右侧留白区） -->
      <g v-if="!simplified" transform="translate(1040 66)" aria-hidden="true">
        <circle r="27" fill="#ffffff" fill-opacity="0.86" stroke="#cfe0ec" stroke-width="1.6" />
        <path d="M0-17 8 7 0 2-8 7Z" fill="#0d9488" />
        <text x="0" y="19" text-anchor="middle" class="rm-compass-label">N</text>
      </g>

      </g>
      <!-- ================= 动态数据层 ================= -->

      <!-- 待派候选项：候选机巢 → 取餐点 / 取餐点 → 收货点 的示意连线 -->
      <g v-if="!hasRoute" fill="none" stroke-linecap="round">
        <line
          v-if="candidateNest && pickupPoint"
          :x1="candidateNest.x"
          :y1="candidateNest.y"
          :x2="pickupPoint.x"
          :y2="pickupPoint.y"
          class="rm-candidate-line"
        />
        <line
          v-if="pickupPoint && receiverPoint"
          :x1="pickupPoint.x"
          :y1="pickupPoint.y"
          :x2="receiverPoint.x"
          :y2="receiverPoint.y"
          class="rm-preview-line"
        />
      </g>

      <!-- 完整航线（未来段，虚线） + 已走路迹（实线发光线） -->
      <g v-if="hasRoute" fill="none" stroke-linecap="round" stroke-linejoin="round">
        <polyline :points="routePolyline" class="rm-route-future" />
        <polyline v-if="traveledPolyline" :points="traveledPolyline" class="rm-route-glow" filter="url(#rm-route-glow)" />
        <polyline v-if="traveledPolyline" :points="traveledPolyline" class="rm-route-traveled" />
      </g>

      <!-- 完整航线节点 -->
      <g v-if="hasRoute">
        <circle v-for="(point, index) in routePoints" :key="`route-node-${index}`" :cx="point.x" :cy="point.y" r="5" class="rm-route-node" />
        <circle v-for="(point, index) in traveledPoints" :key="`traveled-node-${index}`" :cx="point.x" :cy="point.y" r="4.2" class="rm-traveled-node" />
      </g>

      <!-- 取餐点 -->
      <g v-if="pickupPoint" class="rm-marker rm-marker--pickup" :transform="`translate(${pickupPoint.x} ${pickupPoint.y})`">
        <title>{{ pickupTitle }}</title>
        <circle r="33" fill="#f59e0b" opacity="0.12" />
        <circle r="22" fill="#ffffff" stroke="#f59e0b" stroke-width="3.2" filter="url(#rm-shadow)" />
        <g transform="scale(1.24)">
          <path d="M-6.4-1h12.8l-1.4 8.4a2 2 0 0 1-2 1.6h-6a2 2 0 0 1-2-1.6Z" fill="#f59e0b" />
          <path d="M-3.4-1v-2.2a3.4 3.4 0 0 1 6.8 0V-1" fill="none" stroke="#f59e0b" stroke-width="1.8" stroke-linecap="round" />
        </g>
      </g>
      <g v-if="pickupPoint" class="rm-label-group" :transform="`translate(${pickupPoint.x} 0)`">
        <text :y="pickupNameY" text-anchor="middle" class="rm-label rm-label--main">{{ simplified ? "取餐" : pickupName }}</text>
        <text :y="pickupSubY" text-anchor="middle" class="rm-label rm-label--sub">取餐点</text>
      </g>

      <!-- 收货点 -->
      <g v-if="receiverPoint" class="rm-marker rm-marker--receiver" :transform="`translate(${receiverPoint.x} ${receiverPoint.y})`">
        <title>{{ receiverTitle }}</title>
        <circle r="33" fill="#0ea5e9" opacity="0.12" />
        <circle r="22" fill="#ffffff" stroke="#0ea5e9" stroke-width="3.2" filter="url(#rm-shadow)" />
        <g transform="scale(1.24)">
          <path d="M-7.2 0 0-6.6 7.2 0" fill="none" stroke="#0284c7" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" />
          <path d="M-4.8-1v7.8h9.6V-1" fill="none" stroke="#0284c7" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" />
          <path d="M-1.3 6.8V2.6h2.6v4.2" fill="none" stroke="#0284c7" stroke-width="1.5" stroke-linecap="round" />
        </g>
      </g>
      <g v-if="receiverPoint" class="rm-label-group" :transform="`translate(${receiverPoint.x} 0)`">
        <text :y="receiverNameY" text-anchor="middle" class="rm-label rm-label--main">{{ simplified ? "送达" : receiverName }}</text>
        <text :y="receiverSubY" text-anchor="middle" class="rm-label rm-label--sub">收货点</text>
      </g>

      <!-- 机巢 -->
      <g v-for="nest in (simplified ? (candidateNest ? [candidateNest] : []) : validNests)" :key="`nest-${nest.id}`" :transform="`translate(${nest.x} ${nest.y})`">
        <g v-if="highlightNestId === nest.id" class="rm-nest-candidate">
          <circle r="43" class="rm-nest-ping" />
          <circle r="34" fill="none" stroke="#0d9488" stroke-width="2.4" stroke-dasharray="5 6" class="rm-nest-ring" />
        </g>
        <g class="rm-nest" :class="{ 'is-disabled': nest.status !== 'ENABLED' }">
          <title>{{ nest.name }} · {{ nest.status === 'ENABLED' ? '启用中' : '已停用' }} · 无人机 {{ nest.availableDroneCount }}/{{ nest.droneCount }} 待命</title>
          <circle r="23" fill="#ffffff" :stroke="nest.status === 'ENABLED' ? '#0d9488' : '#94a3b8'" stroke-width="3.2" :stroke-dasharray="nest.status === 'ENABLED' ? undefined : '5 5'" filter="url(#rm-shadow)" />
          <g transform="scale(1.24)">
            <rect x="-8" y="-8" width="16" height="16" rx="4.5" :fill="nest.status === 'ENABLED' ? '#e3f8f5' : '#f1f5f9'" />
            <path d="M-3.8-4.6v9.2M3.8-4.6v9.2M-3.8 0h7.6" :stroke="nest.status === 'ENABLED' ? '#0d9488' : '#94a3b8'" stroke-width="2" stroke-linecap="round" fill="none" />
          </g>
        </g>
        <text y="47" text-anchor="middle" class="rm-label rm-label--nest" :class="{ 'is-disabled': nest.status !== 'ENABLED' }">{{ nest.name }}</text>
        <text y="67" text-anchor="middle" class="rm-label rm-label--sub">{{ nest.code }}</text>
        <text v-if="highlightNestId === nest.id" y="-40" text-anchor="middle" class="rm-label rm-label--candidate">候选机巢</text>
      </g>

      <!-- 无人机当前位置（脉冲环 + 机身 + 编号电量浮签） -->
      <g v-if="hasDrone && currentPoint" :transform="`translate(${currentPoint.x} ${currentPoint.y})`" class="rm-drone-group">
        <title>{{ droneChipText }} · 当前模拟位置</title>
        <circle r="29" class="rm-drone-ping" />
        <circle r="28" fill="none" stroke="#0d9488" stroke-width="1.8" stroke-dasharray="4 7" class="rm-drone-orbit" />
        <circle r="22" fill="#ffffff" stroke="#0d9488" stroke-width="3.4" filter="url(#rm-shadow)" />
        <g transform="scale(1.24)">
          <g stroke="#0d9488" stroke-width="1.9" stroke-linecap="round" fill="none">
            <path d="M-7.2-7.2 7.2 7.2M7.2-7.2-7.2 7.2" />
          </g>
          <circle cx="-8.6" cy="-8.6" r="3.1" fill="#0d9488" />
          <circle cx="8.6" cy="-8.6" r="3.1" fill="#0d9488" />
          <circle cx="-8.6" cy="8.6" r="3.1" fill="#0d9488" />
          <circle cx="8.6" cy="8.6" r="3.1" fill="#0d9488" />
          <rect x="-3.8" y="-3.8" width="7.6" height="7.6" rx="2.2" fill="#0d9488" />
        </g>
        <g :transform="`translate(${-droneChipWidth / 2} ${droneChipY})`">
          <rect :width="droneChipWidth" height="33" rx="16.5" fill="#0b223c" fill-opacity="0.94" />
          <circle cx="16" cy="16.5" r="4.2" fill="#5eead4" />
          <text x="27" y="22.6" class="rm-drone-chip-text">{{ droneChipText }}</text>
        </g>
      </g>

      <!-- 坐标说明角标（SVG 内，保证随缩放） -->
      <g transform="translate(1040 990)" aria-hidden="true">
        <text text-anchor="middle" class="rm-svg-note">SIM</text>
        <text y="14" text-anchor="middle" class="rm-svg-note">v1.1</text>
      </g>
    </svg>

    <!-- 浮层：当前视图说明 -->
    <div v-if="!simplified || detail" class="rm-overlay rm-tl">
      <span class="rm-chip">
        <span class="rm-chip-dot" :class="{ 'is-live': isLive }"></span>
        {{ caption }}
      </span>
    </div>
    <div v-if="showProgress" class="rm-overlay rm-tr">
      <span class="rm-chip rm-chip--progress">航迹 {{ progress }}<i>%</i></span>
    </div>

    <!-- 浮层：图例 -->
    <div v-if="!simplified" class="rm-overlay rm-legend" aria-hidden="true">
      <span class="rm-lg"><i class="rm-lg-line is-future"></i>可飞航线</span>
      <span class="rm-lg"><i class="rm-lg-line is-traveled"></i>已走路迹</span>
      <span class="rm-lg"><i class="rm-lg-dot is-nest"></i>机巢</span>
      <span class="rm-lg"><i class="rm-lg-dot is-pickup"></i>取餐点</span>
      <span class="rm-lg"><i class="rm-lg-dot is-receiver"></i>收货点</span>
      <span class="rm-lg"><i class="rm-lg-drone"></i>无人机</span>
    </div>
    <div v-if="campus" class="campus-credit">
      <button v-if="mapFailed" type="button" @click="mapFailed = false">示意图 · 重试加载地图</button>
      <a v-else href="https://uri.amap.com/marker?position=106.6082,29.5316&name=重庆邮电大学" target="_blank" rel="noopener">© 高德地图</a>
      · 点位与航线为模拟数据
    </div>
    <div v-else-if="!simplified" class="rm-overlay rm-br">坐标 0–1000 · 校园示意底图 · 非真实地理信息</div>

    <!-- 空态：尚未选择订单 -->
    <div v-if="!detail" class="rm-empty">
      <span class="rm-empty-icon" aria-hidden="true">
        <svg viewBox="0 0 64 64" fill="none">
          <circle cx="32" cy="32" r="27" fill="#ffffff" stroke="#bfe6e2" stroke-dasharray="3 6" />
          <path d="M33 17 18 24l8 3.6 3.4 8L33 17Z" fill="#0d9488" />
          <path d="M33 17 26 27.6l3.4 8L33 17Z" fill="#0b7a71" opacity=".4" />
        </svg>
      </span>
      <span class="rm-empty-title">选择一笔订单，查看模拟航线</span>
      <span v-if="!simplified" class="rm-empty-desc">从左侧调度队列中选择订单；派单后将展示 16 点航线、已走路迹与无人机实时位置。</span>
    </div>
  </div>
</template>

<style scoped>
.route-map {
  container-type: inline-size;
  position: relative;
  width: 100%;
  aspect-ratio: 1190 / 1064;
  overflow: hidden;
  border-radius: 16px;
  background: linear-gradient(150deg, #f3f9fc 0%, #e9f4f9 100%);
  isolation: isolate;
}
.route-map.has-fixed-height {
  aspect-ratio: auto;
}
.rm-svg {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  display: block;
}

/* 底图元素 */
.rm-building {
  fill: #e2ecf4;
  stroke: #d2e0ec;
  stroke-width: 1.3;
}
.rm-building-label {
  font-family: var(--wg-font);
  font-size: 25px;
  font-weight: 600;
  letter-spacing: 0.08em;
  fill: #516c84;
}
.rm-building-label--start {
  text-anchor: start;
  font-size: 23px;
}
.rm-water-label {
  font-family: var(--wg-font);
  font-size: 18px;
  font-weight: 600;
  letter-spacing: 0.2em;
  fill: #306c85;
}
.rm-plaza-label {
  font-family: var(--wg-font);
  font-size: 16px;
  font-weight: 600;
  letter-spacing: 0.12em;
  fill: #526f88;
}
.rm-tree {
  fill: #b9e1cd;
  stroke: #a4d5bd;
  stroke-width: 1;
  opacity: 0.9;
}
.rm-compass-label {
  font-family: var(--wg-font);
  font-size: 13px;
  font-weight: 700;
  letter-spacing: 0.08em;
  fill: #64748b;
}
.rm-svg-note {
  font-family: var(--wg-font-mono);
  font-size: 12px;
  letter-spacing: 0.12em;
  fill: #9eb6c8;
}

/* 航线 */
.rm-route-future {
  stroke: #8bb8d3;
  stroke-width: 6.5;
  stroke-dasharray: 12 12;
  opacity: 0.95;
  animation: rm-dash 2.4s linear infinite;
}
.rm-route-glow {
  stroke: #2dd4bf;
  stroke-width: 19;
  opacity: 0.34;
}
.rm-route-traveled {
  stroke: url(#rm-route);
  stroke-width: 9.4;
}
.rm-route-node {
  fill: #ffffff;
  stroke: #7fb4d0;
  stroke-width: 2.2;
}
.rm-traveled-node {
  fill: #0d9488;
  stroke: #ffffff;
  stroke-width: 1.8;
  opacity: 0.85;
}
.rm-preview-line {
  stroke: #82aecb;
  stroke-width: 4.6;
  stroke-dasharray: 6 12;
  opacity: 0.8;
}
.rm-candidate-line {
  stroke: #0d9488;
  stroke-width: 4.8;
  stroke-dasharray: 11 9;
  opacity: 0.85;
  animation: rm-dash 1.8s linear infinite;
}

@keyframes rm-dash {
  to {
    stroke-dashoffset: -38;
  }
}

/* 标记点 */
.rm-label {
  font-family: var(--wg-font);
  paint-order: stroke;
  stroke: rgba(247, 251, 253, 0.96);
  stroke-linejoin: round;
  pointer-events: none;
  user-select: none;
}
.rm-label--main {
  font-size: 27px;
  font-weight: 700;
  fill: #16324c;
  stroke-width: 7px;
  letter-spacing: 0.01em;
}
.rm-label--sub {
  font-size: 18px;
  font-weight: 600;
  fill: #4d6982;
  stroke-width: 5.5px;
  letter-spacing: 0.06em;
}
.rm-label--nest {
  font-size: 23px;
  font-weight: 700;
  fill: #14505e;
  stroke-width: 6.5px;
}
.rm-label--nest.is-disabled {
  fill: #7e93a6;
}
.rm-label--candidate {
  font-size: 17px;
  font-weight: 700;
  fill: #0b7a71;
  stroke-width: 6px;
  letter-spacing: 0.04em;
}
.rm-nest {
  cursor: default;
}
.rm-nest-ping {
  fill: none;
  stroke: #14b8a6;
  stroke-width: 2;
  transform-box: fill-box;
  transform-origin: center;
  animation: rm-ping 2s ease-out infinite;
}
.rm-nest-ring {
  animation: wg-spin 14s linear infinite;
  transform-box: fill-box;
  transform-origin: center;
}
@keyframes rm-ping {
  0% {
    transform: scale(0.7);
    opacity: 0.75;
  }
  100% {
    transform: scale(1.45);
    opacity: 0;
  }
}
.rm-drone-ping {
  fill: rgba(45, 212, 191, 0.16);
  stroke: rgba(20, 184, 166, 0.38);
  stroke-width: 1.4;
  transform-box: fill-box;
  transform-origin: center;
  animation: rm-ping 2.2s ease-out infinite;
}
.rm-drone-orbit {
  transform-box: fill-box;
  transform-origin: center;
  animation: wg-spin 10s linear infinite;
}
.rm-drone-chip-text {
  font-family: var(--wg-font);
  font-size: 18px;
  font-weight: 650;
  fill: #f0fbff;
  letter-spacing: 0.01em;
}

/* 浮层 */
.rm-overlay {
  position: absolute;
  z-index: 2;
  pointer-events: none;
}
.rm-tl {
  left: 12px;
  top: 12px;
}
.rm-tr {
  right: 12px;
  top: 12px;
}
.rm-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 5px 11px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.88);
  border: 1px solid rgba(204, 223, 235, 0.9);
  box-shadow: 0 8px 20px -14px rgba(8, 28, 52, 0.45);
  backdrop-filter: blur(8px);
  font-size: 12px;
  font-weight: 650;
  color: #28465f;
  letter-spacing: 0.01em;
  white-space: nowrap;
}
.rm-chip-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #94a3b8;
}
.rm-chip-dot.is-live {
  background: #14b8a6;
  box-shadow: 0 0 0 3px rgba(20, 184, 166, 0.16);
  animation: wg-pulse 1.8s ease-in-out infinite;
}
.rm-chip--progress {
  background: rgba(10, 33, 59, 0.88);
  border-color: rgba(94, 234, 212, 0.24);
  color: #e6fffb;
  font-variant-numeric: tabular-nums;
}
.rm-chip--progress i {
  font-style: normal;
  font-size: 11px;
  opacity: 0.65;
  margin-left: -3px;
}
.rm-legend {
  left: 12px;
  bottom: 12px;
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 10px;
  max-width: calc(100% - 294px);
  padding: 6px 10px;
  border-radius: 11px;
  background: rgba(255, 255, 255, 0.9);
  border: 1px solid rgba(204, 223, 235, 0.9);
  box-shadow: 0 8px 20px -14px rgba(8, 28, 52, 0.45);
  backdrop-filter: blur(8px);
  font-size: 12px;
  font-weight: 600;
  color: #4d667e;
}
.rm-lg {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  white-space: nowrap;
}
.rm-lg-line {
  width: 18px;
  height: 0;
  border-top: 2.5px solid #8bb8d3;
  border-radius: 2px;
}
.rm-lg-line.is-future {
  border-top-style: dashed;
}
.rm-lg-line.is-traveled {
  border-top: 3px solid #0d9488;
}
.rm-lg-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  border: 2px solid #fff;
  box-shadow: 0 0 0 1px #b9cfde;
}
.rm-lg-dot.is-nest {
  background: #0d9488;
}
.rm-lg-dot.is-pickup {
  background: #f59e0b;
}
.rm-lg-dot.is-receiver {
  background: #0ea5e9;
}
.rm-lg-drone {
  position: relative;
  width: 9px;
  height: 9px;
  border-radius: 50%;
  background: #0d9488;
  box-shadow: 0 0 0 2px rgba(20, 184, 166, 0.22);
}
.rm-br {
  right: 12px;
  bottom: 14px;
  font-size: 11px;
  letter-spacing: 0.03em;
  color: #4d677e;
  background: rgba(247, 251, 253, 0.72);
  padding: 3px 7px;
  border-radius: 6px;
}
.rm-empty {
  position: absolute;
  z-index: 3;
  left: 50%;
  top: 50%;
  transform: translate(-50%, -50%);
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  gap: 5px;
  padding: 18px 22px 16px;
  width: min(78%, 330px);
  border-radius: 18px;
  background: rgba(255, 255, 255, 0.88);
  border: 1px solid rgba(203, 224, 236, 0.9);
  box-shadow: 0 24px 54px -30px rgba(8, 28, 52, 0.5);
  backdrop-filter: blur(10px);
}
.rm-empty-icon {
  width: 54px;
  height: 54px;
  margin-bottom: 2px;
}
.rm-empty-icon svg {
  width: 100%;
  height: 100%;
  display: block;
}
.rm-empty-title {
  font-size: 13.5px;
  font-weight: 700;
  color: #1c3a55;
}
.rm-empty-desc {
  font-size: 12px;
  line-height: 1.65;
  color: #667e95;
}

@container (max-width: 640px) {
  .rm-br {
    display: none;
  }
  .rm-legend {
    max-width: calc(100% - 24px);
  }
}
@media (max-width: 767px) {
  .rm-legend {
    max-width: calc(100% - 24px);
    bottom: 8px;
    left: 8px;
    right: 8px;
    gap: 3px 8px;
    padding: 5px 8px;
    font-size: 11px;
  }
  .rm-br {
    display: none;
  }
  .rm-tl {
    left: 8px;
    top: 8px;
  }
  .rm-tr {
    right: 8px;
    top: 8px;
  }
  .rm-chip {
    padding: 4px 9px;
    font-size: 12px;
  }
  .rm-empty {
    width: 86%;
    padding: 14px 14px 12px;
  }
}

/* 调度地图默认突出订单航线，追踪抽屉仍展示完整图层。 */
.is-simple :is(.rm-tree, .rm-building-label, .rm-water-label, .rm-plaza-label,
  .rm-svg-note, .rm-route-node, .rm-traveled-node, .rm-route-glow,
  .rm-drone-orbit, .rm-drone-ping, .rm-nest-ping, .rm-label--nest,
  .rm-label--sub) {
  display: none;
}
.is-simple .rm-building { opacity: .48; }
.is-simple .rm-label--main { font-size: 32px; stroke-width: 9px; }
.is-simple .rm-route-traveled { stroke-width: 9px; }
.campus-tiles { opacity: .88; }
.campus-credit {
  position: absolute;
  bottom: 0;
  right: 0;
  z-index: 5;
  padding: 2px 6px;
  background: #fffffff2;
  color: #334155;
  font-size: 11px;
}
.campus-credit :is(a, button) { color: #075985; cursor: pointer; }
.route-map:has(.campus-credit) .rm-legend { bottom: 26px; }
</style>
