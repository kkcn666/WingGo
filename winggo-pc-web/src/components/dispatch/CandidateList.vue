<script setup lang="ts">
/**
 * 智能选机面板（待派订单 READY）
 * - 自动派单：POST /admin/dispatch/orders/{id}/auto（无候选由父级弹窗展示 DispatchFailureVO，不伪造成功）
 * - 候选解释：逐个展示 eligible 判定、reasons、电量 / 载重 / 到店距离 / 需求电量 与阈值
 * - 人工派单：只允许选择 eligible 的候选机，交由父级二次确认后调用 assign
 */
import { margin, orderByMargin, type SortMode } from './marginSort'
import { computed, ref, watch, shallowRef } from 'vue'
import {
  ArrowDown,
  ArrowRight,
  Check,
  CircleCheckFilled,
  Location,
  MagicStick,
  Promotion,
  Refresh,
  WarningFilled,
} from '@element-plus/icons-vue'
import type { CandidateListVO, CandidateVO } from '@/api/types'
import EmptyState from '@/components/EmptyState.vue'
import ErrorState from '@/components/ErrorState.vue'
import StatusTag from '@/components/StatusTag.vue'

const props = withDefaults(
  defineProps<{
    candidates: CandidateListVO | null
    loading: boolean
    error: string
    selectedDroneId: number | null
    autoBusy: boolean
    assignBusy: boolean
  }>(),
  {},
)

const emit = defineEmits<{
  (event: 'refresh'): void
  (event: 'auto'): void
  (event: 'assign'): void
  (event: 'select', droneId: number): void
}>()

const recommended = computed<CandidateVO[]>(() => {
  const raw = props.candidates?.candidates ?? []
  return raw
    .map((item, index) => ({ item, index }))
    .sort((a, b) => {
      if (a.item.eligible !== b.item.eligible) return a.item.eligible ? -1 : 1
      if (a.item.eligible && b.item.eligible) {
        const ra = a.item.rank ?? 999
        const rb = b.item.rank ?? 999
        if (ra !== rb) return ra - rb
      }
      return a.index - b.index
    })
    .map((entry) => entry.item)
})

const sortOptions = [
  { key: 'rank', label: '系统推荐' },
  { key: 'battery', label: '电量裕度' },
  { key: 'payload', label: '载重裕度' },
] as const
const mode = ref<SortMode>('rank')
const sortedCandidates = shallowRef<CandidateVO[]>([])
const backend = ref('')
watch([recommended, mode], async ([rows, key], _, onCleanup) => {
  let stale = false
  onCleanup(() => { stale = true })
  sortedCandidates.value = rows
  backend.value = ''
  if (key === 'rank') return
  backend.value = '排序中…'
  const result = await orderByMargin(rows, key)
  if (!stale) {
    sortedCandidates.value = result.rows
    backend.value = result.backend
  }
}, { immediate: true })

const selectedCandidate = computed<CandidateVO | null>(() => {
  if (props.selectedDroneId === null) return null
  return props.candidates?.candidates.find((item) => item.droneId === props.selectedDroneId) ?? null
})

const busy = computed(() => props.autoBusy || props.assignBusy)
const thresholds = computed(() => props.candidates?.thresholds ?? null)

const showIneligible = ref(false)
const ineligibleCandidates = computed<CandidateVO[]>(() => sortedCandidates.value.filter((item) => !item.eligible))
const visibleCandidates = computed<CandidateVO[]>(() =>
  showIneligible.value ? sortedCandidates.value : sortedCandidates.value.filter((item) => item.eligible),
)

// 有满足条件的候选时默认只展示 eligible 卡片；无任何可用候选时自动展开全部，直接看到逐机原因
let lastOrderId: number | null = null
watch(
  () => props.candidates,
  (data) => {
    if (!data) return
    if (data.orderId !== lastOrderId) {
      lastOrderId = data.orderId
      showIneligible.value = false
    }
    const hasIneligible = data.candidates.some((item) => !item.eligible)
    if (!hasIneligible) {
      showIneligible.value = false
      return
    }
    if (data.eligibleCount === 0) showIneligible.value = true
  },
  { immediate: true },
)

function pick(candidate: CandidateVO): void {
  if (!candidate.eligible || busy.value) return
  emit('select', candidate.droneId)
}

function batteryPercent(value: number): number {
  if (!Number.isFinite(value)) return 0
  return Math.max(0, Math.min(100, value))
}

function batteryClass(value: number): string {
  if (value < 30) return 'is-low'
  if (value < 60) return 'is-mid'
  return 'is-good'
}

function thresholdText(value: number | undefined): string {
  if (typeof value !== 'number' || !Number.isFinite(value)) return '—'
  return Number.isInteger(value) ? String(value) : String(Math.round(value * 10) / 10)
}
</script>

<template>
  <section class="cand-panel surface-card" aria-label="智能选机">
    <header class="cp-head">
      <div class="cp-heading">
        <span class="cp-icon" aria-hidden="true"><el-icon><MagicStick /></el-icon></span>
        <div>
          <h2 class="cp-title">智能选机</h2>
          <p class="cp-sub">为当前订单选择可用无人机</p>
        </div>
      </div>
      <button type="button" class="cp-refresh" :class="{ 'is-loading': loading }" aria-label="刷新候选无人机" title="刷新候选" @click="emit('refresh')">
        <el-icon><Refresh /></el-icon>
      </button>
    </header>

    <div class="cp-body">
      <!-- 自动派单 -->
      <button type="button" class="auto-btn" :disabled="busy" :aria-busy="autoBusy" @click="emit('auto')">
        <span class="auto-btn-icon" aria-hidden="true">
          <el-icon v-if="!autoBusy"><MagicStick /></el-icon>
          <el-icon v-else class="is-spin"><Refresh /></el-icon>
        </span>
        <span class="auto-btn-text">
          <b>{{ autoBusy ? '正在自动派单…' : '自动派单' }}</b>
          <small>按系统推荐顺序匹配可用无人机</small>
        </span>
        <el-icon class="auto-btn-arrow"><ArrowRight /></el-icon>
      </button>

      <!-- 规则说明 -->
      <details class="cp-rules">
        <summary>派单条件与推荐规则</summary>
        <div class="rule-row">
          <span class="rule-tag">硬条件</span>
          <div class="rule-chips">
            <span class="rule-chip">状态待命</span>
            <span class="rule-chip">机巢启用</span>
            <span class="rule-chip">电量 ≥ 需求</span>
            <span class="rule-chip">载重余量足够</span>
          </div>
        </div>
        <div class="rule-row">
          <span class="rule-tag">排序</span>
          <span class="rule-text">到店距离近 → 电量高 → 编号 ID 小</span>
        </div>
        <details v-if="thresholds" class="rule-details">
          <summary>查看本次派单阈值与耗电参数</summary>
          <div class="threshold-grid">
            <div><span>每 100 坐标单位耗电</span><b>{{ thresholdText(thresholds.energyPer100Units) }}%</b></div>
            <div><span>固定起飞耗电</span><b>{{ thresholdText(thresholds.takeoffEnergyPercent) }}%</b></div>
            <div><span>固定降落耗电</span><b>{{ thresholdText(thresholds.landingEnergyPercent) }}%</b></div>
            <div><span>安全余量</span><b>{{ thresholdText(thresholds.safetyMarginPercent) }}%</b></div>
            <div><span>充电目标电量</span><b>{{ thresholdText(thresholds.chargingTargetPercent) }}%</b></div>
          </div>
          <p class="threshold-formula">
            需求电量 = 预计去程耗电（起飞 + 去程距离 × 单位耗电 + 降落）+ 预计返程耗电（返程距离 × 单位耗电）+ 安全余量；全部硬条件满足才可派单。
          </p>
        </details>
      </details>

      <!-- 首次加载骨架 -->
      <template v-if="loading && !candidates">
        <div v-for="n in 3" :key="n" class="cand-skeleton">
          <div class="cs-top">
            <div class="sk sk-line" style="width: 38%; height: 14px"></div>
            <div class="sk sk-line" style="width: 20%"></div>
          </div>
          <div class="sk sk-line" style="width: 62%; height: 10px; margin-top: 10px"></div>
          <div class="cs-metrics">
            <div class="sk" style="height: 42px; border-radius: 9px"></div>
            <div class="sk" style="height: 42px; border-radius: 9px"></div>
          </div>
        </div>
      </template>

      <ErrorState
        v-else-if="error && !candidates"
        compact
        title="候选无人机加载失败"
        :message="error"
        :retrying="loading"
        @retry="emit('refresh')"
      />

      <template v-else-if="candidates">
        <div v-if="error" class="inline-alert is-warn cp-warn">
          <el-icon><WarningFilled /></el-icon><span>{{ error }}</span>
        </div>

        <div class="cp-overview" :class="{ 'is-zero': candidates.eligibleCount === 0 }">
          <div class="cp-overview-main">
            <span class="cp-overview-text">
              共 <b class="num">{{ candidates.candidates.length }}</b> 架候选 ·
              <b class="num" :class="candidates.eligibleCount > 0 ? 'is-ok' : 'is-zero'">{{ candidates.eligibleCount }}</b> 架可派遣
            </span>
          </div>
          <span v-if="candidates.eligibleCount > 0" class="soft-pill is-teal">首选 #1</span>
          <span v-else class="soft-pill is-amber">暂无可用无人机</span>
        </div>

        <div v-if="candidates.candidates.length === 0" class="cand-empty">
          <EmptyState compact title="暂无机队档案" description="请先前往「机队与机巢」添加无人机与机巢，再回到调度中心派单。" />
        </div>

        <template v-else>
          <div v-if="candidates.eligibleCount === 0" class="inline-alert is-warn cp-zero-tip">
            <el-icon><WarningFilled /></el-icon>
            <span>当前没有满足全部硬条件的无人机，点击「自动派单」可查看后端返回的逐机原因；也可展开下方候选查看未通过原因，等待状态变化后刷新。</span>
          </div>

          <div class="cand-list-head">
            <span>候选无人机</span>
            <span class="cand-list-hint" aria-live="polite">{{ backend }}</span>
          </div>
          <div class="sort-bar" role="radiogroup" aria-label="候选机展示顺序">
            <label v-for="option in sortOptions" :key="option.key">
              <input v-model="mode" class="sr-only" type="radio" name="candidate-sort" :value="option.key" />
              <span>{{ option.label }}</span>
            </label>
          </div>
          <p class="sort-note">{{ mode === 'rank' ? '选择可用无人机后，可在下方人工派单。' : '按裕度从高到低展示，自动派单仍按系统推荐。' }}</p>
          <div class="cand-cards" role="radiogroup" aria-label="候选无人机列表">
            <div
              v-for="c in visibleCandidates"
              :key="c.droneId"
              class="cand-card"
              :class="{ 'is-eligible': c.eligible, 'is-selected': c.eligible && c.droneId === selectedDroneId, 'is-out': !c.eligible }"
              :role="c.eligible ? 'radio' : undefined"
              :aria-checked="c.eligible ? c.droneId === selectedDroneId : undefined"
              :tabindex="c.eligible ? 0 : undefined"
              @click="pick(c)"
              @keydown.enter.prevent="pick(c)"
              @keydown.space.prevent="pick(c)"
            >
              <div class="cc-top">
                <div class="cc-ident">
                  <span class="cc-rank" :class="c.eligible ? 'is-rank' : 'is-out'">{{ c.eligible && c.rank !== null ? `推荐 #${c.rank}` : '未通过' }}</span>
                  <span class="cc-code mono">{{ c.droneCode }}</span>
                  <span class="cc-model">{{ c.model }}</span>
                </div>
                <span v-if="c.eligible" class="cc-radio" :class="{ 'is-on': c.droneId === selectedDroneId }" aria-hidden="true">
                  <el-icon v-if="c.droneId === selectedDroneId"><Check /></el-icon>
                </span>
                <span v-else class="cc-out-mark" aria-hidden="true"><el-icon><WarningFilled /></el-icon></span>
              </div>

              <div class="cc-tags">
                <StatusTag kind="drone" :value="c.status" :label="c.statusLabel" size="sm" />
                <span class="cc-nest">
                  <el-icon><Location /></el-icon>
                  {{ c.nestName }}
                  <span class="cc-nest-state" :class="{ 'is-bad': !c.nestAvailable }">{{ c.nestAvailable ? '机巢启用' : '机巢停用' }}</span>
                </span>
              </div>

              <!-- eligible：硬条件检查全部通过 -->
              <div v-if="c.eligible" class="cc-conds">
                <span class="cc-cond" :class="c.statusReady ? 'is-ok' : 'is-bad'"><el-icon><CircleCheckFilled /></el-icon>状态待命</span>
                <span class="cc-cond" :class="c.nestAvailable ? 'is-ok' : 'is-bad'"><el-icon><CircleCheckFilled /></el-icon>机巢启用</span>
                <span class="cc-cond" :class="c.energyEnough ? 'is-ok' : 'is-bad'"><el-icon><CircleCheckFilled /></el-icon>电量充足</span>
                <span class="cc-cond" :class="c.payloadEnough ? 'is-ok' : 'is-bad'"><el-icon><CircleCheckFilled /></el-icon>载重足够</span>
              </div>
              <!-- 未通过：逐条 reasons -->
              <ul v-else class="cc-reasons">
                <li v-for="(reason, index) in c.reasons" :key="index">
                  <el-icon><WarningFilled /></el-icon>
                  <span>{{ reason }}</span>
                </li>
                <li v-if="!c.reasons || c.reasons.length === 0">
                  <el-icon><WarningFilled /></el-icon>
                  <span>不满足派单硬条件</span>
                </li>
              </ul>

              <!-- 关键指标 -->
              <div class="cc-metrics">
                <div class="cc-metric">
                  <span class="cc-m-label">当前电量</span>
                  <span class="cc-m-value num">{{ c.batteryPercent }}<i>%</i></span>
                  <span class="cc-bar"><i :class="batteryClass(c.batteryPercent)" :style="{ width: `${batteryPercent(c.batteryPercent)}%` }"></i></span>
                </div>
                <div class="cc-metric">
                  <span class="cc-m-label">到店距离</span>
                  <span class="cc-m-value num">{{ c.distanceToPickup }}<i>单位</i></span>
                  <span class="cc-m-sub">机巢 → 取餐点</span>
                </div>
                <div class="cc-metric">
                  <span class="cc-m-label">需求电量</span>
                  <span class="cc-m-value num" :class="c.energyEnough ? '' : 'is-bad-text'">{{ c.requiredEnergy }}<i>%</i></span>
                  <span class="cc-m-sub">含安全余量</span>
                </div>
                <div class="cc-metric">
                  <span class="cc-m-label">载重余量</span>
                  <span class="cc-m-value num" :class="c.payloadEnough ? '' : 'is-bad-text'">{{ c.remainingPayloadGrams }}<i>g</i></span>
                  <span class="cc-m-sub">订单重 {{ c.orderWeightGrams }} g</span>
                </div>
              </div>

              <div class="margin-row num">
                <span :class="{ 'is-bad-text': !c.energyEnough, 'is-sorted': mode === 'battery' }">
                  电量裕度 <b>{{ margin(c, 'battery') }}%</b>
                </span>
                <span :class="{ 'is-bad-text': !c.payloadEnough, 'is-sorted': mode === 'payload' }">
                  载重裕度 <b>{{ margin(c, 'payload') }} g</b>
                </span>
              </div>
              <details class="cc-detail" @click.stop>
                <summary>查看判定明细</summary>
                <dl class="cc-detail-grid">
                  <div><dt>当前载重 / 订单重量</dt><dd>{{ c.currentLoadGrams }} g / {{ c.orderWeightGrams }} g</dd></div>
                  <div><dt>最大载重 / 载重余量</dt><dd>{{ c.maxPayloadGrams }} g / {{ c.remainingPayloadGrams }} g</dd></div>
                  <div><dt>去程距离（机巢→取餐→收货）</dt><dd>{{ c.outboundDistance }}</dd></div>
                  <div><dt>返程距离（收货→机巢）</dt><dd>{{ c.returnDistance }}</dd></div>
                  <div><dt>预计去程耗电</dt><dd>{{ c.estimatedOutboundEnergy }}%</dd></div>
                  <div><dt>预计返程耗电</dt><dd>{{ c.estimatedReturnEnergy }}%</dd></div>
                  <div><dt>需求电量（含安全余量）</dt><dd>{{ c.requiredEnergy }}%</dd></div>
                  <div>
                    <dt>判定结果</dt>
                    <dd :class="c.eligible ? 'is-ok-text' : 'is-bad-text'">{{ c.eligible ? '满足全部硬条件，可派单' : '不满足派单条件' }}</dd>
                  </div>
                </dl>
              </details>
            </div>
          </div>

          <!-- 未通过候选：默认收起，可展开查看逐机原因 -->
          <button
            v-if="ineligibleCandidates.length > 0"
            type="button"
            class="cand-more"
            :aria-expanded="showIneligible"
            @click="showIneligible = !showIneligible"
          >
            <el-icon><WarningFilled /></el-icon>
            <span>{{ showIneligible ? '收起不可派遣无人机' : '展开不可派遣无人机' }}</span>
            <span class="cand-more-hint">{{ ineligibleCandidates.length }} 架</span>
            <el-icon class="cand-more-arrow" :class="{ 'is-open': showIneligible }"><ArrowDown /></el-icon>
          </button>

          <!-- 人工派单 -->
          <div class="cp-manual">
            <div class="cp-manual-info">
              <template v-if="selectedCandidate">
                <span class="cp-manual-label">已选候选</span>
                <span class="cp-manual-code mono">{{ selectedCandidate.droneCode }}</span>
                <span class="cp-manual-meta">
                  {{ selectedCandidate.nestName }} · 到店 {{ selectedCandidate.distanceToPickup }} · 需电 {{ selectedCandidate.requiredEnergy }}%
                </span>
              </template>
              <template v-else>
                <span class="cp-manual-none">尚未选择候选机，请点击上方满足条件的无人机</span>
              </template>
            </div>
            <el-button
              type="primary"
              plain
              class="cp-manual-btn"
              :icon="Promotion"
              :disabled="!selectedCandidate || busy"
              :loading="assignBusy"
              @click="emit('assign')"
            >
              人工派单
            </el-button>
          </div>
        </template>
      </template>
    </div>
  </section>
</template>

<style scoped>
.cand-panel {
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.cp-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 17px 18px 12px;
}
.cp-heading {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}
.cp-icon {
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
.cp-title {
  font-size: 16px;
  font-weight: 750;
  color: var(--wg-ink-900);
  letter-spacing: -0.01em;
  line-height: 1.35;
}
.cp-sub {
  margin-top: 3px;
  font-size: 12px;
  color: var(--wg-ink-500);
  line-height: 1.5;
}
.cp-refresh {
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
.cp-refresh:hover {
  color: var(--wg-teal-700);
  border-color: #c2e5e1;
  background: #f3fbfa;
}
.cp-refresh.is-loading .el-icon {
  animation: wg-spin 0.9s linear infinite;
}
.cp-body {
  padding: 0 16px 16px;
  display: flex;
  flex-direction: column;
  gap: 11px;
}

/* 自动派单按钮 */
.auto-btn {
  display: flex;
  align-items: center;
  gap: 11px;
  width: 100%;
  padding: 11px 13px;
  border: 0;
  border-radius: 14px;
  background: var(--wg-grad-brand);
  color: #fff;
  cursor: pointer;
  text-align: left;
  box-shadow: 0 16px 30px -18px rgba(13, 148, 136, 0.95);
  transition:
    transform 0.18s ease,
    box-shadow 0.18s ease,
    filter 0.18s ease;
  position: relative;
  overflow: hidden;
}
.auto-btn::after {
  content: '';
  position: absolute;
  inset: 0;
  background: radial-gradient(160px 80px at 100% 0%, rgba(255, 255, 255, 0.24), transparent 70%);
  pointer-events: none;
}
.auto-btn:hover:not(:disabled) {
  transform: translateY(-1px);
  box-shadow: 0 20px 34px -18px rgba(13, 148, 136, 0.95);
  filter: brightness(1.03);
}
.auto-btn:active:not(:disabled) {
  transform: translateY(0);
}
.auto-btn:disabled {
  cursor: not-allowed;
  opacity: 0.72;
}
.auto-btn-icon {
  flex: none;
  width: 36px;
  height: 36px;
  border-radius: 11px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 18px;
  background: rgba(255, 255, 255, 0.18);
  border: 1px solid rgba(255, 255, 255, 0.16);
}
.auto-btn-icon .is-spin {
  animation: wg-spin 0.9s linear infinite;
}
.auto-btn-text {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 1px;
}
.auto-btn-text b {
  font-size: 14px;
  font-weight: 700;
  letter-spacing: 0.02em;
  line-height: 1.45;
}
.auto-btn-text small {
  font-size: 12px;
  color: #e3fffa;
  line-height: 1.45;
}
.auto-btn-arrow {
  flex: none;
  font-size: 16px;
  opacity: 0.8;
}

/* 规则 */
.cp-rules {
  padding: 10px 11px;
  border-radius: 12px;
  background: #f6fafc;
  border: 1px solid #eaf1f6;
}
.cp-rules > summary {
  font-size: 13px;
  font-weight: 600;
  color: var(--wg-ink-700);
  cursor: pointer;
}
.cp-rules > :not(summary) {
  margin-top: 8px;
}
.rule-row {
  display: flex;
  align-items: flex-start;
  gap: 7px;
  font-size: 12px;
  line-height: 1.6;
}
.rule-tag {
  flex: none;
  padding: 1px 6px;
  border-radius: 5px;
  background: #e2f4f2;
  color: var(--wg-teal-800);
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 0.03em;
  line-height: 1.7;
  margin-top: 1px;
}
.rule-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}
.rule-chip {
  padding: 0 6px;
  border-radius: 5px;
  background: #fff;
  border: 1px solid #e4edf4;
  color: #506980;
  font-size: 12px;
  font-weight: 600;
  line-height: 1.75;
  white-space: nowrap;
}
.rule-text {
  color: var(--wg-ink-600);
}
.rule-text b {
  font-weight: 700;
  color: var(--wg-teal-700);
}
.rule-details summary {
  font-size: 12px;
  font-weight: 600;
  color: var(--wg-teal-700);
  cursor: pointer;
  user-select: none;
  padding: 1px 0;
  list-style: none;
  display: inline-flex;
  align-items: center;
  gap: 4px;
}
.rule-details summary::-webkit-details-marker {
  display: none;
}
.rule-details summary::before {
  content: '+';
  font-weight: 700;
  font-size: 13px;
  line-height: 1;
}
.rule-details[open] summary::before {
  content: '−';
}
.threshold-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 4px 10px;
  margin-top: 7px;
}
.threshold-grid > div {
  display: flex;
  justify-content: space-between;
  gap: 6px;
  font-size: 12px;
  color: var(--wg-ink-500);
  line-height: 1.7;
}
.threshold-grid b {
  color: var(--wg-ink-800);
  font-weight: 700;
  white-space: nowrap;
}
.threshold-formula {
  margin-top: 6px;
  font-size: 12px;
  line-height: 1.65;
  color: var(--wg-ink-500);
}

/* 概览 */
.cp-overview {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
  padding: 8px 10px;
  border-radius: 11px;
  background: #f4fbfa;
  border: 1px solid #dff2ef;
}
.cp-overview.is-zero {
  background: #fffaf0;
  border-color: #f8ead0;
}
.cp-overview-main {
  display: flex;
  align-items: baseline;
  gap: 7px;
  flex-wrap: wrap;
  font-size: 13px;
  color: var(--wg-ink-600);
}
.cp-overview-text b {
  font-weight: 750;
  color: var(--wg-ink-900);
  font-size: 13px;
}
.cp-overview-text b.is-ok {
  color: var(--wg-teal-700);
}
.cp-overview-text b.is-zero {
  color: #be123c;
}

/* 列表 */
.cand-list-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
  font-size: 14px;
  font-weight: 700;
  color: var(--wg-ink-700);
}
.cand-list-hint {
  font-size: 12px;
  font-weight: 500;
  color: var(--wg-ink-400);
}
.cand-cards {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 284px), 1fr));
  gap: 9px;
}
.cand-card {
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 7px;
  padding: 10px 11px 9px;
  border-radius: 13px;
  border: 1px solid #e7eef5;
  background: #fbfdfe;
  transition:
    border-color 0.18s ease,
    background 0.18s ease,
    box-shadow 0.18s ease;
  min-width: 0;
  outline: none;
}
.cand-card.is-eligible {
  cursor: pointer;
}
.cand-card.is-eligible:hover {
  border-color: #a7ddd7;
  background: #fff;
  box-shadow: 0 14px 28px -24px rgba(13, 148, 136, 0.65);
}
.cand-card.is-eligible:focus-visible {
  border-color: var(--wg-teal-500);
  box-shadow: 0 0 0 3px rgba(20, 184, 166, 0.18);
}
.cand-card.is-selected {
  border-color: #34a99f;
  background: linear-gradient(155deg, #f2fcfb 0%, #ffffff 72%);
  box-shadow:
    0 0 0 2px rgba(20, 184, 166, 0.14),
    0 16px 30px -24px rgba(13, 148, 136, 0.7);
}
.cand-card.is-out {
  background: #fafbfd;
  border-color: #eef2f6;
}
.cc-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}
.cc-ident {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  min-width: 0;
}
.cc-rank {
  flex: none;
  padding: 1px 7px;
  border-radius: 6px;
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 0.02em;
  line-height: 1.7;
  white-space: nowrap;
}
.cc-rank.is-rank {
  color: #fff;
  background: linear-gradient(120deg, #0f9f93, #0c8b9d);
  box-shadow: 0 6px 12px -8px rgba(13, 148, 136, 0.8);
}
.cc-rank.is-out {
  color: #54677c;
  background: #edf2f6;
}
.cc-code {
  font-size: 15px;
  font-weight: 750;
  color: var(--wg-ink-900);
  letter-spacing: 0.01em;
}
.cc-model {
  font-size: 12px;
  color: var(--wg-ink-500);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.cc-radio {
  flex: none;
  width: 20px;
  height: 20px;
  border-radius: 50%;
  border: 1.6px solid #c3d4e0;
  background: #fff;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 13px;
  color: #fff;
  transition: all 0.18s ease;
}
.cc-radio.is-on {
  background: var(--wg-teal-600);
  border-color: var(--wg-teal-600);
  box-shadow: 0 0 0 3px rgba(20, 184, 166, 0.15);
}
.cc-out-mark {
  flex: none;
  color: #c0cbd6;
  font-size: 15px;
  display: inline-flex;
}
.cc-tags {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
}
.cc-nest {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  font-size: 12px;
  color: var(--wg-ink-500);
  line-height: 1.5;
}
.cc-nest .el-icon {
  font-size: 12px;
  color: #8aa3b8;
}
.cc-nest-state {
  color: var(--wg-teal-700);
  font-weight: 600;
}
.cc-nest-state.is-bad {
  color: #be123c;
}

.cc-conds {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 4px;
}
.cc-cond {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  padding: 1px 6px;
  border-radius: 6px;
  font-size: 12px;
  font-weight: 600;
  line-height: 1.75;
  background: #f1f7f6;
  color: #43647a;
}
.cc-cond .el-icon {
  font-size: 12px;
  color: var(--wg-teal-600);
}
.cc-cond.is-bad {
  background: #fff1f3;
  color: #be123c;
}
.cc-cond.is-bad .el-icon {
  color: #e11d48;
}
.cc-reasons {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 7px 8px;
  border-radius: 9px;
  background: #fff7f8;
  border: 1px solid #fde8ec;
}
.cc-reasons li {
  display: flex;
  align-items: flex-start;
  gap: 5px;
  font-size: 12px;
  line-height: 1.55;
  color: #a5283f;
  word-break: break-word;
}
.cc-reasons .el-icon {
  flex: none;
  font-size: 12px;
  margin-top: 2px;
  color: #e35a72;
}

.cc-metrics {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 7px 9px;
}
.cc-metric {
  display: flex;
  flex-direction: column;
  gap: 1px;
  min-width: 0;
  padding: 6px 8px;
  border-radius: 9px;
  background: #f5f9fb;
  border: 1px solid #edf3f7;
}
.cc-m-label {
  font-size: 12px;
  color: var(--wg-ink-500);
  letter-spacing: 0.02em;
  line-height: 1.5;
}
.cc-m-value {
  font-size: 16px;
  font-weight: 700;
  color: var(--wg-ink-900);
  line-height: 1.35;
}
.cc-m-value i {
  font-style: normal;
  font-size: 12px;
  font-weight: 500;
  color: var(--wg-ink-400);
  margin-left: 2px;
}
.cc-m-value.is-bad-text {
  color: #c62342;
}
.cc-m-sub {
  font-size: 12px;
  color: var(--wg-ink-400);
  line-height: 1.5;
}
.cc-bar {
  margin-top: 2px;
  height: 4px;
  border-radius: 99px;
  background: #e6eef3;
  overflow: hidden;
  display: block;
}
.cc-bar i {
  display: block;
  height: 100%;
  border-radius: 99px;
  background: linear-gradient(90deg, #2dd4bf, #0d9488);
}
.cc-bar i.is-mid {
  background: linear-gradient(90deg, #fcd34d, #f59e0b);
}
.cc-bar i.is-low {
  background: linear-gradient(90deg, #fb7185, #ef4444);
}

.cc-detail {
  border-top: 1px dashed #e9eff5;
  padding-top: 6px;
}
.cc-detail summary {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  font-weight: 600;
  color: var(--wg-ink-500);
  cursor: pointer;
  list-style: none;
  user-select: none;
}
.cc-detail summary::-webkit-details-marker {
  display: none;
}
.cc-detail summary::before {
  content: '+';
  font-weight: 700;
  color: var(--wg-teal-700);
}
.cc-detail[open] summary::before {
  content: '−';
}
.cc-detail summary:hover {
  color: var(--wg-teal-700);
}
.cc-detail-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 5px 10px;
  margin: 8px 0 2px;
}
.cc-detail-grid > div {
  min-width: 0;
}
.cc-detail-grid dt {
  font-size: 12px;
  color: var(--wg-ink-400);
  line-height: 1.5;
}
.cc-detail-grid dd {
  margin: 0;
  font-size: 12px;
  font-weight: 600;
  color: var(--wg-ink-700);
  line-height: 1.5;
  word-break: break-word;
}
.is-ok-text {
  color: var(--wg-teal-700) !important;
}
.is-bad-text {
  color: #be123c !important;
}

/* 展开未通过候选 */
.cand-more {
  display: flex;
  align-items: center;
  gap: 6px;
  width: 100%;
  padding: 8px 10px;
  border-radius: 11px;
  border: 1px dashed #dbe7ef;
  background: #f9fcfd;
  color: var(--wg-ink-600);
  font-size: 12px;
  font-weight: 600;
  font-family: inherit;
  cursor: pointer;
  text-align: left;
  transition: all 0.18s ease;
}
.cand-more:hover {
  border-color: #a7ddd7;
  background: #f4fbfa;
  color: var(--wg-teal-800);
}
.cand-more > .el-icon:first-child {
  flex: none;
  font-size: 13px;
  color: #d97706;
}
.cand-more-hint {
  margin-left: auto;
  font-size: 12px;
  font-weight: 500;
  color: var(--wg-ink-400);
  white-space: nowrap;
}
.cand-more-arrow {
  flex: none;
  font-size: 13px;
  color: var(--wg-ink-400);
  transition: transform 0.2s ease;
}
.cand-more-arrow.is-open {
  transform: rotate(180deg);
}

/* 人工派单 */
.cp-manual {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
  padding: 10px 11px;
  border-radius: 12px;
  background: #f6fafc;
  border: 1px solid #e9f0f5;
}
.cp-manual-info {
  flex: 1;
  min-width: 160px;
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 5px;
  font-size: 12px;
  color: var(--wg-ink-600);
  line-height: 1.5;
}
.cp-manual-label {
  font-size: 12px;
  font-weight: 700;
  color: var(--wg-teal-700);
  background: #dcf4f1;
  border-radius: 5px;
  padding: 1px 5px;
}
.cp-manual-code {
  font-size: 13px;
  font-weight: 750;
  color: var(--wg-ink-900);
}
.cp-manual-meta {
  font-size: 12px;
  color: var(--wg-ink-500);
}
.cp-manual-none {
  color: var(--wg-ink-500);
  font-size: 12px;
}
.cp-manual-btn {
  flex: none;
}

/* 骨架 / 提示 */
.cand-skeleton {
  padding: 11px;
  border-radius: 13px;
  background: #fbfdfe;
  border: 1px solid #edf2f7;
}
.cs-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.cs-metrics {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 8px;
  margin-top: 11px;
}
.cp-warn,
.cp-zero-tip {
  font-size: 13px;
  padding: 8px 10px;
}
.cand-empty {
  border: 1px dashed #dbe6ef;
  border-radius: 12px;
}
.soft-pill.is-amber {
  background: #fff5e3;
  color: #b45309;
}

@media (max-width: 767px) {
  .cand-cards {
    grid-template-columns: 1fr;
  }
  .cc-detail-grid {
    grid-template-columns: 1fr;
  }
}
.sort-bar {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  padding: 4px;
  border-radius: 11px;
  background: #edf3f7;
  color: var(--wg-ink-600);
  font-size: 13px;
  font-weight: 550;
  text-align: center;
}
.sort-bar span {
  display: block;
  padding: 6px 0;
  cursor: pointer;
  border-radius: 8px;
}
.sort-bar label:hover span {
  color: var(--wg-teal-700);
}
.sort-bar input:checked + span {
  color: var(--wg-teal-800);
  background: white;
  box-shadow: 0 1px 4px #10243c24;
  font-weight: 700;
}
.sort-bar input:focus-visible + span {
  outline: 2px solid var(--wg-teal-600);
}
.sort-note {
  margin-top: -4px;
  font-size: 12px;
  color: var(--wg-ink-500);
}
.margin-row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 6px;
  font-size: 12px;
  color: var(--wg-ink-700);
}
.margin-row span {
  padding: 5px 2px;
  text-align: center;
  border-radius: 7px;
}
.margin-row .is-sorted {
  background: var(--wg-teal-50);
  color: var(--wg-teal-800);
}
.margin-row b {
  font-size: 13px;
  white-space: nowrap;
}
</style>
