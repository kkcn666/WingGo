<script setup lang="ts">
/**
 * 机队实时状态面板（调度中心底部）
 * - 数据来自 GET /admin/drones（父级每 2.5 秒轮询），支持按无人机状态筛选
 * - 卡片展示编号、型号、状态、电量、机巢、当前任务 / 订单与载重；点击执行中的无人机可定位订单
 * - 运行态只读：所有状态变更只走派单 / 手动推进 / 异常接口
 */
import { computed, ref } from 'vue'
import { RouterLink } from 'vue-router'
import { ArrowRight, Cpu, Location, Refresh, WarningFilled } from '@element-plus/icons-vue'
import type { DroneStatus, DroneVO } from '@/api/types'
import EmptyState from '@/components/EmptyState.vue'
import ErrorState from '@/components/ErrorState.vue'
import StatusTag from '@/components/StatusTag.vue'
import { DRONE_STATUS_META, DRONE_STATUS_ORDER } from '@/utils/constants'

const props = withDefaults(
  defineProps<{
    drones: DroneVO[]
    loading: boolean
    error: string
    lastUpdated: string
    highlightOrderId?: number | null
  }>(),
  { lastUpdated: '', highlightOrderId: null },
)

const emit = defineEmits<{
  (event: 'refresh'): void
  (event: 'select-order', orderId: number): void
}>()

const statusFilter = ref<DroneStatus | ''>('')

const counts = computed<Record<string, number>>(() => {
  const map: Record<string, number> = { '': props.drones.length }
  for (const drone of props.drones) {
    map[drone.status] = (map[drone.status] ?? 0) + 1
  }
  return map
})

const filterChips = computed(() => [
  { value: '' as DroneStatus | '', label: '全部' },
  ...DRONE_STATUS_ORDER.map((status) => ({ value: status as DroneStatus, label: DRONE_STATUS_META[status].label })),
])

const visibleDrones = computed(() => {
  const list = statusFilter.value ? props.drones.filter((drone) => drone.status === statusFilter.value) : props.drones.slice()
  return list.sort((a, b) => {
    const statusDiff = DRONE_STATUS_ORDER.indexOf(a.status) - DRONE_STATUS_ORDER.indexOf(b.status)
    if (statusDiff !== 0) return statusDiff
    return a.code.localeCompare(b.code, 'en')
  })
})

function setFilter(value: DroneStatus | ''): void {
  statusFilter.value = value
}

function batteryClass(value: number): string {
  if (value < 30) return 'is-low'
  if (value < 60) return 'is-mid'
  return 'is-good'
}

function batteryWidth(value: number): number {
  if (!Number.isFinite(value)) return 0
  return Math.max(0, Math.min(100, value))
}

function isHighlight(drone: DroneVO): boolean {
  return props.highlightOrderId !== null && props.highlightOrderId !== undefined && drone.currentOrderId === props.highlightOrderId
}

function selectDrone(drone: DroneVO): void {
  if (drone.currentOrderId === null || drone.currentOrderId === undefined) return
  emit('select-order', drone.currentOrderId)
}
</script>

<template>
  <section class="fleet-board surface-card" aria-label="机队实时状态">
    <header class="fb-head">
      <div class="fb-heading">
        <span class="fb-icon" aria-hidden="true"><el-icon><Cpu /></el-icon></span>
        <div>
          <div class="fb-title-row">
            <h2 class="fb-title">机队实时状态</h2>
            <span class="fb-live"><span class="live-dot"></span>每 2.5 秒自动刷新</span>
          </div>
          <p class="fb-sub">
            共 {{ drones.length }} 架无人机 · 待命 {{ counts.STANDBY ?? 0 }} 架
            <template v-if="lastUpdated"> · 更新于 {{ lastUpdated }}</template>
          </p>
        </div>
      </div>
      <button type="button" class="fb-refresh" :class="{ 'is-loading': loading }" aria-label="刷新机队状态" title="刷新机队" @click="emit('refresh')">
        <el-icon><Refresh /></el-icon>
      </button>
    </header>

    <div class="fb-filters" role="tablist" aria-label="按无人机状态筛选">
      <button
        v-for="chip in filterChips"
        :key="chip.value || 'all'"
        type="button"
        role="tab"
        class="fb-chip"
        :class="{ 'is-active': statusFilter === chip.value }"
        :aria-selected="statusFilter === chip.value"
        @click="setFilter(chip.value)"
      >
        {{ chip.label }}
        <span class="fb-chip-count num">{{ counts[chip.value] ?? 0 }}</span>
      </button>
    </div>

    <div class="fb-body">
      <div v-if="error && drones.length === 0" class="fb-state">
        <ErrorState compact title="机队状态加载失败" :message="error" :retrying="loading" @retry="emit('refresh')" />
      </div>

      <div v-else-if="loading && drones.length === 0" class="fb-grid">
        <div v-for="n in 6" :key="n" class="fb-card fb-skeleton">
          <div class="fb-sk-top">
            <div class="sk sk-line" style="width: 34%; height: 14px"></div>
            <div class="sk sk-line" style="width: 24%"></div>
          </div>
          <div class="sk sk-line" style="width: 56%; height: 10px; margin-top: 10px"></div>
          <div class="sk" style="height: 7px; border-radius: 99px; margin-top: 13px"></div>
          <div class="sk sk-line" style="width: 72%; height: 10px; margin-top: 12px"></div>
        </div>
      </div>

      <div v-else-if="drones.length === 0" class="fb-state">
        <EmptyState compact title="暂无无人机档案" description="请先前往「机队与机巢」添加机巢与无人机，调度中心才能为订单匹配运力。">
          <RouterLink to="/admin/fleet"><el-button type="primary" plain size="small">前往机队与机巢</el-button></RouterLink>
        </EmptyState>
      </div>

      <template v-else>
        <div v-if="error" class="inline-alert is-warn fb-warn">
          <el-icon><WarningFilled /></el-icon><span>{{ error }}</span>
        </div>

        <EmptyState
          v-if="visibleDrones.length === 0"
          compact
          :title="`当前没有「${DRONE_STATUS_META[statusFilter as DroneStatus]?.label || ''}」状态的无人机`"
          description="可切换其他状态筛选，或点击右上角刷新机队状态。"
        >
          <el-button size="small" @click="setFilter('')">查看全部无人机</el-button>
        </EmptyState>

        <div v-else class="fb-grid">
          <button
            v-for="drone in visibleDrones"
            :key="drone.id"
            type="button"
            class="fb-card"
            :class="{ 'is-highlight': isHighlight(drone), 'is-clickable': !!drone.currentOrderId, 'is-idle': !drone.currentOrderId }"
            :aria-label="`${drone.code}，${drone.statusLabel}，电量 ${drone.batteryPercent}%`"
            @click="selectDrone(drone)"
          >
            <div class="fb-card-top">
              <span class="fb-code mono">{{ drone.code }}</span>
              <StatusTag kind="drone" :value="drone.status" :label="drone.statusLabel" size="sm" />
            </div>
            <div class="fb-model-row">
              <span class="fb-model">{{ drone.model }}</span>
              <span class="fb-nest"><el-icon><Location /></el-icon>{{ drone.nestName }}</span>
            </div>
            <div class="fb-battery">
              <div class="fb-battery-head">
                <span>电量</span>
                <span class="num">{{ drone.batteryPercent }}%</span>
              </div>
              <div class="fb-battery-track">
                <span class="fb-battery-fill" :class="batteryClass(drone.batteryPercent)" :style="{ width: `${batteryWidth(drone.batteryPercent)}%` }"></span>
              </div>
            </div>
            <div class="fb-task">
              <span class="fb-task-label">当前任务</span>
              <template v-if="drone.currentOrderNo">
                <span class="fb-task-order mono">{{ drone.currentOrderNo }}</span>
                <StatusTag v-if="drone.currentTaskStatus" kind="task" :value="drone.currentTaskStatus" size="sm" :dot="false" />
              </template>
              <span v-else class="fb-task-idle">空闲待命 · 可参与派单</span>
            </div>
            <div class="fb-card-foot">
              <span class="fb-load">载重 <b class="num">{{ drone.currentLoadGrams }} / {{ drone.maxPayloadGrams }} g</b></span>
              <span v-if="drone.currentOrderId" class="fb-go">查看订单 <el-icon><ArrowRight /></el-icon></span>
              <span v-else class="fb-idle-tag">待命</span>
            </div>
          </button>
        </div>
      </template>
    </div>
  </section>
</template>

<style scoped>
.fleet-board {
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.fb-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 17px 20px 12px;
}
.fb-heading {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}
.fb-icon {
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
.fb-title-row {
  display: flex;
  align-items: center;
  gap: 9px;
  flex-wrap: wrap;
}
.fb-title {
  font-size: 16px;
  font-weight: 750;
  color: var(--wg-ink-900);
  letter-spacing: -0.01em;
  line-height: 1.35;
}
.fb-live {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 12px;
  font-weight: 600;
  color: var(--wg-teal-700);
  padding: 2px 7px;
  border-radius: 999px;
  background: #ecfaf7;
  border: 1px solid #cdeee9;
  white-space: nowrap;
}
.fb-live .live-dot {
  width: 5px;
  height: 5px;
}
.fb-sub {
  margin-top: 3px;
  font-size: 12px;
  color: var(--wg-ink-500);
}
.fb-refresh {
  flex: none;
  width: 34px;
  height: 34px;
  border-radius: 10px;
  border: 1px solid #e5edf5;
  background: #fbfdfe;
  color: var(--wg-ink-500);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 15px;
  cursor: pointer;
  transition: all 0.18s ease;
}
.fb-refresh:hover {
  color: var(--wg-teal-700);
  border-color: #c2e5e1;
  background: #f3fbfa;
}
.fb-refresh.is-loading .el-icon {
  animation: wg-spin 0.9s linear infinite;
}
.fb-filters {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  padding: 0 20px 12px;
}
.fb-chip {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 4px 9px;
  border-radius: 999px;
  border: 1px solid #e5edf5;
  background: #fbfdfe;
  color: var(--wg-ink-600);
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
  transition: all 0.18s ease;
  white-space: nowrap;
}
.fb-chip:hover {
  border-color: #b9e1dd;
  color: var(--wg-teal-700);
}
.fb-chip.is-active {
  background: #0d9488;
  border-color: #0d9488;
  color: #fff;
  box-shadow: 0 8px 16px -10px rgba(13, 148, 136, 0.8);
}
.fb-chip-count {
  min-width: 16px;
  height: 16px;
  padding: 0 4px;
  border-radius: 99px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 11px;
  font-weight: 700;
  background: #eef3f7;
  color: var(--wg-ink-600);
  line-height: 1;
}
.fb-chip.is-active .fb-chip-count {
  background: rgba(255, 255, 255, 0.22);
  color: #fff;
}

.fb-body {
  padding: 0 20px 20px;
}
.fb-warn {
  margin-bottom: 10px;
  font-size: 13px;
  padding: 8px 10px;
}
.fb-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(228px, 1fr));
  gap: 10px;
}
.fb-card {
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 11px 12px 9px;
  border-radius: 13px;
  border: 1px solid #e8eff5;
  background: #fbfdfe;
  text-align: left;
  cursor: default;
  font-family: inherit;
  transition:
    border-color 0.18s ease,
    background 0.18s ease,
    box-shadow 0.18s ease,
    transform 0.18s ease;
  min-width: 0;
}
.fb-card.is-clickable {
  cursor: pointer;
}
.fb-card.is-clickable:hover {
  border-color: #a7ddd7;
  background: #fff;
  transform: translateY(-1px);
  box-shadow: 0 16px 30px -24px rgba(13, 148, 136, 0.65);
}
.fb-card.is-highlight {
  border-color: #3aada3;
  background: linear-gradient(155deg, #f1fcfb, #ffffff 70%);
  box-shadow:
    0 0 0 2px rgba(20, 184, 166, 0.13),
    0 16px 30px -24px rgba(13, 148, 136, 0.7);
}
.fb-card.is-highlight::before {
  content: '';
  position: absolute;
  left: 0;
  top: 12px;
  bottom: 12px;
  width: 3px;
  border-radius: 0 4px 4px 0;
  background: linear-gradient(180deg, #2dd4bf, #0e94a8);
}
.fb-card-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}
.fb-code {
  font-size: 14px;
  font-weight: 750;
  color: var(--wg-ink-900);
  letter-spacing: 0.01em;
}
.fb-model-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  min-width: 0;
}
.fb-model {
  font-size: 12px;
  color: var(--wg-ink-600);
  white-space: nowrap;
}
.fb-nest {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  font-size: 12px;
  color: var(--wg-ink-500);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.fb-nest .el-icon {
  font-size: 12px;
  color: #8aa3b8;
  flex: none;
}
.fb-battery-head {
  display: flex;
  justify-content: space-between;
  font-size: 12px;
  color: var(--wg-ink-500);
  margin-bottom: 4px;
}
.fb-battery-head .num {
  font-weight: 700;
  color: var(--wg-ink-800);
}
.fb-battery-track {
  height: 5px;
  border-radius: 99px;
  background: #e8f0f4;
  overflow: hidden;
}
.fb-battery-fill {
  display: block;
  height: 100%;
  border-radius: 99px;
  background: linear-gradient(90deg, #2dd4bf, #0d9488);
  transition: width 0.4s ease;
}
.fb-battery-fill.is-mid {
  background: linear-gradient(90deg, #fcd34d, #f59e0b);
}
.fb-battery-fill.is-low {
  background: linear-gradient(90deg, #fb7185, #ef4444);
}
.fb-task {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 4px 6px;
  min-height: 22px;
  padding-top: 5px;
  border-top: 1px dashed #edf2f7;
}
.fb-task-label {
  font-size: 11px;
  font-weight: 700;
  letter-spacing: 0.04em;
  color: #8ba0b3;
  padding: 1px 5px;
  border-radius: 5px;
  background: #eef4f8;
  flex: none;
}
.fb-task-order {
  font-size: 12px;
  font-weight: 650;
  color: var(--wg-ink-800);
}
.fb-task-idle {
  font-size: 12px;
  color: var(--wg-ink-500);
}
.fb-card-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  margin-top: 1px;
}
.fb-load {
  font-size: 12px;
  color: var(--wg-ink-500);
  white-space: nowrap;
}
.fb-load b {
  color: var(--wg-ink-700);
  font-weight: 650;
}
.fb-go {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  font-size: 12px;
  font-weight: 650;
  color: var(--wg-teal-700);
  white-space: nowrap;
}
.fb-idle-tag {
  font-size: 11px;
  color: var(--wg-teal-700);
  padding: 1px 6px;
  border-radius: 99px;
  background: #e8f9f6;
}
.fb-state {
  border: 1px dashed #dbe6ef;
  border-radius: 14px;
}
.fb-skeleton {
  cursor: default;
}

@media (max-width: 767px) {
  .fb-head {
    padding: 14px 14px 10px;
  }
  .fb-filters {
    padding: 0 14px 10px;
  }
  .fb-body {
    padding: 0 14px 14px;
  }
  .fb-grid {
    grid-template-columns: 1fr;
  }
}
</style>
