<script setup lang="ts">
/**
 * 管理员 · 机队与机巢（契约 H-01 ~ H-11 / FR-06）
 * - 机巢：分页筛选、新增 / 编辑（含 0–1000 坐标拾取）、启用 / 停用、删除；展示在册无人机与可派单数量
 * - 无人机：分页筛选（状态 / 机巢 / 关键字）、新增 / 编辑档案、删除；运行状态 / 电量 / 载重 / 当前任务只读
 * - 引用冲突、编号重复等错误直接展示后端返回的 message；操作全部二次确认并防重复提交
 */
import { computed, onMounted, onUnmounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  CircleCheck,
  Cpu,
  Delete,
  Edit,
  OfficeBuilding,
  Plus,
  Promotion,
  Refresh,
  RefreshLeft,
  Search,
} from '@element-plus/icons-vue'
import {
  createAdminDrone,
  createAdminNest,
  deleteAdminDrone,
  deleteAdminNest,
  getAdminDrones,
  getAdminNests,
  getErrorMessage,
  updateAdminDrone,
  updateAdminNest,
  updateAdminNestStatus,
  type DroneCreatePayload,
  type DroneQuery,
  type DroneStatus,
  type DroneUpdatePayload,
  type DroneVO,
  type NestPayload,
  type NestStatus,
  type NestVO,
} from '@/api'
import CoordPicker from '@/components/CoordPicker.vue'
import EmptyState from '@/components/EmptyState.vue'
import ErrorState from '@/components/ErrorState.vue'
import PageHeader from '@/components/PageHeader.vue'
import PaginationBar from '@/components/PaginationBar.vue'
import StatCard from '@/components/StatCard.vue'
import StatusTag from '@/components/StatusTag.vue'
import {
  DRONE_STATUS_OPTIONS,
  NEST_STATUS_OPTIONS,
} from '@/utils/constants'
import { formatDateTime } from '@/utils/format'

const route = useRoute()
const tab = ref<'nests' | 'drones'>(route.query.tab === 'drones' ? 'drones' : 'nests')

/* ------------------------------ 汇总计数与机巢选项 ------------------------------ */
const allNests = ref<NestVO[]>([])
const countsLoading = ref(false)
const fleetCounts = reactive({ nests: 0, enabled: 0, drones: 0, standby: 0 })

async function loadFleetCounts(): Promise<void> {
  countsLoading.value = true
  try {
    const [nestsRes, dronesRes, standbyRes] = await Promise.allSettled([
      getAdminNests({ page: 1, size: 100 }, { silent: true }),
      getAdminDrones({ page: 1, size: 1 }, { silent: true }),
      getAdminDrones({ page: 1, size: 1, status: 'STANDBY' }, { silent: true }),
    ])
    if (nestsRes.status === 'fulfilled') {
      allNests.value = nestsRes.value.items
      fleetCounts.nests = nestsRes.value.total
      fleetCounts.enabled = nestsRes.value.items.filter((item) => item.status === 'ENABLED').length
    }
    if (dronesRes.status === 'fulfilled') fleetCounts.drones = dronesRes.value.total
    if (standbyRes.status === 'fulfilled') fleetCounts.standby = standbyRes.value.total
  } finally {
    countsLoading.value = false
  }
}

/* ------------------------------ 机巢列表 ------------------------------ */
const nestItems = ref<NestVO[]>([])
const nestTotal = ref(0)
const nestPage = ref(1)
const nestSize = ref(10)
const nestLoading = ref(false)
const nestError = ref('')
let nestSeq = 0
const nestFilters = reactive<{ keyword: string; status: NestStatus | '' }>({ keyword: '', status: '' })
const nestApplied = reactive<{ keyword: string; status: NestStatus | '' }>({ keyword: '', status: '' })

async function loadNestList(silent = false, allowFallback = true): Promise<void> {
  const seq = ++nestSeq
  if (!silent) nestLoading.value = true
  try {
    const res = await getAdminNests(
      {
        page: nestPage.value,
        size: nestSize.value,
        keyword: nestApplied.keyword.trim() || undefined,
        status: nestApplied.status || undefined,
      },
      { silent: true },
    )
    if (seq !== nestSeq) return
    if (res.items.length === 0 && res.total > 0 && nestPage.value > 1 && allowFallback) {
      nestPage.value = Math.min(nestPage.value - 1, res.pages || 1)
      void loadNestList(silent, false)
      return
    }
    nestItems.value = res.items
    nestTotal.value = res.total
    nestError.value = ''
  } catch (err) {
    if (seq !== nestSeq) return
    nestError.value = getErrorMessage(err, '机巢列表加载失败，请稍后重试')
  } finally {
    if (seq === nestSeq) nestLoading.value = false
  }
}

function searchNests(): void {
  nestApplied.keyword = nestFilters.keyword.trim()
  nestApplied.status = nestFilters.status
  nestPage.value = 1
  void loadNestList()
}

function resetNestFilters(): void {
  nestFilters.keyword = ''
  nestFilters.status = ''
  nestApplied.keyword = ''
  nestApplied.status = ''
  nestPage.value = 1
  void loadNestList()
}

function handleNestPage(payload: { page: number; size: number }): void {
  nestPage.value = payload.page
  nestSize.value = payload.size
  void loadNestList()
}

/* ------------------------------ 无人机列表 ------------------------------ */
const droneItems = ref<DroneVO[]>([])
const droneTotal = ref(0)
const dronePage = ref(1)
const droneSize = ref(10)
const droneLoading = ref(false)
const droneError = ref('')
let droneSeq = 0
const droneFilters = reactive<{ keyword: string; status: DroneStatus | ''; nestId: number | '' }>({ keyword: '', status: '', nestId: '' })
const droneApplied = reactive<{ keyword: string; status: DroneStatus | ''; nestId: number | '' }>({ keyword: '', status: '', nestId: '' })

async function loadDroneList(silent = false, allowFallback = true): Promise<void> {
  const seq = ++droneSeq
  if (!silent) droneLoading.value = true
  try {
    const query: DroneQuery = {
      page: dronePage.value,
      size: droneSize.value,
      keyword: droneApplied.keyword.trim() || undefined,
      status: droneApplied.status || undefined,
      nestId: droneApplied.nestId === '' ? undefined : droneApplied.nestId,
    }
    const res = await getAdminDrones(query, { silent: true })
    if (seq !== droneSeq) return
    if (res.items.length === 0 && res.total > 0 && dronePage.value > 1 && allowFallback) {
      dronePage.value = Math.min(dronePage.value - 1, res.pages || 1)
      void loadDroneList(silent, false)
      return
    }
    droneItems.value = res.items
    droneTotal.value = res.total
    droneError.value = ''
  } catch (err) {
    if (seq !== droneSeq) return
    droneError.value = getErrorMessage(err, '无人机列表加载失败，请稍后重试')
  } finally {
    if (seq === droneSeq) droneLoading.value = false
  }
}

function searchDrones(): void {
  droneApplied.keyword = droneFilters.keyword.trim()
  droneApplied.status = droneFilters.status
  droneApplied.nestId = droneFilters.nestId
  dronePage.value = 1
  void loadDroneList()
}

function resetDroneFilters(): void {
  droneFilters.keyword = ''
  droneFilters.status = ''
  droneFilters.nestId = ''
  droneApplied.keyword = ''
  droneApplied.status = ''
  droneApplied.nestId = ''
  dronePage.value = 1
  void loadDroneList()
}

function handleDronePage(payload: { page: number; size: number }): void {
  dronePage.value = payload.page
  droneSize.value = payload.size
  void loadDroneList()
}

/* ------------------------------ 刷新与切换 ------------------------------ */
function refreshCurrent(): void {
  if (tab.value === 'nests') void loadNestList()
  else void loadDroneList()
  void loadFleetCounts()
}

function switchTab(next: 'nests' | 'drones'): void {
  tab.value = next
}

async function refreshAfterNestChange(): Promise<void> {
  await Promise.all([loadNestList(true), loadDroneList(true), loadFleetCounts()])
}

async function refreshAfterDroneChange(): Promise<void> {
  await Promise.all([loadDroneList(true), loadNestList(true), loadFleetCounts()])
}

/* ------------------------------ 机巢行操作 ------------------------------ */
const nestBusyId = ref<number | null>(null)

async function toggleNest(row: NestVO): Promise<void> {
  if (nestBusyId.value !== null) return
  const next: NestStatus = row.status === 'ENABLED' ? 'DISABLED' : 'ENABLED'
  const enabling = next === 'ENABLED'
  try {
    await ElMessageBox.confirm(
      enabling
        ? `启用「${row.name}」后，其下待命无人机将重新满足派单硬条件（机巢启用）。`
        : `停用「${row.name}」后，其下所有无人机将不再满足派单硬条件（机巢启用），正在执行的任务不受影响。`,
      enabling ? '启用机巢' : '停用机巢',
      { confirmButtonText: enabling ? '确认启用' : '确认停用', cancelButtonText: '取消', type: 'warning' },
    )
  } catch {
    return
  }
  nestBusyId.value = row.id
  try {
    await updateAdminNestStatus(row.id, next)
    ElMessage.success(`机巢「${row.name}」已${enabling ? '启用' : '停用'}`)
    await refreshAfterNestChange()
  } catch {
    // 后端错误（如 70000 机巢不存在）由统一响应拦截器以中文 message 提示
  } finally {
    nestBusyId.value = null
  }
}

async function removeNest(row: NestVO): Promise<void> {
  if (nestBusyId.value !== null) return
  try {
    await ElMessageBox.confirm(
      `确认删除机巢「${row.name}」？\n\n仅当机巢下没有任何关联无人机与配送任务引用时可删除；删除后不可恢复。`,
      '删除机巢',
      { confirmButtonText: '确认删除', cancelButtonText: '取消', type: 'warning' },
    )
  } catch {
    return
  }
  nestBusyId.value = row.id
  try {
    await deleteAdminNest(row.id)
    ElMessage.success(`已删除机巢「${row.name}」`)
    await refreshAfterNestChange()
  } catch {
    // 引用冲突 70003 等后端原因由拦截器提示
  } finally {
    nestBusyId.value = null
  }
}

/* ------------------------------ 无人机行操作 ------------------------------ */
const droneBusyId = ref<number | null>(null)

async function removeDrone(row: DroneVO): Promise<void> {
  if (droneBusyId.value !== null) return
  try {
    await ElMessageBox.confirm(
      `确认删除无人机「${row.code}」？\n\n存在任何配送任务历史的无人机不可删除（后端将返回 70012 原因）；删除后不可恢复。`,
      '删除无人机',
      { confirmButtonText: '确认删除', cancelButtonText: '取消', type: 'warning' },
    )
  } catch {
    return
  }
  droneBusyId.value = row.id
  try {
    await deleteAdminDrone(row.id)
    ElMessage.success(`已删除无人机「${row.code}」`)
    await refreshAfterDroneChange()
  } catch {
    // 任务引用冲突等后端原因由拦截器提示
  } finally {
    droneBusyId.value = null
  }
}

/* ------------------------------ 机巢新增 / 编辑弹窗 ------------------------------ */
const nestDialog = reactive({
  visible: false,
  mode: 'create' as 'create' | 'edit',
  submitting: false,
  error: '',
  form: {
    id: 0,
    code: '',
    name: '',
    locationName: '',
    x: 500,
    y: 500,
    capacity: 4,
    status: 'ENABLED' as NestStatus,
    remark: '',
  },
})

function openNestCreate(): void {
  nestDialog.mode = 'create'
  nestDialog.error = ''
  nestDialog.submitting = false
  Object.assign(nestDialog.form, {
    id: 0,
    code: '',
    name: '',
    locationName: '',
    x: 500,
    y: 500,
    capacity: 4,
    status: 'ENABLED' as NestStatus,
    remark: '',
  })
  nestDialog.visible = true
}

function openNestEdit(row: NestVO): void {
  nestDialog.mode = 'edit'
  nestDialog.error = ''
  nestDialog.submitting = false
  Object.assign(nestDialog.form, {
    id: row.id,
    code: row.code,
    name: row.name,
    locationName: row.locationName,
    x: row.x,
    y: row.y,
    capacity: row.capacity,
    status: row.status,
    remark: row.remark || '',
  })
  nestDialog.visible = true
}

function validateNestForm(): string {
  const f = nestDialog.form
  const code = f.code.trim()
  const name = f.name.trim()
  const locationName = f.locationName.trim()
  if (!code) return '请输入机巢编号'
  if (code.length > 30) return '机巢编号不能超过 30 个字符'
  if (!name) return '请输入机巢名称'
  if (name.length > 30) return '机巢名称不能超过 30 个字符'
  if (!locationName) return '请输入位置名称（如：东区食堂屋顶）'
  if (locationName.length > 60) return '位置名称不能超过 60 个字符'
  if (!Number.isFinite(f.capacity) || f.capacity < 1 || f.capacity > 20 || !Number.isInteger(f.capacity)) return '容量须为 1–20 的整数'
  if (!Number.isFinite(f.x) || f.x < 0 || f.x > 1000) return 'X 坐标须在 0–1000 之间'
  if (!Number.isFinite(f.y) || f.y < 0 || f.y > 1000) return 'Y 坐标须在 0–1000 之间'
  if (f.remark.length > 200) return '备注不能超过 200 个字符'
  return ''
}

async function submitNest(): Promise<void> {
  if (nestDialog.submitting) return
  const message = validateNestForm()
  if (message) {
    nestDialog.error = message
    return
  }
  const f = nestDialog.form
  const payload: NestPayload = {
    code: f.code.trim(),
    name: f.name.trim(),
    locationName: f.locationName.trim(),
    x: Math.round(f.x * 100) / 100,
    y: Math.round(f.y * 100) / 100,
    capacity: f.capacity,
    status: f.status,
    remark: f.remark.trim() || undefined,
  }
  nestDialog.submitting = true
  nestDialog.error = ''
  try {
    if (nestDialog.mode === 'create') {
      await createAdminNest(payload, { silent: true })
      ElMessage.success(`机巢「${payload.name}」已创建`)
      nestPage.value = 1
    } else {
      await updateAdminNest(f.id, payload, { silent: true })
      ElMessage.success(`机巢「${payload.name}」已更新`)
    }
    nestDialog.visible = false
    await refreshAfterNestChange()
  } catch (err) {
    nestDialog.error = getErrorMessage(err, nestDialog.mode === 'create' ? '新增机巢失败，请稍后重试' : '保存机巢失败，请稍后重试')
  } finally {
    nestDialog.submitting = false
  }
}

function handleNestDialogClose(done: () => void): void {
  if (nestDialog.submitting) return
  done()
}

/* ------------------------------ 无人机新增 / 编辑弹窗 ------------------------------ */
const droneDialog = reactive({
  visible: false,
  mode: 'create' as 'create' | 'edit',
  submitting: false,
  error: '',
  editStatus: '' as DroneStatus | '',
  form: {
    id: 0,
    code: '',
    model: '',
    nestId: null as number | null,
    maxPayloadGrams: 1500,
    ratedEnduranceMinutes: 30 as number | null,
    energyPer100Units: 2.5 as number | null,
    initialBatteryPercent: 80,
    remark: '',
  },
})

const nestNameMap = computed(() => {
  const map: Record<number, NestVO> = {}
  for (const nest of allNests.value) map[nest.id] = nest
  return map
})

const editNestLocked = computed(() => droneDialog.mode === 'edit' && droneDialog.editStatus !== 'STANDBY')

function openDroneCreate(): void {
  droneDialog.mode = 'create'
  droneDialog.error = ''
  droneDialog.submitting = false
  droneDialog.editStatus = ''
  Object.assign(droneDialog.form, {
    id: 0,
    code: '',
    model: '',
    nestId: null,
    maxPayloadGrams: 1500,
    ratedEnduranceMinutes: 30,
    energyPer100Units: 2.5,
    initialBatteryPercent: 80,
    remark: '',
  })
  droneDialog.visible = true
}

function openDroneEdit(row: DroneVO): void {
  droneDialog.mode = 'edit'
  droneDialog.error = ''
  droneDialog.submitting = false
  droneDialog.editStatus = row.status
  Object.assign(droneDialog.form, {
    id: row.id,
    code: row.code,
    model: row.model,
    nestId: row.nestId,
    maxPayloadGrams: row.maxPayloadGrams,
    ratedEnduranceMinutes: row.ratedEnduranceMinutes,
    energyPer100Units: row.energyPer100Units,
    initialBatteryPercent: row.batteryPercent,
    remark: row.remark || '',
  })
  droneDialog.visible = true
}

function validateDroneForm(): string {
  const f = droneDialog.form
  if (droneDialog.mode === 'create') {
    if (!f.code.trim()) return '请输入无人机编号（如 DRN-008）'
    if (f.code.trim().length > 30) return '无人机编号不能超过 30 个字符'
  }
  if (!f.model.trim()) return '请输入无人机型号'
  if (f.model.trim().length > 40) return '型号不能超过 40 个字符'
  if (typeof f.nestId !== 'number' || !Number.isFinite(f.nestId)) return '请选择所属机巢'
  if (!Number.isFinite(f.maxPayloadGrams) || f.maxPayloadGrams <= 0) return '最大载重须大于 0（单位 g）'
  if (!Number.isInteger(f.maxPayloadGrams)) return '最大载重须为整数（单位 g）'
  if (f.maxPayloadGrams > 50000) return '最大载重不能超过 50000 g'
  if (droneDialog.mode === 'create') {
    if (!Number.isFinite(f.initialBatteryPercent) || f.initialBatteryPercent < 0 || f.initialBatteryPercent > 100) return '初始电量须在 0–100 之间'
  }
  if (f.ratedEnduranceMinutes !== null && (!Number.isFinite(f.ratedEnduranceMinutes) || f.ratedEnduranceMinutes <= 0 || f.ratedEnduranceMinutes > 600)) {
    return '额定续航须为 0–600 分钟之间的正数（选填）'
  }
  if (f.energyPer100Units !== null && (!Number.isFinite(f.energyPer100Units) || f.energyPer100Units <= 0 || f.energyPer100Units > 100)) {
    return '单位耗电须为 0–100 之间的正数（选填）'
  }
  if (f.remark.length > 200) return '备注不能超过 200 个字符'
  return ''
}

async function submitDrone(): Promise<void> {
  if (droneDialog.submitting) return
  const message = validateDroneForm()
  if (message) {
    droneDialog.error = message
    return
  }
  const f = droneDialog.form
  droneDialog.submitting = true
  droneDialog.error = ''
  try {
    if (droneDialog.mode === 'create') {
      const payload: DroneCreatePayload = {
        code: f.code.trim(),
        model: f.model.trim(),
        nestId: f.nestId as number,
        maxPayloadGrams: f.maxPayloadGrams,
        initialBatteryPercent: f.initialBatteryPercent,
        remark: f.remark.trim() || undefined,
      }
      if (f.ratedEnduranceMinutes !== null) payload.ratedEnduranceMinutes = f.ratedEnduranceMinutes
      if (f.energyPer100Units !== null) payload.energyPer100Units = f.energyPer100Units
      await createAdminDrone(payload, { silent: true })
      ElMessage.success(`无人机「${payload.code}」档案已创建，初始状态为待命`)
      dronePage.value = 1
      tab.value = 'drones'
    } else {
      const payload: DroneUpdatePayload = {
        model: f.model.trim(),
        nestId: f.nestId as number,
        maxPayloadGrams: f.maxPayloadGrams,
        remark: f.remark.trim() || undefined,
      }
      if (f.ratedEnduranceMinutes !== null) payload.ratedEnduranceMinutes = f.ratedEnduranceMinutes
      if (f.energyPer100Units !== null) payload.energyPer100Units = f.energyPer100Units
      await updateAdminDrone(f.id, payload, { silent: true })
      ElMessage.success(`无人机「${f.code}」档案已更新`)
    }
    droneDialog.visible = false
    await refreshAfterDroneChange()
  } catch (err) {
    droneDialog.error = getErrorMessage(err, droneDialog.mode === 'create' ? '新增无人机失败，请稍后重试' : '保存无人机失败，请稍后重试')
  } finally {
    droneDialog.submitting = false
  }
}

function handleDroneDialogClose(done: () => void): void {
  if (droneDialog.submitting) return
  done()
}

function openPrimaryCreate(): void {
  if (tab.value === 'nests') openNestCreate()
  else openDroneCreate()
}

let fleetTimer: number | undefined
onMounted(() => {
  void loadFleetCounts()
  void loadNestList()
  void loadDroneList()
  fleetTimer = window.setInterval(() => {
    if (document.hidden || droneDialog.visible || nestDialog.visible) return
    void loadFleetCounts()
    void loadDroneList(true)
  }, 5000)
})
onUnmounted(() => window.clearInterval(fleetTimer))
</script>

<template>
  <div class="page fleet-page">
    <PageHeader
      eyebrow="FLEET & NESTS · 机队与机巢"
      title="机队与机巢"
      description="管理机巢起降点与无人机档案。运行状态、电量、当前载重与任务由派单和状态机维护，普通编辑不会改运行态。"
    >
      <template #actions>
        <el-button :icon="Refresh" :loading="tab === 'nests' ? nestLoading : droneLoading" @click="refreshCurrent">刷新</el-button>
        <el-button type="primary" :icon="Plus" @click="openPrimaryCreate">{{ tab === 'nests' ? '新增机巢' : '新增无人机' }}</el-button>
      </template>
    </PageHeader>

    <div class="fleet-stats">
      <StatCard label="机巢总数" :value="String(fleetCounts.nests)" suffix="座" hint="含已停用机巢" :icon="OfficeBuilding" tone="teal" :loading="countsLoading" />
      <StatCard label="启用中机巢" :value="String(fleetCounts.enabled)" suffix="座" hint="停用机巢内无人机不满足派单条件" :icon="CircleCheck" tone="emerald" :loading="countsLoading" />
      <StatCard label="无人机总数" :value="String(fleetCounts.drones)" suffix="架" hint="全部档案（含运行中 / 充电）" :icon="Cpu" tone="indigo" :loading="countsLoading" />
      <StatCard label="待命无人机" :value="String(fleetCounts.standby)" suffix="架" hint="待命状态 · 含停用机巢内待命机" :icon="Promotion" tone="amber" :loading="countsLoading" />
    </div>

    <!-- 切换页签 -->
    <div class="fleet-tabs" role="tablist" aria-label="机队与机巢分类">
      <button type="button" role="tab" class="fleet-tab" :class="{ 'is-active': tab === 'nests' }" :aria-selected="tab === 'nests'" @click="switchTab('nests')">
        <span class="ft-icon" aria-hidden="true"><el-icon><OfficeBuilding /></el-icon></span>
        <span class="ft-text">
          <span class="ft-title">机巢管理<span class="ft-count num">{{ fleetCounts.nests }}</span></span>
          <span class="ft-desc">起降点档案 · 容量与坐标 · 启用 / 停用</span>
        </span>
      </button>
      <button type="button" role="tab" class="fleet-tab" :class="{ 'is-active': tab === 'drones' }" :aria-selected="tab === 'drones'" @click="switchTab('drones')">
        <span class="ft-icon" aria-hidden="true"><el-icon><Cpu /></el-icon></span>
        <span class="ft-text">
          <span class="ft-title">无人机机队<span class="ft-count num">{{ fleetCounts.drones }}</span></span>
          <span class="ft-desc">档案 · 机型载重 · 运行状态只读</span>
        </span>
      </button>
    </div>

    <!-- ================= 机巢管理 ================= -->
    <section v-if="tab === 'nests'" class="surface-card fleet-list-card">
      <div class="fleet-toolbar">
        <div class="filter-bar">
          <el-input v-model="nestFilters.keyword" class="filter-grow" placeholder="搜索机巢名称 / 编号 / 位置" :prefix-icon="Search" clearable @keyup.enter="searchNests" @clear="searchNests" />
          <el-select v-model="nestFilters.status" class="filter-select" placeholder="启用状态" @change="searchNests">
            <el-option label="全部状态" value="" />
            <el-option v-for="opt in NEST_STATUS_OPTIONS" :key="opt.value" :label="opt.label" :value="opt.value" />
          </el-select>
          <el-button type="primary" :icon="Search" @click="searchNests">查询</el-button>
          <el-button :icon="RefreshLeft" @click="resetNestFilters">重置</el-button>
          <span class="filter-spacer"></span>
          <span class="filter-summary">共 <b class="num">{{ nestTotal }}</b> 座机巢</span>
        </div>

        <div class="inline-alert is-info fleet-hint">
          <el-icon><OfficeBuilding /></el-icon>
          <span>机巢停用后，其下无人机不满足「机巢启用」硬条件；删除机巢前需先移除其下无人机，且不可存在配送任务引用。</span>
        </div>

        <div v-if="nestError && nestItems.length > 0" class="inline-alert is-warn fleet-inline-warn">
          <span>{{ nestError }}</span>
          <button type="button" class="link-text" @click="loadNestList()">重试</button>
        </div>

        <el-table v-loading="nestLoading" :data="nestItems" row-key="id" class="fleet-table">
          <el-table-column label="机巢" min-width="210">
            <template #default="{ row }">
              <div class="cell-with-icon">
                <span class="nest-ico" :class="{ 'is-off': row.status !== 'ENABLED' }" aria-hidden="true"><el-icon><OfficeBuilding /></el-icon></span>
                <div class="cell-stack">
                  <span class="cell-strong">{{ row.name }}</span>
                  <span class="cell-sub"><span class="mono">{{ row.code }}</span> · {{ row.locationName }}</span>
                </div>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="示意坐标" min-width="120">
            <template #default="{ row }">
              <div class="cell-stack">
                <span class="cell-strong mono">({{ Math.round(row.x * 100) / 100 }}, {{ Math.round(row.y * 100) / 100 }})</span>
                <span class="cell-sub">0–1000 归一化坐标</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="容量 / 无人机" min-width="160">
            <template #default="{ row }">
              <div class="cell-stack">
                <span class="cell-strong">容量 {{ row.capacity }} 架 · 在册 {{ row.droneCount }} 架</span>
                <span class="nest-avail">
                  <span class="soft-pill" :class="row.availableDroneCount > 0 ? 'is-teal' : ''">可派单 {{ row.availableDroneCount }} 架</span>
                  <span class="cell-sub">待命 {{ row.availableDroneCount }} / 容量 {{ row.capacity }}</span>
                </span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="状态" min-width="88">
            <template #default="{ row }">
              <StatusTag kind="nest" :value="row.status" :label="row.statusLabel" />
            </template>
          </el-table-column>
          <el-table-column label="备注" min-width="134">
            <template #default="{ row }">
              <span class="cell-remark" :title="row.remark || ''">{{ row.remark || '—' }}</span>
            </template>
          </el-table-column>
          <el-table-column label="更新时间" min-width="104">
            <template #default="{ row }">
              <span class="cell-sub num">{{ formatDateTime(row.updatedAt, 'short') }}</span>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="200" fixed="right">
            <template #default="{ row }">
              <div class="row-actions">
                <button type="button" class="text-action" :disabled="nestBusyId === row.id" @click="openNestEdit(row as NestVO)">
                  <el-icon><Edit /></el-icon>编辑
                </button>
                <button type="button" class="text-action" :class="row.status === 'ENABLED' ? 'is-warn' : ''" :disabled="nestBusyId === row.id" @click="toggleNest(row as NestVO)">
                  {{ nestBusyId === row.id ? '处理中…' : row.status === 'ENABLED' ? '停用' : '启用' }}
                </button>
                <button type="button" class="text-action is-danger" :disabled="nestBusyId === row.id" @click="removeNest(row as NestVO)">
                  <el-icon><Delete /></el-icon>删除
                </button>
              </div>
            </template>
          </el-table-column>

          <template #empty>
            <ErrorState v-if="nestError" compact title="机巢列表加载失败" :message="nestError" :retrying="nestLoading" @retry="loadNestList()" />
            <EmptyState
              v-else
              compact
              :title="nestApplied.keyword || nestApplied.status ? '没有符合条件的机巢' : '暂无机巢'"
              :description="nestApplied.keyword || nestApplied.status ? '可以尝试调整关键字或状态筛选，或重置后重新查询。' : '新增一个机巢起降点后，即可为它添加无人机并参与派单。'"
            >
              <el-button v-if="nestApplied.keyword || nestApplied.status" size="small" @click="resetNestFilters">重置筛选</el-button>
              <el-button v-else type="primary" plain size="small" :icon="Plus" @click="openNestCreate">新增机巢</el-button>
            </EmptyState>
          </template>
        </el-table>

        <PaginationBar :page="nestPage" :size="nestSize" :total="nestTotal" unit="座" @change="handleNestPage" />
      </div>
    </section>

    <!-- ================= 无人机机队 ================= -->
    <section v-else class="surface-card fleet-list-card">
      <div class="fleet-toolbar">
        <div class="filter-bar">
          <el-input v-model="droneFilters.keyword" class="filter-grow" placeholder="搜索编号 / 型号 / 备注" :prefix-icon="Search" clearable @keyup.enter="searchDrones" @clear="searchDrones" />
          <el-select v-model="droneFilters.status" class="filter-select" placeholder="运行状态" @change="searchDrones">
            <el-option label="全部运行状态" value="" />
            <el-option v-for="opt in DRONE_STATUS_OPTIONS" :key="opt.value" :label="opt.label" :value="opt.value" />
          </el-select>
          <el-select v-model="droneFilters.nestId" class="filter-select filter-select-wide" placeholder="所属机巢" clearable @change="searchDrones">
            <el-option v-for="nest in allNests" :key="nest.id" :label="`${nest.name}（${nest.code}）`" :value="nest.id" />
          </el-select>
          <el-button type="primary" :icon="Search" @click="searchDrones">查询</el-button>
          <el-button :icon="RefreshLeft" @click="resetDroneFilters">重置</el-button>
          <span class="filter-spacer"></span>
          <span class="filter-summary">共 <b class="num">{{ droneTotal }}</b> 架无人机</span>
        </div>

        <div class="inline-alert is-info fleet-hint">
          <el-icon><Cpu /></el-icon>
          <span><strong>运行态只读：</strong>无人机状态、电量、当前载重与当前任务由派单 / 手动推进 / 充电完成等状态机动作维护，普通编辑不会修改这些字段；非待命状态的无人机不可更换所属机巢。</span>
        </div>

        <div v-if="droneError && droneItems.length > 0" class="inline-alert is-warn fleet-inline-warn">
          <span>{{ droneError }}</span>
          <button type="button" class="link-text" @click="loadDroneList()">重试</button>
        </div>

        <el-table v-loading="droneLoading" :data="droneItems" row-key="id" class="fleet-table">
          <el-table-column label="无人机" min-width="176">
            <template #default="{ row }">
              <div class="cell-stack">
                <span class="drone-code mono">{{ row.code }}</span>
                <span class="cell-sub">{{ row.model }} · {{ row.remark || '暂无备注' }}</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="所属机巢" min-width="150">
            <template #default="{ row }">
              <div class="cell-stack">
                <span class="cell-strong">{{ row.nestName }}</span>
                <span class="cell-sub">{{ nestNameMap[row.nestId]?.code || '—' }}</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="运行状态" min-width="106">
            <template #default="{ row }">
              <StatusTag kind="drone" :value="row.status" :label="row.statusLabel" />
            </template>
          </el-table-column>
          <el-table-column label="电量" min-width="138">
            <template #default="{ row }">
              <div class="battery-cell">
                <div class="battery-head">
                  <span class="battery-num num">{{ row.batteryPercent }}%</span>
                  <span class="battery-track">
                    <span
                      class="battery-fill"
                      :class="row.batteryPercent < 30 ? 'is-low' : row.batteryPercent < 60 ? 'is-mid' : 'is-good'"
                      :style="{ width: `${Math.max(0, Math.min(100, row.batteryPercent))}%` }"
                    ></span>
                  </span>
                </div>
                <span class="cell-sub">最大载重 {{ row.maxPayloadGrams }} g</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="当前载重" min-width="112">
            <template #default="{ row }">
              <div class="cell-stack">
                <span class="cell-strong num">{{ row.currentLoadGrams }} / {{ row.maxPayloadGrams }} g</span>
                <span class="cell-sub">余量 {{ row.remainingPayloadGrams }} g</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="当前任务" min-width="164">
            <template #default="{ row }">
              <div v-if="row.currentOrderNo" class="cell-stack">
                <span class="cell-strong mono">{{ row.currentOrderNo }}</span>
                <span class="cell-sub">
                  <StatusTag v-if="row.currentTaskStatus" kind="task" :value="row.currentTaskStatus" size="sm" :dot="false" />
                  <span class="mono"> #{{ row.currentTaskId ?? '—' }}</span>
                </span>
              </div>
              <span v-else class="cell-empty">空闲 · 无当前任务</span>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="150" fixed="right">
            <template #default="{ row }">
              <div class="row-actions">
                <button type="button" class="text-action" :disabled="droneBusyId === row.id" @click="openDroneEdit(row as DroneVO)">
                  <el-icon><Edit /></el-icon>编辑
                </button>
                <button type="button" class="text-action is-danger" :disabled="droneBusyId === row.id" @click="removeDrone(row as DroneVO)">
                  <el-icon><Delete /></el-icon>删除
                </button>
              </div>
            </template>
          </el-table-column>

          <template #empty>
            <ErrorState v-if="droneError" compact title="无人机列表加载失败" :message="droneError" :retrying="droneLoading" @retry="loadDroneList()" />
            <EmptyState
              v-else
              compact
              :title="droneApplied.keyword || droneApplied.status || droneApplied.nestId !== '' ? '没有符合条件的无人机' : '暂无无人机档案'"
              :description="droneApplied.keyword || droneApplied.status || droneApplied.nestId !== '' ? '可以尝试调整关键字、运行状态或机巢筛选，或重置后重新查询。' : '新增无人机档案后，初始状态为待命，可参与订单派单。'"
            >
              <el-button v-if="droneApplied.keyword || droneApplied.status || droneApplied.nestId !== ''" size="small" @click="resetDroneFilters">重置筛选</el-button>
              <el-button v-else type="primary" plain size="small" :icon="Plus" @click="openDroneCreate">新增无人机</el-button>
            </EmptyState>
          </template>
        </el-table>

        <PaginationBar :page="dronePage" :size="droneSize" :total="droneTotal" unit="架" @change="handleDronePage" />
      </div>
    </section>

    <!-- ================= 机巢弹窗 ================= -->
    <el-dialog
      v-model="nestDialog.visible"
      :title="nestDialog.mode === 'create' ? '新增机巢' : '编辑机巢'"
      width="680px"
      :close-on-click-modal="false"
      :before-close="handleNestDialogClose"
      append-to-body
    >
      <div class="fleet-dialog">
        <div v-if="nestDialog.error" class="inline-alert is-danger dialog-error" role="alert">
          <el-icon><RefreshLeft /></el-icon><span>{{ nestDialog.error }}</span>
        </div>
        <el-form label-position="top" @submit.prevent="submitNest">
          <div class="form-grid">
            <el-form-item label="机巢编号" required>
              <el-input v-model="nestDialog.form.code" placeholder="如 NEST-EAST-02" maxlength="30" :disabled="nestDialog.submitting" />
            </el-form-item>
            <el-form-item label="机巢名称" required>
              <el-input v-model="nestDialog.form.name" placeholder="如 东区起飞点" maxlength="30" :disabled="nestDialog.submitting" />
            </el-form-item>
            <el-form-item label="位置名称" required class="span-2">
              <el-input v-model="nestDialog.form.locationName" placeholder="如 东区食堂屋顶机巢" maxlength="60" :disabled="nestDialog.submitting" />
            </el-form-item>
            <el-form-item label="容量（1–20 架）" required>
              <el-input-number v-model="nestDialog.form.capacity" :min="1" :max="20" :step="1" :precision="0" controls-position="right" :disabled="nestDialog.submitting" />
            </el-form-item>
            <el-form-item label="启用状态">
              <el-select v-model="nestDialog.form.status" :disabled="nestDialog.submitting">
                <el-option v-for="opt in NEST_STATUS_OPTIONS" :key="opt.value" :label="opt.label" :value="opt.value" />
              </el-select>
            </el-form-item>
            <el-form-item label="取餐 / 起降点示意坐标" class="span-2">
              <CoordPicker
                :x="nestDialog.form.x"
                :y="nestDialog.form.y"
                :disabled="nestDialog.submitting"
                @update:x="nestDialog.form.x = $event"
                @update:y="nestDialog.form.y = $event"
              />
            </el-form-item>
            <el-form-item label="备注（选填）" class="span-2">
              <el-input v-model="nestDialog.form.remark" type="textarea" :rows="2" maxlength="200" show-word-limit placeholder="例如：服务东区食堂及周边宿舍，演示主用机巢。" :disabled="nestDialog.submitting" />
            </el-form-item>
          </div>
        </el-form>
        <p class="dialog-note">机巢编号与名称全局唯一；启用状态可随时在列表中切换。删除前需先移除其下无人机，且不可存在配送任务引用。</p>
      </div>
      <template #footer>
        <el-button :disabled="nestDialog.submitting" @click="nestDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="nestDialog.submitting" @click="submitNest">
          {{ nestDialog.submitting ? '正在保存…' : nestDialog.mode === 'create' ? '创建机巢' : '保存修改' }}
        </el-button>
      </template>
    </el-dialog>

    <!-- ================= 无人机弹窗 ================= -->
    <el-dialog
      v-model="droneDialog.visible"
      :title="droneDialog.mode === 'create' ? '新增无人机' : '编辑无人机档案'"
      width="680px"
      :close-on-click-modal="false"
      :before-close="handleDroneDialogClose"
      append-to-body
    >
      <div class="fleet-dialog">
        <div v-if="droneDialog.error" class="inline-alert is-danger dialog-error" role="alert">
          <el-icon><RefreshLeft /></el-icon><span>{{ droneDialog.error }}</span>
        </div>

        <div v-if="droneDialog.mode === 'edit'" class="inline-alert is-info dialog-state">
          <el-icon><Cpu /></el-icon>
          <span>
            当前运行状态：<StatusTag kind="drone" :value="droneDialog.editStatus || ''" size="sm" /> · 电量 {{ droneDialog.form.initialBatteryPercent }}% ·
            当前载重 {{ droneDialog.form.maxPayloadGrams ? '按运行态维护' : '—' }}；运行状态、电量、当前载重、当前任务只读，不随档案编辑改变。
          </span>
        </div>

        <el-form label-position="top" @submit.prevent="submitDrone">
          <div class="form-grid">
            <el-form-item :label="droneDialog.mode === 'create' ? '无人机编号' : '无人机编号（不可修改）'" required>
              <el-input v-model="droneDialog.form.code" placeholder="如 DRN-008" maxlength="30" :disabled="droneDialog.mode === 'edit' || droneDialog.submitting" />
            </el-form-item>
            <el-form-item label="无人机型号" required>
              <el-input v-model="droneDialog.form.model" placeholder="如 翼航 W1" maxlength="40" :disabled="droneDialog.submitting" />
            </el-form-item>
            <el-form-item :label="editNestLocked ? '所属机巢（运行中不可更换）' : '所属机巢'" required class="span-2">
              <el-select v-model="droneDialog.form.nestId" placeholder="请选择所属机巢" :disabled="editNestLocked || droneDialog.submitting" style="width: 100%">
                <el-option
                  v-for="nest in allNests"
                  :key="nest.id"
                  :label="`${nest.name}（${nest.code}）· ${nest.status === 'ENABLED' ? '启用中' : '已停用'} · 在册 ${nest.droneCount}/${nest.capacity}`"
                  :value="nest.id"
                />
              </el-select>
              <p v-if="editNestLocked" class="field-hint">当前无人机非待命状态，按契约不可更换所属机巢（后端返回 70015）；其他档案字段仍可修改。</p>
              <p v-else-if="droneDialog.mode === 'edit'" class="field-hint">待命状态可更换所属机巢；目标机巢需仍有容量（后端校验 70005）。</p>
            </el-form-item>
            <el-form-item label="最大载重（g）" required>
              <el-input-number v-model="droneDialog.form.maxPayloadGrams" :min="1" :max="50000" :step="100" :precision="0" controls-position="right" :disabled="droneDialog.submitting" />
            </el-form-item>
            <el-form-item v-if="droneDialog.mode === 'create'" label="初始电量（0–100%）" required>
              <el-input-number v-model="droneDialog.form.initialBatteryPercent" :min="0" :max="100" :step="1" :precision="0" controls-position="right" :disabled="droneDialog.submitting" />
            </el-form-item>
            <el-form-item v-else label="当前电量（运行态只读）">
              <el-input :model-value="`${droneDialog.form.initialBatteryPercent}%`" disabled />
            </el-form-item>
            <el-form-item label="额定续航（分钟，选填）">
              <el-input-number v-model="droneDialog.form.ratedEnduranceMinutes" :min="1" :max="600" :step="1" :precision="0" controls-position="right" :disabled="droneDialog.submitting" />
            </el-form-item>
            <el-form-item label="单位耗电（%/100 坐标单位，选填）">
              <el-input-number v-model="droneDialog.form.energyPer100Units" :min="0.1" :max="100" :step="0.1" :precision="1" controls-position="right" :disabled="droneDialog.submitting" />
            </el-form-item>
            <el-form-item label="备注（选填）" class="span-2">
              <el-input v-model="droneDialog.form.remark" type="textarea" :rows="2" maxlength="200" show-word-limit placeholder="例如：东区待命主力机；低电量演示机等。" :disabled="droneDialog.submitting" />
            </el-form-item>
          </div>
        </el-form>
        <p class="dialog-note">
          <template v-if="droneDialog.mode === 'create'">新增后初始状态为「待命」、当前载重 0 g、无当前任务；所属机巢在册数量需小于容量。派单耗电以全局配置为准，机型耗电参数仅作档案展示。</template>
          <template v-else>编辑仅提交档案字段（型号、机巢、最大载重、额定续航、单位耗电、备注）；不会修改状态、电量、当前载重与当前任务。</template>
        </p>
      </div>
      <template #footer>
        <el-button :disabled="droneDialog.submitting" @click="droneDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="droneDialog.submitting" @click="submitDrone">
          {{ droneDialog.submitting ? '正在保存…' : droneDialog.mode === 'create' ? '创建无人机' : '保存修改' }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.fleet-page {
  gap: 16px;
}
.fleet-stats {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 14px;
}

/* 页签 */
.fleet-tabs {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 10px;
  max-width: 680px;
}
.fleet-tab {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 13px;
  border-radius: 14px;
  border: 1px solid #e3ebf2;
  background: #fff;
  text-align: left;
  font-family: inherit;
  cursor: pointer;
  transition: all 0.18s ease;
  box-shadow: var(--wg-shadow-xs);
}
.fleet-tab:hover {
  border-color: #b8e0dc;
  box-shadow: var(--wg-shadow-card);
}
.fleet-tab.is-active {
  border-color: #39ada2;
  background: linear-gradient(150deg, #f1fcfb 0%, #ffffff 78%);
  box-shadow:
    0 0 0 2px rgba(20, 184, 166, 0.11),
    0 16px 32px -26px rgba(13, 148, 136, 0.65);
}
.ft-icon {
  flex: none;
  width: 36px;
  height: 36px;
  border-radius: 11px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 18px;
  color: var(--wg-ink-500);
  background: #f1f5f9;
  transition: all 0.18s ease;
}
.fleet-tab.is-active .ft-icon {
  color: var(--wg-teal-700);
  background: linear-gradient(140deg, rgba(20, 184, 166, 0.17), rgba(56, 189, 248, 0.1));
}
.ft-text {
  display: flex;
  flex-direction: column;
  gap: 1px;
  min-width: 0;
}
.ft-title {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 14px;
  font-weight: 700;
  color: var(--wg-ink-800);
  line-height: 1.45;
}
.fleet-tab.is-active .ft-title {
  color: var(--wg-ink-900);
}
.ft-count {
  min-width: 20px;
  height: 18px;
  padding: 0 6px;
  border-radius: 99px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  font-weight: 700;
  color: var(--wg-ink-600);
  background: #eef3f7;
  line-height: 1;
}
.fleet-tab.is-active .ft-count {
  color: var(--wg-teal-800);
  background: #d9f5f1;
}
.ft-desc {
  font-size: 12px;
  color: var(--wg-ink-400);
  line-height: 1.5;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

/* 列表卡 */
.fleet-list-card {
  overflow: hidden;
}
.fleet-toolbar {
  padding: 16px 20px 0;
}
.fleet-toolbar .filter-bar {
  margin-bottom: 10px;
}
.filter-select-wide {
  width: 204px !important;
}
.fleet-hint {
  margin-bottom: 12px;
  font-size: 13px;
  padding: 8px 11px;
  line-height: 1.65;
}
.fleet-hint strong {
  font-weight: 700;
}
.fleet-inline-warn {
  margin-bottom: 10px;
  font-size: 13px;
  padding: 8px 10px;
}
.fleet-table {
  margin: 0 -20px;
  width: calc(100% + 40px);
}
.fleet-table :deep(.el-table__inner-wrapper) {
  border-top: 1px solid #eef3f8;
}
.cell-stack {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 2px;
  min-width: 0;
}
.cell-strong {
  font-size: 14px;
  font-weight: 600;
  color: var(--wg-ink-800);
  line-height: 1.5;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 100%;
}
.cell-sub {
  font-size: 12px;
  color: var(--wg-ink-500);
  line-height: 1.5;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 100%;
}
.cell-remark {
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  font-size: 13px;
  line-height: 1.55;
  color: var(--wg-ink-600);
  max-width: 210px;
}
.cell-empty {
  font-size: 13px;
  color: var(--wg-ink-400);
}
.cell-with-icon {
  display: flex;
  align-items: center;
  gap: 9px;
  min-width: 0;
}
.nest-ico {
  flex: none;
  width: 36px;
  height: 36px;
  border-radius: 10px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 17px;
  color: var(--wg-teal-700);
  background: #e8f9f6;
}
.nest-ico.is-off {
  color: #7f93a6;
  background: #f1f5f9;
}
.nest-avail {
  display: inline-flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 4px;
}
.drone-code {
  font-size: 14px;
  font-weight: 750;
  color: var(--wg-ink-900);
  letter-spacing: 0.01em;
  line-height: 1.45;
}
.battery-cell {
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.battery-head {
  display: flex;
  align-items: center;
  gap: 7px;
}
.battery-num {
  flex: none;
  width: 38px;
  font-size: 13px;
  font-weight: 700;
  color: var(--wg-ink-800);
}
.battery-track {
  flex: 1;
  max-width: 76px;
  height: 6px;
  border-radius: 99px;
  background: #e8f1f4;
  overflow: hidden;
  display: block;
}
.battery-fill {
  display: block;
  height: 100%;
  border-radius: 99px;
  background: linear-gradient(90deg, #2dd4bf, #0d9488);
}
.battery-fill.is-mid {
  background: linear-gradient(90deg, #fbbf24, #f59e0b);
}
.battery-fill.is-low {
  background: linear-gradient(90deg, #fb7185, #ef4444);
}
.row-actions {
  display: flex;
  align-items: center;
  gap: 2px;
  flex-wrap: nowrap;
}
.text-action {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  padding: 5px 7px;
  font-size: 14px;
}
.text-action .el-icon {
  font-size: 13px;
}
.text-action.is-warn {
  color: #b45309;
}
.text-action.is-warn:hover {
  background: #fff6e5;
  color: #92400e;
}
.text-action:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

/* 弹窗 */
.fleet-dialog {
  display: flex;
  flex-direction: column;
  gap: 11px;
}
.dialog-error {
  font-size: 13px;
  padding: 9px 11px;
  line-height: 1.6;
}
.dialog-state {
  font-size: 13px;
  padding: 8px 11px;
  line-height: 1.8;
  align-items: center;
  flex-wrap: wrap;
}
.dialog-state :deep(.status-tag) {
  vertical-align: middle;
}
.form-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0 14px;
}
.form-grid .span-2 {
  grid-column: 1 / -1;
}
.form-grid :deep(.el-form-item) {
  margin-bottom: 14px;
}
.form-grid :deep(.el-form-item__label) {
  font-size: 13px;
  padding-bottom: 4px !important;
}
.field-hint {
  margin-top: 4px;
  font-size: 12px;
  line-height: 1.6;
  color: var(--wg-ink-400);
}
.dialog-note {
  font-size: 12px;
  line-height: 1.65;
  color: var(--wg-ink-400);
  padding-top: 2px;
}

@media (max-width: 1100px) {
  .fleet-stats {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
@media (max-width: 767px) {
  .fleet-stats {
    gap: 10px;
  }
  .fleet-stats :deep(.stat-card) {
    padding: 13px 12px 12px;
  }
  .fleet-stats :deep(.sc-value) {
    font-size: 23px;
  }
  .fleet-stats :deep(.sc-hint) {
    display: none;
  }
  .fleet-tabs {
    grid-template-columns: 1fr;
    max-width: none;
  }
  .fleet-toolbar {
    padding: 13px 13px 0;
  }
  .fleet-table {
    margin: 0 -13px;
    width: calc(100% + 26px);
  }
  .fleet-toolbar .filter-grow {
    flex: 1 1 100%;
    max-width: none;
  }
  .fleet-toolbar .filter-select {
    flex: 1 1 130px;
    width: auto;
  }
  .form-grid {
    grid-template-columns: 1fr;
  }
  .form-grid .span-2 {
    grid-column: auto;
  }
}
</style>
