<script setup lang="ts">
/**
 * 管理员 · 数据看板（契约 I-01 / FR-07）
 * 全部图表来自 GET /admin/dashboard/overview 的真实聚合（无写死数字）：
 * ① 近 7 日订单趋势（柱 + 折线） ② 订单状态环形图 ③ 机队状态柱状图 ④ 机队平均电量仪表 ⑤ 商家订单 Top5 横向柱状 + 热销菜品 Top5 榜单
 * 空数据展示 0 / 空态；手动刷新；EChart 组件负责 resize + dispose。
 */
import { computed, onMounted, ref } from 'vue'
import { graphic, type EChartsOption } from 'echarts'
import { ElMessage } from 'element-plus'
import {
  CircleCheck,
  Cpu,
  DataAnalysis,
  Dish,
  Histogram,
  PieChart,
  Promotion,
  Refresh,
  Shop,
  Stopwatch,
  Tickets,
  TrendCharts,
  Wallet,
} from '@element-plus/icons-vue'
import { getDashboardOverview, getErrorMessage } from '@/api'
import type { DashboardVO, DroneStatus, OrderStatus } from '@/api/types'
import EChart from '@/components/EChart.vue'
import EmptyState from '@/components/EmptyState.vue'
import ErrorState from '@/components/ErrorState.vue'
import PageHeader from '@/components/PageHeader.vue'
import StatCard from '@/components/StatCard.vue'
import {
  DRONE_STATUS_META,
  DRONE_STATUS_ORDER,
  ORDER_STATUS_META,
} from '@/utils/constants'
import { formatDateTime, formatMoney, formatNumber, toFiniteNumber } from '@/utils/format'

const dash = ref<DashboardVO | null>(null)
const loading = ref(true)
const refreshing = ref(false)
const error = ref('')

const STATUS_COLORS: Record<string, string> = {
  WAIT_ACCEPT: '#f59e0b',
  ACCEPTED: '#38bdf8',
  READY: '#14b8a6',
  ASSIGNED: '#6366f1',
  DELIVERING: '#3b82f6',
  DELIVERED: '#06b6d4',
  COMPLETED: '#10b981',
  CANCELLED: '#94a3b8',
  EXCEPTION: '#f43f5e',
}
const DRONE_COLORS: Record<string, string> = {
  STANDBY: '#14b8a6',
  LOADING: '#f59e0b',
  DELIVERING: '#3b82f6',
  LANDING: '#8b5cf6',
  RETURNING: '#0ea5e9',
  CHARGING: '#f97316',
}
const AXIS_LABEL = { color: '#526981', fontSize: 12 }
const TOOLTIP_BASE = {
  backgroundColor: 'rgba(11, 34, 60, 0.94)',
  borderWidth: 0,
  padding: [9, 12] as [number, number],
  textStyle: { color: '#eaf5fc', fontSize: 12 },
  extraCssText: 'border-radius: 10px; box-shadow: 0 16px 40px -18px rgba(4,16,30,.55);',
}

const overview = computed(() => dash.value?.overview ?? null)
const fleetSummary = computed(() => dash.value?.fleetSummary ?? null)
const generatedAtText = computed(() => (dash.value?.generatedAt ? formatDateTime(dash.value.generatedAt, 'minute') : '—'))

/* ------------------------------ 订单状态环图 ------------------------------ */
const statusEntries = computed(() => {
  const list = dash.value?.statusDistribution ?? []
  return list
    .map((item, index) => ({
      status: item.status,
      label: (item.label || ORDER_STATUS_META[item.status as OrderStatus]?.label || item.status || `状态 ${index + 1}`).replace(/\s*·\s*/g, '·'),
      count: toFiniteNumber(item.count, 0),
      color: STATUS_COLORS[item.status] || ['#0d9488', '#0ea5e9', '#6366f1', '#f59e0b', '#f43f5e', '#8b5cf6'][index % 6],
    }))
    .filter((item) => item.count > 0)
})
const statusTotal = computed(() => statusEntries.value.reduce((sum, item) => sum + item.count, 0))

const statusOption = computed<EChartsOption | null>(() => {
  if (!dash.value || statusEntries.value.length === 0) return null
  return {
    tooltip: { ...TOOLTIP_BASE, trigger: 'item', formatter: '{b}：{c} 单（{d}%）' },
    title: {
      text: String(statusTotal.value),
      subtext: '订单总数',
      left: 'center',
      top: '36%',
      textStyle: { fontSize: 30, fontWeight: 800, color: '#10243c', fontFamily: 'Inter, "Noto Sans SC Variable", "PingFang SC", "Microsoft YaHei", sans-serif' },
      subtextStyle: { color: '#526981', fontSize: 12 },
      itemGap: 2,
    },
    series: [
      {
        name: '订单状态',
        type: 'pie',
        radius: ['60%', '82%'],
        center: ['50%', '52%'],
        avoidLabelOverlap: true,
        padAngle: 2,
        itemStyle: { borderRadius: 6, borderColor: '#fff', borderWidth: 2 },
        label: { show: false },
        labelLine: { show: false },
        emphasis: { scaleSize: 6 },
        data: statusEntries.value.map((item) => ({ name: item.label, value: item.count, itemStyle: { color: item.color } })),
      },
    ],
  }
})

/* ------------------------------ 近 7 日订单趋势 ------------------------------ */
const trendEmpty = computed(() => {
  const list = dash.value?.orderTrend ?? []
  return list.length === 0 || list.every((item) => toFiniteNumber(item.orderCount, 0) === 0 && toFiniteNumber(item.completedCount, 0) === 0)
})

const trendOption = computed<EChartsOption | null>(() => {
  if (!dash.value || trendEmpty.value) return null
  const list = dash.value.orderTrend ?? []
  return {
    tooltip: { ...TOOLTIP_BASE, trigger: 'axis', axisPointer: { type: 'shadow', shadowStyle: { color: 'rgba(13,148,136,.06)' } } },
    legend: {
      right: 4,
      top: 0,
      icon: 'roundRect',
      itemWidth: 10,
      itemHeight: 10,
      itemGap: 16,
      textStyle: { color: '#64748b', fontSize: 13 },
    },
    grid: { left: 6, right: 12, top: 38, bottom: 4, containLabel: true },
    xAxis: {
      type: 'category',
      data: list.map((item) => (item.date || '').slice(5)),
      axisTick: { show: false },
      axisLine: { lineStyle: { color: '#dbe6ef' } },
      axisLabel: { ...AXIS_LABEL, margin: 11 },
    },
    yAxis: {
      type: 'value',
      minInterval: 1,
      axisLabel: AXIS_LABEL,
      splitLine: { lineStyle: { color: '#eef3f7', type: 'dashed' } },
    },
    series: [
      {
        name: '订单数',
        type: 'bar',
        barWidth: 16,
        itemStyle: {
          borderRadius: [5, 5, 0, 0],
          color: new graphic.LinearGradient(0, 0, 0, 1, [
            { offset: 0, color: '#2dd4bf' },
            { offset: 1, color: '#0d9488' },
          ]),
        },
        emphasis: { itemStyle: { color: '#0b8f8c' } },
        data: list.map((item) => toFiniteNumber(item.orderCount, 0)),
      },
      {
        name: '完成数',
        type: 'line',
        smooth: 0.35,
        symbol: 'circle',
        symbolSize: 7,
        lineStyle: { width: 2.6, color: '#0ea5e9' },
        itemStyle: { color: '#0ea5e9', borderColor: '#ffffff', borderWidth: 1.6 },
        areaStyle: {
          color: new graphic.LinearGradient(0, 0, 0, 1, [
            { offset: 0, color: 'rgba(14,165,233,.16)' },
            { offset: 1, color: 'rgba(14,165,233,0)' },
          ]),
        },
        data: list.map((item) => toFiniteNumber(item.completedCount, 0)),
      },
    ],
  }
})

/* ------------------------------ 机队状态分布 ------------------------------ */
const fleetBars = computed(() => {
  const list = dash.value?.fleetStatusDistribution ?? []
  return DRONE_STATUS_ORDER.map((status) => ({
    status,
    label: list.find((item) => item.status === status)?.label || DRONE_STATUS_META[status as DroneStatus]?.label || status,
    count: toFiniteNumber(list.find((item) => item.status === status)?.count, 0),
    color: DRONE_COLORS[status] || '#0d9488',
  }))
})
const fleetBarEmpty = computed(() => fleetBars.value.every((item) => item.count === 0))

const fleetBarOption = computed<EChartsOption | null>(() => {
  if (!dash.value || fleetBarEmpty.value) return null
  return {
    tooltip: { ...TOOLTIP_BASE, trigger: 'axis', axisPointer: { type: 'shadow', shadowStyle: { color: 'rgba(13,148,136,.06)' } }, formatter: '{b}：{c} 架' },
    grid: { left: 6, right: 12, top: 24, bottom: 4, containLabel: true },
    xAxis: {
      type: 'category',
      data: fleetBars.value.map((item) => item.label),
      axisTick: { show: false },
      axisLine: { lineStyle: { color: '#dbe6ef' } },
      axisLabel: { ...AXIS_LABEL, interval: 0, margin: 10 },
    },
    yAxis: {
      type: 'value',
      minInterval: 1,
      axisLabel: AXIS_LABEL,
      splitLine: { lineStyle: { color: '#eef3f7', type: 'dashed' } },
    },
    series: [
      {
        name: '无人机数量',
        type: 'bar',
        barWidth: 24,
        label: { show: true, position: 'top', color: '#334a63', fontSize: 12, fontWeight: 600, formatter: '{c} 架' },
        data: fleetBars.value.map((item) => ({
          value: item.count,
          itemStyle: { color: item.color, borderRadius: [6, 6, 0, 0] },
        })),
      },
    ],
  }
})

/* ------------------------------ 机队平均电量仪表 ------------------------------ */
const batteryValue = computed(() => Math.max(0, Math.min(100, toFiniteNumber(fleetSummary.value?.averageBattery, 0))))
const gaugeEmpty = computed(() => !fleetSummary.value || toFiniteNumber(fleetSummary.value.totalDrones, 0) === 0)

const gaugeOption = computed<EChartsOption | null>(() => {
  if (!dash.value || gaugeEmpty.value) return null
  return {
    series: [
      {
        type: 'gauge',
        startAngle: 210,
        endAngle: -30,
        min: 0,
        max: 100,
        radius: '92%',
        center: ['50%', '58%'],
        progress: {
          show: true,
          width: 15,
          roundCap: true,
          itemStyle: {
            color: new graphic.LinearGradient(0, 0, 1, 0, [
              { offset: 0, color: '#f59e0b' },
              { offset: 0.55, color: '#14b8a6' },
              { offset: 1, color: '#0ea5e9' },
            ]),
          },
        },
        axisLine: { roundCap: true, lineStyle: { width: 15, color: [[1, '#e9f0f5']] } },
        pointer: { show: false },
        axisTick: { show: false },
        splitLine: { show: false },
        axisLabel: {
          distance: -38,
          color: '#94a6b8',
          fontSize: 9.5,
          formatter: (value: number) => (value % 25 === 0 ? String(value) : ''),
        },
        anchor: { show: false },
        title: { offsetCenter: [0, '40%'], color: '#72879b', fontSize: 13 },
        detail: {
          valueAnimation: true,
          offsetCenter: [0, '4%'],
          fontSize: 30,
          fontWeight: 800,
          color: '#10243c',
          formatter: (value: number) => `${Math.round(value)}%`,
        },
        data: [{ value: batteryValue.value, name: '机队平均电量' }],
      },
    ],
  }
})

/* ------------------------------ 商家订单 Top 5 ------------------------------ */
const topMerchants = computed(() => dash.value?.topMerchants ?? [])
const merchantChartEmpty = computed(() => topMerchants.value.length === 0)

const merchantOption = computed<EChartsOption | null>(() => {
  if (!dash.value || merchantChartEmpty.value) return null
  const list = topMerchants.value.slice().reverse()
  return {
    tooltip: {
      ...TOOLTIP_BASE,
      trigger: 'axis',
      axisPointer: { type: 'shadow', shadowStyle: { color: 'rgba(13,148,136,.06)' } },
      formatter: (params: unknown) => {
        const items = Array.isArray(params) ? (params as Array<{ dataIndex: number }>) : []
        const index = items[0]?.dataIndex ?? 0
        const item = list[index]
        if (!item) return ''
        return `${item.shopName}<br/>有效订单：${item.orderCount} 单<br/>有效金额：${formatMoney(item.amount)}`
      },
    },
    grid: { left: 4, right: 46, top: 8, bottom: 4, containLabel: true },
    xAxis: {
      type: 'value',
      show: false,
      max: Math.max(1, ...list.map((item) => toFiniteNumber(item.orderCount, 0))) * 1.3,
    },
    yAxis: {
      type: 'category',
      data: list.map((item) => item.shopName),
      axisTick: { show: false },
      axisLine: { show: false },
      axisLabel: { ...AXIS_LABEL, fontSize: 12, width: 120, overflow: 'truncate', color: '#425a72' },
    },
    series: [
      {
        name: '有效订单数',
        type: 'bar',
        barWidth: 15,
        showBackground: true,
        backgroundStyle: { color: '#f2f7fa', borderRadius: 99 },
        itemStyle: {
          borderRadius: 99,
          color: new graphic.LinearGradient(0, 0, 1, 0, [
            { offset: 0, color: '#0d9488' },
            { offset: 1, color: '#38bdf8' },
          ]),
        },
        label: { show: true, position: 'right', color: '#516980', fontSize: 10.5, fontWeight: 600, formatter: '{c} 单' },
        data: list.map((item) => toFiniteNumber(item.orderCount, 0)),
      },
    ],
  }
})

/* ------------------------------ 热销菜品 Top 5 ------------------------------ */
const topDishes = computed(() => dash.value?.topDishes ?? [])
const maxDishQty = computed(() => Math.max(1, ...topDishes.value.map((item) => toFiniteNumber(item.quantity, 0))))

/* ------------------------------ 数据加载 ------------------------------ */
async function load(silent = false): Promise<void> {
  if (!silent) loading.value = true
  try {
    const data = await getDashboardOverview({ silent: true })
    dash.value = data
    error.value = ''
  } catch (err) {
    error.value = getErrorMessage(err, '看板数据加载失败，请稍后重试')
  } finally {
    loading.value = false
  }
}

async function handleRefresh(): Promise<void> {
  if (refreshing.value) return
  refreshing.value = true
  try {
    await load(true)
    if (!error.value) ElMessage.success('看板数据已刷新')
  } finally {
    refreshing.value = false
  }
}

function retry(): void {
  void load(false)
}

onMounted(() => {
  void load(false)
})
</script>

<template>
  <div class="page dash-page">
    <PageHeader
      eyebrow="INSIGHTS · 数据看板"
      title="数据看板"
      description="查看订单趋势、机队状态和商家与菜品排行。"
    >
      <template #actions>
        <span v-if="dash" class="dash-generated">
          <span class="live-dot"></span>
          聚合生成于 {{ generatedAtText }} · 服务端短缓存 30 秒
        </span>
        <el-button :icon="Refresh" :loading="refreshing" @click="handleRefresh">手动刷新</el-button>
      </template>
    </PageHeader>

    <!-- 首次加载失败 -->
    <section v-if="error && !dash" class="surface-card dash-error">
      <ErrorState title="数据看板加载失败" :message="error" :retrying="loading" @retry="retry" />
    </section>

    <template v-else>
      <div v-if="error && dash" class="inline-alert is-warn dash-refresh-warn">
        <el-icon><DataAnalysis /></el-icon>
        <span>本次刷新失败：{{ error }}。当前仍展示上一次成功加载的聚合数据，可稍后重试。</span>
      </div>

      <!-- 核心指标卡 -->
      <div class="dash-kpis">
        <StatCard
          label="订单总数"
          :value="dash ? formatNumber(overview?.totalOrders ?? 0, 0) : '–'"
          suffix="单"
          :hint="dash ? `完成 ${formatNumber(overview?.completedOrders ?? 0, 0)} · 取消 ${formatNumber(overview?.cancelledOrders ?? 0, 0)} · 异常 ${formatNumber(overview?.exceptionOrders ?? 0, 0)}` : '正在加载…'"
          :icon="Tickets"
          tone="indigo"
          :loading="loading && !dash"
        />
        <StatCard
          label="今日订单"
          :value="dash ? formatNumber(overview?.todayOrders ?? 0, 0) : '–'"
          suffix="单"
          :hint="dash ? `今日模拟交易额 ${formatMoney(overview?.todaySimulatedTurnover ?? 0)}` : '正在加载…'"
          :icon="Promotion"
          tone="teal"
          :loading="loading && !dash"
        />
        <StatCard
          label="订单完成率"
          :value="dash ? formatNumber(overview?.completionRate ?? 0, 1) : '–'"
          suffix="%"
          :hint="dash ? '已完成订单 / 订单总数' : '正在加载…'"
          :icon="CircleCheck"
          tone="emerald"
          :loading="loading && !dash"
        />
        <StatCard
          label="今日模拟交易额"
          :value="dash ? formatMoney(overview?.todaySimulatedTurnover ?? 0) : '–'"
          :hint="dash ? '已排除取消与异常订单' : '正在加载…'"
          :icon="Wallet"
          tone="sky"
          :loading="loading && !dash"
        />
        <StatCard
          label="平均配送时长"
          :value="dash ? formatNumber(overview?.averageDeliveryMinutes ?? 0, 1) : '–'"
          suffix="分钟"
          :hint="dash ? '统计已送达和已完成订单' : '正在加载…'"
          :icon="Stopwatch"
          tone="amber"
          :loading="loading && !dash"
        />
      </div>

      <!-- 第一行：趋势 + 订单状态环图 -->
      <div class="dash-grid dash-grid-top">
        <section class="chart-card surface-card">
          <header class="chart-head">
            <div class="chart-heading">
              <span class="chart-icon" aria-hidden="true"><el-icon><TrendCharts /></el-icon></span>
              <div>
                <div class="chart-title-row">
                  <h2 class="chart-title">近 7 日订单趋势</h2>
                  <span class="chart-unit">单位：单</span>
                </div>
                <p class="chart-desc">按上海自然日统计：订单数为当日新建订单，完成数为其中当前状态为「已完成」的订单。</p>
              </div>
            </div>
            <span class="chart-badge">柱状 + 折线</span>
          </header>
          <div class="chart-body">
            <EChart
              :option="trendOption"
              :loading="loading && !dash"
              :empty="!loading && trendEmpty"
              empty-title="近 7 日暂无订单数据"
              empty-description="有新订单创建后，趋势会按上海自然日自动补齐并展示。"
              height="308px"
              aria-label="近 7 日订单数与完成数趋势图"
            />
          </div>
        </section>

        <section class="chart-card surface-card">
          <header class="chart-head">
            <div class="chart-heading">
              <span class="chart-icon" aria-hidden="true"><el-icon><PieChart /></el-icon></span>
              <div>
                <div class="chart-title-row">
                  <h2 class="chart-title">订单状态分布</h2>
                </div>
                <p class="chart-desc">全部订单按冻结枚举状态聚合，环形中心为订单总数。</p>
              </div>
            </div>
            <span class="chart-badge">环形图</span>
          </header>
          <div class="chart-body status-body">
            <div class="status-chart">
              <EChart
                :option="statusOption"
                :loading="loading && !dash"
                :empty="!loading && statusEntries.length === 0"
                empty-title="暂无订单状态数据"
                empty-description="当前没有订单，状态分布为空。"
                height="300px"
                aria-label="订单状态分布环形图"
              />
            </div>
            <ul v-if="statusEntries.length > 0" class="status-legend" aria-label="订单状态明细">
              <li v-for="item in statusEntries" :key="item.status" class="sl-item">
                <span class="sl-dot" :style="{ background: item.color }"></span>
                <span class="sl-label">{{ item.label }}</span>
                <span class="sl-count num">{{ item.count }}</span>
                <span class="sl-pct num">{{ ((item.count / statusTotal) * 100).toFixed(1) }}%</span>
              </li>
            </ul>
          </div>
        </section>
      </div>

      <!-- 第二行：机队状态分布 + 平均电量 -->
      <div class="dash-grid dash-grid-even">
        <section class="chart-card surface-card">
          <header class="chart-head">
            <div class="chart-heading">
              <span class="chart-icon" aria-hidden="true"><el-icon><Histogram /></el-icon></span>
              <div>
                <div class="chart-title-row">
                  <h2 class="chart-title">机队状态分布</h2>
                  <span class="chart-unit">单位：架</span>
                </div>
                <p class="chart-desc">全部无人机按运行状态聚合（含停用机巢内无人机）；状态由派单与手动推进维护。</p>
              </div>
            </div>
            <div class="fleet-chips">
              <span class="fleet-chip">总数 <b class="num">{{ fleetSummary?.totalDrones ?? '–' }}</b></span>
              <span class="fleet-chip">待命 <b class="num">{{ fleetSummary?.standbyCount ?? '–' }}</b></span>
              <span class="fleet-chip is-warn">低电量 <b class="num">{{ fleetSummary?.lowBatteryCount ?? '–' }}</b></span>
            </div>
          </header>
          <div class="chart-body">
            <EChart
              :option="fleetBarOption"
              :loading="loading && !dash"
              :empty="!loading && fleetBarEmpty"
              empty-title="暂无机队数据"
              empty-description="添加机巢与无人机档案后，这里会展示各运行状态的数量。"
              height="264px"
              aria-label="机队状态分布柱状图"
            />
          </div>
        </section>

        <section class="chart-card surface-card">
          <header class="chart-head">
            <div class="chart-heading">
              <span class="chart-icon" aria-hidden="true"><el-icon><Cpu /></el-icon></span>
              <div>
                <div class="chart-title-row">
                  <h2 class="chart-title">机队平均电量</h2>
                </div>
                <p class="chart-desc">全部无人机当前电量均值；低于 30% 记为低电量，需及时返航充电。</p>
              </div>
            </div>
            <span class="chart-badge">仪表盘</span>
          </header>
          <div class="chart-body gauge-body">
            <div class="gauge-chart">
              <EChart
                :option="gaugeOption"
                :loading="loading && !dash"
                :empty="!loading && gaugeEmpty"
                empty-title="暂无机队数据"
                empty-description="添加无人机后展示平均电量。"
                height="244px"
                aria-label="机队平均电量仪表盘"
              />
            </div>
            <div class="gauge-side">
              <div class="gs-item">
                <span class="gs-label">无人机总数</span>
                <b class="gs-value num">{{ fleetSummary?.totalDrones ?? '–' }}<i>架</i></b>
              </div>
              <div class="gs-item">
                <span class="gs-label">当前待命</span>
                <b class="gs-value num is-teal">{{ fleetSummary?.standbyCount ?? '–' }}<i>架</i></b>
              </div>
              <div class="gs-item">
                <span class="gs-label">低电量（&lt;30%）</span>
                <b class="gs-value num" :class="{ 'is-rose': (fleetSummary?.lowBatteryCount ?? 0) > 0 }">{{ fleetSummary?.lowBatteryCount ?? '–' }}<i>架</i></b>
              </div>
              <div class="gs-item">
                <span class="gs-label">平均电量</span>
                <b class="gs-value num">{{ formatNumber(fleetSummary?.averageBattery ?? 0, 1) }}<i>%</i></b>
              </div>
            </div>
          </div>
        </section>
      </div>

      <!-- 第三行：商家 Top5 + 热销菜品 Top5 -->
      <div class="dash-grid dash-grid-even">
        <section class="chart-card surface-card">
          <header class="chart-head">
            <div class="chart-heading">
              <span class="chart-icon" aria-hidden="true"><el-icon><Shop /></el-icon></span>
              <div>
                <div class="chart-title-row">
                  <h2 class="chart-title">商家订单 Top 5</h2>
                  <span class="chart-unit">单位：单</span>
                </div>
                <p class="chart-desc">仅统计有效订单（排除已取消 / 异常），按订单数降序；悬停可查看有效金额。</p>
              </div>
            </div>
            <span class="chart-badge">横向柱状</span>
          </header>
          <div class="chart-body">
            <EChart
              :option="merchantOption"
              :loading="loading && !dash"
              :empty="!loading && merchantChartEmpty"
              empty-title="暂无商家订单数据"
              empty-description="有效订单产生后，这里会展示商家订单排行。"
              height="252px"
              aria-label="商家订单 Top 5 横向柱状图"
            />
          </div>
        </section>

        <section class="chart-card surface-card">
          <header class="chart-head">
            <div class="chart-heading">
              <span class="chart-icon" aria-hidden="true"><el-icon><Dish /></el-icon></span>
              <div>
                <div class="chart-title-row">
                  <h2 class="chart-title">热销菜品 Top 5</h2>
                  <span class="chart-unit">按有效销量</span>
                </div>
                <p class="chart-desc">仅统计有效订单明细（排除已取消 / 异常），销量与金额双口径展示。</p>
              </div>
            </div>
            <span class="chart-badge">榜单</span>
          </header>
          <div class="chart-body dish-rank-body">
            <div v-if="loading && !dash" class="dish-rank-sk">
              <div v-for="n in 5" :key="n" class="sk sk-line" :style="{ width: `${86 - n * 7}%`, height: '14px', marginBottom: '14px' }"></div>
            </div>
            <EmptyState
              v-else-if="topDishes.length === 0"
              compact
              title="暂无热销菜品数据"
              description="有效订单产生后，这里会按销量展示热销菜品。"
            />
            <ol v-else class="dish-rank">
              <li v-for="(dish, index) in topDishes.slice(0, 5)" :key="dish.dishId" class="dr-item">
                <span class="dr-rank" :class="{ 'is-top': index < 3 }">{{ index + 1 }}</span>
                <div class="dr-main">
                  <div class="dr-top">
                    <span class="dr-name">{{ dish.dishName }}</span>
                    <span class="dr-amount num">{{ formatMoney(dish.amount) }}</span>
                  </div>
                  <div class="dr-bar-row">
                    <div class="dr-bar"><span :style="{ width: `${Math.max(6, (toFiniteNumber(dish.quantity, 0) / maxDishQty) * 100)}%` }"></span></div>
                    <span class="dr-qty num">{{ dish.quantity }} 份</span>
                  </div>
                </div>
              </li>
            </ol>
          </div>
        </section>
      </div>

      <div class="inline-alert is-info dash-note">
        <el-icon><DataAnalysis /></el-icon>
        <span>
          口径说明：数据来自看板接口实时聚合——今日模拟交易额与 Top 榜已排除已取消 / 异常订单；平均配送时长按已送达 / 已完成订单的送达时间差计算；平均电量按全部无人机统计。
          服务端 Redis 短缓存 30 秒，订单 / 状态 / 审核 / 机队变更后缓存失效；空库返回 0 或空数组，不展示任何写死示例数字。
        </span>
      </div>
    </template>
  </div>
</template>

<style scoped>
.dash-page {
  gap: 16px;
}
.dash-generated {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: var(--wg-ink-500);
  padding: 6px 10px;
  border-radius: 999px;
  background: #f5f9fb;
  border: 1px solid #e7eef5;
  white-space: nowrap;
}
.dash-generated .live-dot {
  width: 6px;
  height: 6px;
}
.dash-error {
  overflow: hidden;
}
.dash-refresh-warn {
  font-size: 13px;
  padding: 9px 12px;
}

.dash-kpis {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 12px;
}
.dash-kpis :deep(.stat-card) {
  padding: 16px 16px 14px;
  gap: 7px;
}
.dash-kpis :deep(.sc-value) {
  font-size: 26px;
}
.dash-kpis :deep(.sc-icon) {
  width: 32px;
  height: 32px;
  font-size: 16px;
}
.dash-kpis :deep(.sc-hint) {
  white-space: normal;
  font-size: 12px;
}

.dash-grid {
  display: grid;
  gap: 14px;
  align-items: stretch;
}
.dash-grid-top {
  grid-template-columns: minmax(0, 1.55fr) minmax(0, 1fr);
}
.dash-grid-even {
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
}
.chart-card {
  display: flex;
  flex-direction: column;
  overflow: hidden;
  min-width: 0;
}
.chart-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
  padding: 16px 18px 4px;
}
.chart-heading {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  min-width: 0;
}
.chart-icon {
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
.chart-title-row {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 7px;
}
.chart-title {
  font-size: 15.5px;
  font-weight: 750;
  color: var(--wg-ink-900);
  letter-spacing: -0.01em;
  line-height: 1.4;
}
.chart-unit {
  font-size: 12px;
  color: var(--wg-ink-400);
  padding: 1px 6px;
  border-radius: 5px;
  background: #f4f8fb;
  border: 1px solid #eaf0f5;
  white-space: nowrap;
}
.chart-desc {
  margin-top: 3px;
  font-size: 12px;
  line-height: 1.6;
  color: var(--wg-ink-500);
  max-width: 560px;
}
.chart-badge {
  flex: none;
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 600;
  color: var(--wg-ink-500);
  background: #f5f9fb;
  border: 1px solid #e8eff5;
  white-space: nowrap;
}
.chart-body {
  padding: 6px 14px 14px;
  flex: 1;
  min-width: 0;
}

/* 状态环图 */
.status-body {
  display: flex;
  align-items: center;
  gap: 6px;
}
.status-chart {
  flex: 1;
  min-width: 0;
}
.status-legend {
  flex: none;
  width: 154px;
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding-right: 4px;
}
.sl-item {
  display: flex;
  align-items: center;
  gap: 5px;
  font-size: 12px;
  line-height: 1.5;
}
.sl-dot {
  flex: none;
  width: 7px;
  height: 7px;
  border-radius: 50%;
}
.sl-label {
  flex: 1;
  min-width: 0;
  color: var(--wg-ink-600);
  line-height: 1.4;
}
.sl-count {
  font-weight: 700;
  color: var(--wg-ink-900);
  min-width: 18px;
  text-align: right;
}
.sl-pct {
  width: 36px;
  text-align: right;
  color: var(--wg-ink-400);
  font-size: 11px;
}

/* 机队 chips */
.fleet-chips {
  display: flex;
  gap: 5px;
  flex-wrap: wrap;
  align-items: center;
}
.fleet-chip {
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 12px;
  color: var(--wg-ink-500);
  background: #f5f9fb;
  border: 1px solid #eaf0f5;
  white-space: nowrap;
}
.fleet-chip b {
  color: var(--wg-ink-900);
  font-weight: 700;
  margin-left: 2px;
}
.fleet-chip.is-warn {
  background: #fff8ec;
  border-color: #f7ead2;
  color: #92540a;
}
.fleet-chip.is-warn b {
  color: #b45309;
}

/* 仪表盘 */
.gauge-body {
  display: flex;
  align-items: center;
  gap: 8px;
}
.gauge-chart {
  flex: 1.15;
  min-width: 0;
}
.gauge-side {
  flex: 0.85;
  min-width: 0;
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 7px;
  padding-right: 4px;
}
.gs-item {
  display: flex;
  flex-direction: column;
  gap: 1px;
  padding: 8px 9px;
  border-radius: 10px;
  background: #f7fafc;
  border: 1px solid #edf3f7;
  min-width: 0;
}
.gs-label {
  font-size: 11px;
  color: var(--wg-ink-500);
  line-height: 1.5;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.gs-value {
  font-family: var(--wg-font-display);
  font-size: 18px;
  font-weight: 800;
  letter-spacing: -0.02em;
  color: var(--wg-ink-900);
  line-height: 1.2;
}
.gs-value i {
  font-style: normal;
  font-size: 11px;
  font-weight: 500;
  color: var(--wg-ink-400);
  margin-left: 2px;
}
.gs-value.is-teal {
  color: var(--wg-teal-700);
}
.gs-value.is-rose {
  color: #e11d48;
}

/* 菜品榜 */
.dish-rank-body {
  padding-top: 10px;
}
.dish-rank {
  display: flex;
  flex-direction: column;
  gap: 9px;
  padding: 0 4px;
}
.dr-item {
  display: flex;
  align-items: center;
  gap: 10px;
}
.dr-rank {
  flex: none;
  width: 24px;
  height: 24px;
  border-radius: 8px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-family: var(--wg-font-display);
  font-size: 13px;
  font-weight: 800;
  color: #7d92a6;
  background: #f1f5f9;
  border: 1px solid #e7eef4;
}
.dr-rank.is-top {
  color: #fff;
  background: linear-gradient(140deg, #0fa497, #0c8b9d);
  border-color: transparent;
  box-shadow: 0 8px 16px -10px rgba(13, 148, 136, 0.8);
}
.dr-main {
  flex: 1;
  min-width: 0;
}
.dr-top {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
}
.dr-name {
  font-size: 14px;
  font-weight: 650;
  color: var(--wg-ink-800);
  line-height: 1.5;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.dr-amount {
  flex: none;
  font-size: 13px;
  font-weight: 700;
  color: var(--wg-teal-700);
}
.dr-bar-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 4px;
}
.dr-bar {
  flex: 1;
  height: 6px;
  border-radius: 99px;
  background: #eef4f8;
  overflow: hidden;
}
.dr-bar span {
  display: block;
  height: 100%;
  border-radius: 99px;
  background: linear-gradient(90deg, #2dd4bf, #0ea5e9);
  transition: width 0.6s ease;
}
.dr-qty {
  flex: none;
  width: 42px;
  text-align: right;
  font-size: 12px;
  font-weight: 600;
  color: var(--wg-ink-500);
}
.dish-rank-sk {
  padding: 12px 8px;
}

.dash-note {
  font-size: 12px;
  padding: 10px 12px;
  line-height: 1.7;
}

@media (min-width: 1101px) and (max-width: 1239px) {
  .dash-kpis {
    grid-template-columns: repeat(6, minmax(0, 1fr));
  }
  .dash-kpis :deep(.stat-card) {
    grid-column: span 2;
  }
  .dash-kpis :deep(.stat-card:nth-last-child(-n+2)) {
    grid-column: span 3;
  }
}
@media (max-width: 1100px) {
  .dash-grid-top,
  .dash-grid-even {
    grid-template-columns: minmax(0, 1fr);
  }
  .dash-kpis {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .dash-kpis :deep(.stat-card:last-child) {
    grid-column: 1 / -1;
  }
}
@media (max-width: 767px) {
  .dash-kpis {
    gap: 9px;
  }
  .dash-kpis :deep(.sc-value) {
    font-size: 22px;
  }
  .dash-kpis :deep(.sc-hint) {
    display: none;
  }
  .chart-head {
    padding: 13px 13px 2px;
  }
  .chart-body {
    padding: 4px 8px 10px;
  }
  .status-body {
    flex-direction: column;
    align-items: stretch;
  }
  .status-legend {
    width: 100%;
    display: grid;
    grid-template-columns: 1fr 1fr;
    gap: 4px 12px;
    padding: 0 8px 4px;
  }
  .gauge-body {
    flex-direction: column;
  }
  .gauge-side {
    width: 100%;
    padding: 0 8px 4px;
    grid-template-columns: repeat(4, 1fr);
  }
  .gs-item {
    padding: 7px 7px;
  }
  .gs-value {
    font-size: 16px;
  }
}
</style>
