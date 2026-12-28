<script setup lang="ts">
/**
 * 商家 · 菜品管理（契约 D-08 ~ D-17 / FR-09）
 * - 左侧分类：新增 / 编辑 / 删除（有菜品不可删，后端 40007 提示），点击分类筛选菜品
 * - 右侧菜品：分页 + 关键字 / 分类 / 上下架 / 审核状态筛选；卡片展示审核状态与驳回原因
 * - 新增 / 编辑（内容修改后强制 PENDING + OFF_SALE，需重新审核）；上下架 / 删除二次确认、防重复提交
 * - 图片从本地 /images/dish-01..14.svg 选取或填自定义地址，加载失败由 SmartImage 兜底
 */
import { computed, onMounted, reactive, ref } from 'vue'
import { request } from '@/api/http'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  CircleCheck,
  Clock,
  Delete,
  Edit,
  FolderAdd,
  Plus,
  Refresh,
  RefreshLeft,
  Search,
  WarningFilled,
} from '@element-plus/icons-vue'
import {
  createMerchantCategory,
  createMerchantDish,
  deleteMerchantCategory,
  deleteMerchantDish,
  getErrorMessage,
  getMerchantCategories,
  getMerchantDishes,
  updateMerchantCategory,
  updateMerchantDish,
  updateMerchantDishStatus,
  type AuditStatus,
  type CategoryVO,
  type DishPayload,
  type DishSaleStatus,
  type DishVO,
} from '@/api'
import EmptyState from '@/components/EmptyState.vue'
import ErrorState from '@/components/ErrorState.vue'
import PageHeader from '@/components/PageHeader.vue'
import PaginationBar from '@/components/PaginationBar.vue'
import SmartImage from '@/components/SmartImage.vue'
import StatusTag from '@/components/StatusTag.vue'
import {
  AUDIT_STATUS_OPTIONS,
  DISH_STATUS_OPTIONS,
  FALLBACK_DISH_IMAGE,
} from '@/utils/constants'
import { formatDateTime, formatGrams, formatMoney } from '@/utils/format'

const DISH_IMAGE_PRESETS: string[] = Array.from({ length: 14 }, (_, index) => `/images/dish-${String(index + 1).padStart(2, '0')}.svg`)

/* ------------------------------ 分类 ------------------------------ */
const categories = ref<CategoryVO[]>([])
const categoriesLoading = ref(false)
const categoriesError = ref('')
const allDishCount = ref<number | null>(null)

async function loadCategories(): Promise<void> {
  categoriesLoading.value = true
  const [catRes, allRes] = await Promise.allSettled([
    getMerchantCategories({ silent: true }),
    getMerchantDishes({ page: 1, size: 1 }, { silent: true }),
  ])
  if (catRes.status === 'fulfilled') {
    categories.value = catRes.value
    categoriesError.value = ''
  } else if (categories.value.length === 0) {
    categoriesError.value = getErrorMessage(catRes.reason, '分类加载失败，请稍后重试')
  }
  if (allRes.status === 'fulfilled') allDishCount.value = allRes.value.total
  categoriesLoading.value = false
}

const catBusyId = ref<number | null>(null)
const catDialog = reactive({
  visible: false,
  mode: 'create' as 'create' | 'edit',
  submitting: false,
  error: '',
  form: { id: 0, name: '', sortOrder: 1 as number | null },
})

function openCategoryCreate(): void {
  catDialog.mode = 'create'
  catDialog.error = ''
  catDialog.submitting = false
  const nextSort = categories.value.reduce((max, item) => Math.max(max, item.sortOrder || 0), 0) + 1
  catDialog.form.id = 0
  catDialog.form.name = ''
  catDialog.form.sortOrder = nextSort
  catDialog.visible = true
}

function openCategoryEdit(cat: CategoryVO): void {
  catDialog.mode = 'edit'
  catDialog.error = ''
  catDialog.submitting = false
  catDialog.form.id = cat.id
  catDialog.form.name = cat.name
  catDialog.form.sortOrder = cat.sortOrder
  catDialog.visible = true
}

function validateCategoryForm(): string {
  const name = catDialog.form.name.trim()
  if (!name) return '请输入分类名称'
  if (Array.from(name).length > 30) return '分类名称不能超过 30 个字'
  if (catDialog.form.sortOrder === null || !Number.isFinite(catDialog.form.sortOrder) || catDialog.form.sortOrder < 0 || catDialog.form.sortOrder > 999 || !Number.isInteger(catDialog.form.sortOrder)) {
    return '排序值须为 0–999 的整数'
  }
  return ''
}

async function submitCategory(): Promise<void> {
  if (catDialog.submitting) return
  const message = validateCategoryForm()
  if (message) {
    catDialog.error = message
    return
  }
  const name = catDialog.form.name.trim()
  const sortOrder = catDialog.form.sortOrder as number
  catDialog.submitting = true
  catDialog.error = ''
  try {
    if (catDialog.mode === 'create') {
      await createMerchantCategory({ name, sortOrder }, { silent: true })
      ElMessage.success(`分类「${name}」已创建`)
    } else {
      await updateMerchantCategory(catDialog.form.id, { name, sortOrder }, { silent: true })
      ElMessage.success(`分类「${name}」已更新`)
    }
    catDialog.visible = false
    await Promise.all([loadCategories(), loadDishes(true)])
  } catch (err) {
    catDialog.error = getErrorMessage(err, catDialog.mode === 'create' ? '新增分类失败，请稍后重试' : '保存分类失败，请稍后重试')
  } finally {
    catDialog.submitting = false
  }
}

async function removeCategory(cat: CategoryVO): Promise<void> {
  if (catBusyId.value !== null) return
  try {
    await ElMessageBox.confirm(
      `确认删除分类「${cat.name}」？\n\n仅当该分类下没有菜品（含未上架菜品）时可删除；删除后不可恢复。`,
      '删除分类',
      { confirmButtonText: '确认删除', cancelButtonText: '取消', type: 'warning' },
    )
  } catch {
    return
  }
  catBusyId.value = cat.id
  try {
    await deleteMerchantCategory(cat.id)
    ElMessage.success(`分类「${cat.name}」已删除`)
    if (applied.categoryId === cat.id) {
      filters.categoryId = ''
      applied.categoryId = ''
      page.value = 1
    }
    await Promise.all([loadCategories(), loadDishes(true)])
  } catch {
    // 40007 分类下存在菜品等后端原因由拦截器提示
  } finally {
    catBusyId.value = null
  }
}

/* ------------------------------ 菜品列表 ------------------------------ */
const dishes = ref<DishVO[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(12)
const dishesLoading = ref(false)
const dishesError = ref('')
let dishSeq = 0

const filters = reactive<{ keyword: string; categoryId: number | ''; status: DishSaleStatus | ''; auditStatus: AuditStatus | '' }>({
  keyword: '',
  categoryId: '',
  status: '',
  auditStatus: '',
})
const applied = reactive<{ keyword: string; categoryId: number | ''; status: DishSaleStatus | ''; auditStatus: AuditStatus | '' }>({
  keyword: '',
  categoryId: '',
  status: '',
  auditStatus: '',
})

const hasFilters = computed(
  () => !!applied.keyword || applied.categoryId !== '' || !!applied.status || !!applied.auditStatus,
)

const activeCategoryName = computed(() => {
  if (applied.categoryId === '') return '全部菜品'
  return categories.value.find((item) => item.id === applied.categoryId)?.name || '当前分类'
})

const emptyTitle = computed(() => {
  if (hasFilters.value) return '没有找到符合条件的菜品'
  return '还没有菜品'
})

const emptyDescription = computed(() => {
  if (hasFilters.value) return '可以尝试调整关键词、分类、上下架或审核状态，或者重置筛选条件。'
  if (categories.value.length === 0) return '请先在左侧创建至少一个菜品分类，再新增菜品。'
  return '点击右上角「新增菜品」创建第一道菜；新建后进入待审核，审核通过并上架后顾客才可购买。'
})

async function loadDishes(silent = false, allowFallback = true): Promise<void> {
  const seq = ++dishSeq
  if (!silent) dishesLoading.value = true
  try {
    const res = await getMerchantDishes(
      {
        page: page.value,
        size: size.value,
        keyword: applied.keyword.trim() || undefined,
        categoryId: applied.categoryId === '' ? undefined : applied.categoryId,
        status: applied.status || undefined,
        auditStatus: applied.auditStatus || undefined,
      },
      { silent: true },
    )
    if (seq !== dishSeq) return
    if (res.items.length === 0 && res.total > 0 && page.value > 1 && allowFallback) {
      page.value = Math.min(page.value - 1, res.pages || 1)
      void loadDishes(silent, false)
      return
    }
    dishes.value = res.items
    total.value = res.total
    dishesError.value = ''
  } catch (err) {
    if (seq !== dishSeq) return
    dishesError.value = getErrorMessage(err, '菜品列表加载失败，请稍后重试')
  } finally {
    if (seq === dishSeq) dishesLoading.value = false
  }
}

function applyFilters(): void {
  applied.keyword = filters.keyword.trim()
  applied.categoryId = filters.categoryId
  applied.status = filters.status
  applied.auditStatus = filters.auditStatus
  page.value = 1
  void loadDishes()
}

function pickCategory(categoryId: number | ''): void {
  filters.categoryId = categoryId
  applied.categoryId = categoryId
  applied.keyword = filters.keyword.trim()
  applied.status = filters.status
  applied.auditStatus = filters.auditStatus
  page.value = 1
  void loadDishes()
}

function resetFilters(): void {
  filters.keyword = ''
  filters.categoryId = ''
  filters.status = ''
  filters.auditStatus = ''
  applied.keyword = ''
  applied.categoryId = ''
  applied.status = ''
  applied.auditStatus = ''
  page.value = 1
  void loadDishes()
}

function handlePageChange(payload: { page: number; size: number }): void {
  page.value = payload.page
  size.value = payload.size
  void loadDishes()
}

function refreshAll(): void {
  void loadCategories()
  void loadDishes()
}

/* ------------------------------ 上下架 / 删除 ------------------------------ */
const dishBusyId = ref<number | null>(null)
const dishBusyType = ref<'' | 'status' | 'delete'>('')

async function toggleDishStatus(row: DishVO): Promise<void> {
  if (dishBusyId.value !== null) return
  const next: DishSaleStatus = row.status === 'ON_SALE' ? 'OFF_SALE' : 'ON_SALE'
  if (next === 'ON_SALE' && row.auditStatus !== 'APPROVED') {
    ElMessage.warning('该菜品尚未通过审核，审核通过后才能上架售卖')
    return
  }
  const enabling = next === 'ON_SALE'
  try {
    await ElMessageBox.confirm(
      enabling
        ? `上架后顾客可在点餐平台看到并购买「${row.name}」，确认上架？`
        : `下架后顾客将无法购买「${row.name}」（历史订单快照不受影响），确认下架？`,
      enabling ? '上架菜品' : '下架菜品',
      { confirmButtonText: enabling ? '确认上架' : '确认下架', cancelButtonText: '取消', type: 'warning' },
    )
  } catch {
    return
  }
  dishBusyId.value = row.id
  dishBusyType.value = 'status'
  try {
    await updateMerchantDishStatus(row.id, next)
    ElMessage.success(`「${row.name}」已${enabling ? '上架' : '下架'}`)
    await Promise.all([loadDishes(true), loadCategories()])
  } catch {
    // 40013 未通过审核不可上架等后端原因由拦截器提示
  } finally {
    dishBusyId.value = null
    dishBusyType.value = ''
  }
}

async function removeDish(row: DishVO): Promise<void> {
  if (dishBusyId.value !== null) return
  try {
    await ElMessageBox.confirm(
      `确认删除菜品「${row.name}」？\n\n删除后该菜品不再展示与售卖，历史订单快照不受影响；操作不可恢复。`,
      '删除菜品',
      { confirmButtonText: '确认删除', cancelButtonText: '取消', type: 'warning' },
    )
  } catch {
    return
  }
  dishBusyId.value = row.id
  dishBusyType.value = 'delete'
  try {
    await deleteMerchantDish(row.id)
    ElMessage.success(`菜品「${row.name}」已删除`)
    await Promise.all([loadDishes(true), loadCategories()])
  } catch {
    // 后端错误原因由拦截器提示
  } finally {
    dishBusyId.value = null
    dishBusyType.value = ''
  }
}

/* ------------------------------ 菜品新增 / 编辑弹窗 ------------------------------ */
const dishDialog = reactive({
  visible: false,
  mode: 'create' as 'create' | 'edit',
  submitting: false,
  error: '',
  form: {
    id: 0,
    name: '',
    categoryId: null as number | null,
    description: '',
    price: 0 as number | null,
    weightGrams: 250 as number | null,
    imageUrl: '',
  },
})

const hasCategories = computed(() => categories.value.length > 0)
const previewImage = computed(() => dishDialog.form.imageUrl.trim() || '')

function openDishCreate(): void {
  dishDialog.mode = 'create'
  dishDialog.error = ''
  dishDialog.submitting = false
  dishDialog.form.id = 0
  dishDialog.form.name = ''
  dishDialog.form.categoryId = applied.categoryId !== '' ? applied.categoryId : categories.value[0]?.id ?? null
  dishDialog.form.description = ''
  dishDialog.form.price = 0
  dishDialog.form.weightGrams = 250
  dishDialog.form.imageUrl = ''
  dishDialog.visible = true
}

function openDishEdit(row: DishVO): void {
  dishDialog.mode = 'edit'
  dishDialog.error = ''
  dishDialog.submitting = false
  dishDialog.form.id = row.id
  dishDialog.form.name = row.name
  dishDialog.form.categoryId = categories.value.some((item) => item.id === row.categoryId) ? row.categoryId : null
  dishDialog.form.description = row.description || ''
  dishDialog.form.price = row.price
  dishDialog.form.weightGrams = row.weightGrams
  dishDialog.form.imageUrl = row.imageUrl || ''
  dishDialog.visible = true
}

function pickPresetImage(url: string): void {
  dishDialog.form.imageUrl = url
  dishDialog.error = ''
}

function validateDishForm(): string {
  const f = dishDialog.form
  const name = f.name.trim()
  if (!name) return '请输入菜品名称'
  if (Array.from(name).length > 60) return '菜品名称不能超过 60 个字'
  if (!hasCategories.value) return '请先创建至少一个菜品分类，再保存菜品'
  if (f.categoryId === null || !Number.isFinite(f.categoryId)) return '请选择菜品分类'
  if (f.price === null || !Number.isFinite(f.price) || f.price <= 0) return '售价须大于 0 元'
  if (f.price > 99999) return '售价不能超过 99999 元'
  if (Math.abs(Math.round(f.price * 100) - f.price * 100) > 1e-6) return '售价最多保留两位小数'
  if (f.weightGrams === null || !Number.isFinite(f.weightGrams) || !Number.isInteger(f.weightGrams) || f.weightGrams < 1 || f.weightGrams > 10000) {
    return '重量须为 1–10000 g 的整数'
  }
  if (f.description.trim().length > 255) return '菜品描述不能超过 255 个字'
  if (f.imageUrl.trim().length > 255) return '图片地址不能超过 255 个字符'
  return ''
}

const uploading = ref(false)
async function uploadPhoto(event: Event): Promise<void> {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file || uploading.value) return
  if (!['image/png', 'image/jpeg'].includes(file.type) || file.size > 5 * 1024 * 1024) {
    ElMessage.warning('请选择 5 MB 以内的 JPG 或 PNG 实拍图')
    return
  }
  const data = new FormData()
  data.append('file', file)
  uploading.value = true
  const editingId = dishDialog.form.id
  try {
    const result = await request.post<{ imageUrl: string }>('/merchant/dish-images', data)
    if (dishDialog.form.id === editingId) {
      dishDialog.form.imageUrl = result.imageUrl
      ElMessage.success('上传成功，保存菜品后提交审核')
    }
  } catch (error) {
    ElMessage.error(getErrorMessage(error, '图片上传失败'))
  } finally {
    uploading.value = false
  }
}

async function submitDish(): Promise<void> {
  if (uploading.value) return
  if (dishDialog.submitting) return
  const message = validateDishForm()
  if (message) {
    dishDialog.error = message
    return
  }
  const f = dishDialog.form
  const payload: DishPayload = {
    name: f.name.trim(),
    categoryId: f.categoryId as number,
    description: f.description.trim() || undefined,
    price: Math.round((f.price as number) * 100) / 100,
    weightGrams: f.weightGrams as number,
    imageUrl: f.imageUrl.trim() || undefined,
  }
  dishDialog.submitting = true
  dishDialog.error = ''
  try {
    if (dishDialog.mode === 'create') {
      await createMerchantDish(payload, { silent: true })
      ElMessage.success(`菜品「${payload.name}」已提交审核，审核通过并上架后才可售卖`)
    } else {
      await updateMerchantDish(f.id, payload, { silent: true })
      ElMessage.success(`菜品「${payload.name}」已更新，已重置为待审核并自动下架`)
    }
    dishDialog.visible = false
    if (dishDialog.mode === 'create') {
      filters.keyword = ''
      applied.keyword = ''
      filters.status = ''
      applied.status = ''
      filters.auditStatus = ''
      applied.auditStatus = ''
      filters.categoryId = payload.categoryId
      applied.categoryId = payload.categoryId
      page.value = 1
    }
    await Promise.all([loadDishes(true), loadCategories()])
  } catch (err) {
    dishDialog.error = getErrorMessage(err, dishDialog.mode === 'create' ? '新增菜品失败，请稍后重试' : '保存菜品失败，请稍后重试')
  } finally {
    dishDialog.submitting = false
  }
}

function handleDishDialogClose(done: () => void): void {
  if (dishDialog.submitting) return
  done()
}

function handleCategoryDialogClose(done: () => void): void {
  if (catDialog.submitting) return
  done()
}

onMounted(() => {
  void loadCategories()
  void loadDishes()
})
</script>

<template>
  <div class="page dm-page">
    <PageHeader
      eyebrow="MENU STUDIO · 菜品管理"
      title="菜品管理"
      description="维护本店分类与菜品。新增或修改菜品内容后会重置为「待审核」并自动下架，需管理员审核通过后才可上架售卖。"
    >
      <template #actions>
        <el-button :icon="Refresh" :loading="dishesLoading" @click="refreshAll">刷新</el-button>
        <el-button type="primary" :icon="Plus" @click="openDishCreate">新增菜品</el-button>
      </template>
    </PageHeader>

    <div class="dm-layout">
      <!-- 左：分类管理 -->
      <aside class="cat-panel surface-card">
        <header class="cat-head">
          <div class="cat-heading">
            <span class="cat-icon" aria-hidden="true"><el-icon><FolderAdd /></el-icon></span>
            <div>
              <h2 class="cat-title">菜品分类</h2>
              <p class="cat-sub">共 {{ categories.length }} 个分类 · 点击筛选菜品</p>
            </div>
          </div>
          <el-button size="small" type="primary" plain :icon="Plus" @click="openCategoryCreate">新增</el-button>
        </header>
        <div class="cat-body">
          <button type="button" class="cat-item cat-all" :class="{ 'is-active': applied.categoryId === '' }" @click="pickCategory('')">
            <span class="cat-main">
              <span class="cat-name">全部菜品</span>
              <span class="cat-meta">不限分类</span>
            </span>
            <span class="cat-count num">{{ allDishCount ?? total }}</span>
          </button>

          <template v-if="categoriesLoading && categories.length === 0">
            <div v-for="n in 3" :key="n" class="cat-sk">
              <div class="sk sk-line" style="width: 58%"></div>
              <div class="sk sk-line" style="width: 20%"></div>
            </div>
          </template>
          <div v-else-if="categoriesError && categories.length === 0" class="cat-error">
            <p>{{ categoriesError }}</p>
            <el-button size="small" @click="loadCategories">重试</el-button>
          </div>
          <template v-else>
            <div v-for="cat in categories" :key="cat.id" class="cat-item" :class="{ 'is-active': applied.categoryId === cat.id }">
              <button type="button" class="cat-main cat-main-btn" @click="pickCategory(cat.id)">
                <span class="cat-name">{{ cat.name }}</span>
                <span class="cat-meta">排序 {{ cat.sortOrder }} · 共 {{ cat.dishCount ?? '—' }} 道</span>
              </button>
              <span class="cat-count num">{{ cat.dishCount ?? '—' }}</span>
              <span class="cat-actions">
                <button type="button" class="cat-act" aria-label="编辑分类" title="编辑分类" @click="openCategoryEdit(cat)">
                  <el-icon><Edit /></el-icon>
                </button>
                <button type="button" class="cat-act is-danger" aria-label="删除分类" title="删除分类" :disabled="catBusyId === cat.id" @click="removeCategory(cat)">
                  <el-icon><Delete /></el-icon>
                </button>
              </span>
            </div>
            <button v-if="categories.length === 0" type="button" class="cat-add-empty" @click="openCategoryCreate">
              <el-icon><Plus /></el-icon>暂无分类，点击创建第一个分类
            </button>
          </template>
        </div>
        <footer class="cat-foot">
          <el-icon><WarningFilled /></el-icon>
          <span>分类下存在菜品（含未上架）时不可删除；删除分类不影响其他分类。</span>
        </footer>
      </aside>

      <!-- 右：菜品列表 -->
      <section class="dish-area">
        <div class="surface-card dish-filter-card">
          <div class="filter-bar">
            <el-input
              v-model="filters.keyword"
              class="filter-grow"
              placeholder="搜索菜品名称 / 描述"
              :prefix-icon="Search"
              clearable
              @keyup.enter="applyFilters"
              @clear="applyFilters"
            />
            <el-select v-model="filters.categoryId" class="filter-select" placeholder="菜品分类" @change="applyFilters">
              <el-option label="全部分类" value="" />
              <el-option v-for="cat in categories" :key="cat.id" :label="cat.name" :value="cat.id" />
            </el-select>
            <el-select v-model="filters.status" class="filter-select" placeholder="上下架" @change="applyFilters">
              <el-option label="全部上下架状态" value="" />
              <el-option v-for="opt in DISH_STATUS_OPTIONS" :key="opt.value" :label="opt.label" :value="opt.value" />
            </el-select>
            <el-select v-model="filters.auditStatus" class="filter-select" placeholder="审核状态" @change="applyFilters">
              <el-option label="全部审核状态" value="" />
              <el-option v-for="opt in AUDIT_STATUS_OPTIONS" :key="opt.value" :label="opt.label" :value="opt.value" />
            </el-select>
            <el-button type="primary" :icon="Search" @click="applyFilters">查询</el-button>
            <el-button v-if="hasFilters" :icon="RefreshLeft" @click="resetFilters">重置</el-button>
          </div>
          <div class="dish-filter-meta">
            <span class="dish-filter-title">
              当前：<b>{{ activeCategoryName }}</b>
              <span class="dot-sep">·</span>
              共 <b class="num">{{ total }}</b> 道菜品
            </span>
            <span v-if="hasFilters" class="dish-filter-active">
              <span class="soft-pill is-teal">已应用筛选</span>
              <button type="button" class="link-text" @click="resetFilters">清除全部</button>
            </span>
            <span v-else class="dish-filter-tip">审核未通过的原因会展示在菜品卡片上，修改后可重新提交审核。</span>
          </div>
        </div>

        <div v-if="dishesError && dishes.length > 0" class="inline-alert is-warn dm-inline-warn">
          <span>{{ dishesError }}</span>
          <button type="button" class="link-text" @click="loadDishes()">重试</button>
        </div>

        <!-- 骨架 -->
        <div v-if="dishesLoading && dishes.length === 0" class="dish-grid">
          <div v-for="n in 4" :key="n" class="dish-card dish-skeleton">
            <div class="sk" style="height: 118px; border-radius: 12px"></div>
            <div class="sk sk-line" style="width: 62%; height: 14px; margin-top: 11px"></div>
            <div class="sk sk-line" style="width: 88%; height: 10px; margin-top: 8px"></div>
            <div class="sk sk-line" style="width: 42%; height: 10px; margin-top: 6px"></div>
            <div class="dish-sk-foot">
              <div class="sk sk-line" style="width: 34%; height: 12px"></div>
              <div class="sk sk-line" style="width: 36%; height: 12px"></div>
            </div>
          </div>
        </div>

        <div v-else-if="dishesError && dishes.length === 0" class="surface-card dish-state-card">
          <ErrorState title="菜品列表加载失败" :message="dishesError" :retrying="dishesLoading" @retry="loadDishes()" />
        </div>

        <div v-else-if="dishes.length === 0" class="surface-card dish-state-card">
          <EmptyState :title="emptyTitle" :description="emptyDescription">
            <el-button v-if="hasFilters" size="small" @click="resetFilters">重置筛选</el-button>
            <el-button v-else type="primary" plain size="small" :icon="Plus" @click="openDishCreate">新增菜品</el-button>
          </EmptyState>
        </div>

        <template v-else>
          <div class="dish-grid">
            <article v-for="dish in dishes" :key="dish.id" class="dish-card">
              <div class="dish-cover">
                <SmartImage :src="dish.imageUrl" :alt="dish.name" :fallback="FALLBACK_DISH_IMAGE" />
                <div class="dish-badges">
                  <StatusTag kind="dish" :value="dish.status" :label="dish.statusLabel" size="sm" />
                  <StatusTag kind="audit" :value="dish.auditStatus" :label="dish.auditLabel || undefined" size="sm" />
                </div>
                <span v-if="dish.salesCount > 0" class="dish-sales">已售 {{ dish.salesCount }}</span>
              </div>

              <div class="dish-body">
                <div class="dish-title-row">
                  <h3 class="dish-name" :title="dish.name">{{ dish.name }}</h3>
                  <span class="dish-cat">{{ dish.categoryName || '未分类' }}</span>
                </div>
                <p class="dish-desc">{{ dish.description || '商家暂未填写菜品描述。' }}</p>
                <div class="dish-meta-row">
                  <span class="dish-price num">{{ formatMoney(dish.price) }}</span>
                  <span class="dish-spec">{{ formatGrams(dish.weightGrams) }} / 份</span>
                  <span class="dish-updated">{{ formatDateTime(dish.updatedAt, 'short') }} 更新</span>
                </div>

                <!-- 审核状态说明 -->
                <div v-if="dish.auditStatus === 'REJECTED'" class="dish-audit-note is-rejected">
                  <el-icon><WarningFilled /></el-icon>
                  <span><b>审核驳回：</b>{{ dish.auditRemark || '未填写驳回原因' }}。请修改菜品内容后重新提交审核。</span>
                </div>
                <div v-else-if="dish.auditStatus === 'PENDING'" class="dish-audit-note is-pending">
                  <el-icon><Clock /></el-icon>
                  <span>审核中：新增或修改内容后需管理员重新审核，通过并上架后才可售卖。</span>
                </div>
                <div v-else-if="dish.auditStatus === 'APPROVED' && dish.status === 'OFF_SALE'" class="dish-audit-note is-approved">
                  <el-icon><CircleCheck /></el-icon>
                  <span>审核已通过，当前未上架；上架后顾客即可购买。</span>
                </div>

                <div class="dish-foot">
                  <div class="dish-foot-left">
                    <button type="button" class="text-action" :disabled="dishBusyId === dish.id" @click="openDishEdit(dish)">
                      <el-icon><Edit /></el-icon>编辑
                    </button>
                    <button
                      type="button"
                      class="text-action"
                      :class="dish.status === 'ON_SALE' ? 'is-warn' : ''"
                      :disabled="dishBusyId === dish.id || (dish.status !== 'ON_SALE' && dish.auditStatus !== 'APPROVED')"
                      :title="dish.status !== 'ON_SALE' && dish.auditStatus !== 'APPROVED' ? '审核通过后才可上架' : undefined"
                      @click="toggleDishStatus(dish)"
                    >
                      {{ dishBusyId === dish.id && dishBusyType === 'status' ? '处理中…' : dish.status === 'ON_SALE' ? '下架' : '上架' }}
                    </button>
                    <button type="button" class="text-action is-danger" :disabled="dishBusyId === dish.id" @click="removeDish(dish)">
                      <el-icon><Delete /></el-icon>{{ dishBusyId === dish.id && dishBusyType === 'delete' ? '删除中…' : '删除' }}
                    </button>
                  </div>
                  <span class="dish-id mono">#{{ dish.id }}</span>
                </div>
              </div>
            </article>
          </div>

          <section class="surface-card dish-pagination-card">
            <PaginationBar :page="page" :size="size" :total="total" :page-sizes="[12, 24, 48]" unit="道" @change="handlePageChange" />
          </section>
        </template>
      </section>
    </div>

    <!-- 分类弹窗 -->
    <el-dialog
      v-model="catDialog.visible"
      :title="catDialog.mode === 'create' ? '新增分类' : '编辑分类'"
      width="460px"
      :close-on-click-modal="false"
      :before-close="handleCategoryDialogClose"
      append-to-body
    >
      <div class="dm-dialog">
        <div v-if="catDialog.error" class="inline-alert is-danger dialog-error" role="alert">
          <el-icon><WarningFilled /></el-icon><span>{{ catDialog.error }}</span>
        </div>
        <el-form label-position="top" @submit.prevent="submitCategory">
          <el-form-item label="分类名称" required>
            <el-input v-model="catDialog.form.name" placeholder="如 能量轻食碗" maxlength="30" show-word-limit :disabled="catDialog.submitting" />
          </el-form-item>
          <el-form-item label="排序值（0–999，越小越靠前）">
            <el-input-number v-model="catDialog.form.sortOrder" :min="0" :max="999" :step="1" :precision="0" controls-position="right" :disabled="catDialog.submitting" />
          </el-form-item>
        </el-form>
        <p class="dialog-note">同一商家下分类名称不可重复（后端返回 40006）；分类下存在菜品时不可删除（40007）。</p>
      </div>
      <template #footer>
        <el-button :disabled="catDialog.submitting" @click="catDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="catDialog.submitting" @click="submitCategory">
          {{ catDialog.submitting ? '正在保存…' : catDialog.mode === 'create' ? '创建分类' : '保存修改' }}
        </el-button>
      </template>
    </el-dialog>

    <!-- 菜品新增 / 编辑弹窗 -->
    <el-dialog
      v-model="dishDialog.visible"
      :title="dishDialog.mode === 'create' ? '新增菜品' : '编辑菜品'"
      width="740px"
      :close-on-click-modal="false"
      :before-close="handleDishDialogClose"
      append-to-body
    >
      <div class="dm-dialog">
        <div v-if="dishDialog.error" class="inline-alert is-danger dialog-error" role="alert">
          <el-icon><WarningFilled /></el-icon><span>{{ dishDialog.error }}</span>
        </div>
        <div v-if="!hasCategories" class="inline-alert is-warn">
          <el-icon><FolderAdd /></el-icon>
          <span>当前还没有菜品分类，请先关闭弹窗并在左侧「菜品分类」中创建分类，再新增菜品。</span>
        </div>

        <el-form label-position="top" @submit.prevent="submitDish">
          <div class="form-grid">
            <el-form-item label="菜品名称" required class="span-2">
              <el-input v-model="dishDialog.form.name" placeholder="如 香煎鸡胸能量碗" maxlength="60" show-word-limit :disabled="dishDialog.submitting" />
            </el-form-item>
            <el-form-item label="所属分类" required>
              <el-select v-model="dishDialog.form.categoryId" placeholder="请选择分类" :disabled="dishDialog.submitting" style="width: 100%">
                <el-option v-for="cat in categories" :key="cat.id" :label="cat.name" :value="cat.id" />
              </el-select>
            </el-form-item>
            <el-form-item label="重量（g，1–10000）" required>
              <el-input-number v-model="dishDialog.form.weightGrams" :min="1" :max="10000" :step="10" :precision="0" controls-position="right" :disabled="dishDialog.submitting" />
            </el-form-item>
            <el-form-item label="售价（元，最多两位小数）" required>
              <el-input-number v-model="dishDialog.form.price" :min="0.01" :max="99999" :step="1" :precision="2" controls-position="right" :disabled="dishDialog.submitting" />
            </el-form-item>
            <el-form-item label="图片地址（本地示例或自定义 URL）">
              <el-input v-model="dishDialog.form.imageUrl" placeholder="留空使用占位图；也可点选下方本地图片" maxlength="255" clearable :disabled="dishDialog.submitting" />
            </el-form-item>
            <el-form-item label="菜品描述（选填，≤255 字）" class="span-2">
              <el-input v-model="dishDialog.form.description" type="textarea" :rows="2" maxlength="255" show-word-limit placeholder="如：鸡胸 · 糙米 · 时蔬，现做轻食碗。" :disabled="dishDialog.submitting" />
            </el-form-item>
            <el-form-item label="上传实拍图" class="span-2">
              <input type="file" aria-label="上传菜品实拍图" accept="image/jpeg,image/png" :disabled="uploading || dishDialog.submitting" @change="uploadPhoto" />
              <small>{{ uploading ? '正在上传…' : '支持 JPG、PNG，最大 5 MB。保存后按原流程审核。' }}</small>
            </el-form-item>
            <el-form-item label="菜品图片" class="span-2">
              <div class="img-picker">
                <div class="img-preview">
                  <SmartImage :src="previewImage" :alt="dishDialog.form.name || '菜品图片预览'" :fallback="FALLBACK_DISH_IMAGE" />
                  <span class="img-preview-label">图片预览</span>
                </div>
                <div class="img-picker-main">
                  <div class="img-presets">
                    <button
                      v-for="(preset, index) in DISH_IMAGE_PRESETS"
                      :key="preset"
                      type="button"
                      class="img-preset"
                      :class="{ 'is-active': dishDialog.form.imageUrl === preset }"
                      :aria-label="`使用本地菜品占位图 ${index + 1}`"
                      :title="preset"
                      :disabled="dishDialog.submitting"
                      @click="pickPresetImage(preset)"
                    >
                      <SmartImage :src="preset" :alt="`本地菜品占位图 ${index + 1}`" :fallback="FALLBACK_DISH_IMAGE" />
                    </button>
                  </div>
                  <p class="img-tip">点击选择本地示例图（dish-01 ~ dish-14），或在上方输入自定义图片地址；图片加载失败会自动回退占位图。</p>
                </div>
              </div>
            </el-form-item>
          </div>
        </el-form>

        <div v-if="dishDialog.mode === 'edit'" class="inline-alert is-warn">
          <el-icon><WarningFilled /></el-icon>
          <span>保存修改后，该菜品会被强制重置为「待审核」并自动下架，需管理员重新审核通过后才可再次上架；历史订单快照不受影响。</span>
        </div>
        <div v-else class="inline-alert is-info">
          <el-icon><Clock /></el-icon>
          <span>新建菜品提交后默认为「待审核」+「已下架」，管理员审核通过后可在列表中上架售卖。</span>
        </div>
      </div>
      <template #footer>
        <el-button :disabled="dishDialog.submitting" @click="dishDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="dishDialog.submitting" :disabled="uploading || dishDialog.submitting || !hasCategories" @click="submitDish">
          {{ dishDialog.submitting ? '正在提交…' : dishDialog.mode === 'create' ? '提交审核' : '保存并重新提交审核' }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.dm-page {
  gap: 16px;
}
.dm-layout {
  display: grid;
  grid-template-columns: 264px minmax(0, 1fr);
  gap: 16px;
  align-items: start;
}

/* 分类面板 */
.cat-panel {
  overflow: hidden;
  position: sticky;
  top: calc(var(--wg-topbar-h) + 14px);
}
.cat-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 15px 14px 11px;
}
.cat-heading {
  display: flex;
  align-items: center;
  gap: 9px;
  min-width: 0;
}
.cat-icon {
  flex: none;
  width: 34px;
  height: 34px;
  border-radius: 10px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 17px;
  color: var(--wg-teal-700);
  background: linear-gradient(140deg, rgba(20, 184, 166, 0.15), rgba(56, 189, 248, 0.1));
}
.cat-title {
  font-size: 14.5px;
  font-weight: 750;
  color: var(--wg-ink-900);
  line-height: 1.4;
}
.cat-sub {
  font-size: 12px;
  color: var(--wg-ink-500);
  line-height: 1.5;
  margin-top: 1px;
}
.cat-body {
  padding: 0 9px 8px;
  display: flex;
  flex-direction: column;
  gap: 3px;
}
.cat-item {
  display: flex;
  align-items: center;
  gap: 4px;
  border-radius: 11px;
  border: 1px solid transparent;
  transition: all 0.18s ease;
  min-width: 0;
}
.cat-item:hover {
  background: #f6fafc;
  border-color: #eaf0f5;
}
.cat-item.is-active {
  background: linear-gradient(120deg, #eefbf9 0%, #f7fdfd 100%);
  border-color: #b8e3df;
  box-shadow: inset 0 0 0 1px rgba(20, 184, 166, 0.06);
}
.cat-all {
  margin-bottom: 3px;
  border-bottom: 1px dashed #e9eff5;
  border-radius: 10px;
  padding: 8px 8px;
  cursor: pointer;
  background: transparent;
  font-family: inherit;
  text-align: left;
  width: 100%;
}
.cat-main {
  flex: 1 1 auto;
  display: flex;
  flex-direction: column;
  gap: 1px;
  min-width: 0;
  padding: 7px 8px;
}
.cat-main-btn {
  border: 0;
  background: transparent;
  text-align: left;
  cursor: pointer;
  font-family: inherit;
}
.cat-name {
  font-size: 13px;
  font-weight: 650;
  color: var(--wg-ink-800);
  line-height: 1.45;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.cat-item.is-active .cat-name {
  color: var(--wg-teal-800);
}
.cat-meta {
  font-size: 11px;
  color: var(--wg-ink-400);
  line-height: 1.5;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.cat-count {
  flex: none;
  min-width: 24px;
  padding: 2px 6px;
  border-radius: 7px;
  text-align: center;
  font-size: 12px;
  font-weight: 700;
  color: var(--wg-ink-600);
  background: #f1f5f9;
  line-height: 1.5;
}
.cat-item.is-active .cat-count {
  color: var(--wg-teal-800);
  background: #d9f5f2;
}
.cat-actions {
  flex: none;
  display: flex;
  align-items: center;
  gap: 0;
  padding-right: 4px;
}
.cat-act {
  width: 26px;
  height: 26px;
  border: 0;
  border-radius: 7px;
  background: transparent;
  color: var(--wg-ink-400);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 13px;
  cursor: pointer;
  transition: all 0.18s ease;
}
.cat-act:hover {
  background: #eef8f7;
  color: var(--wg-teal-700);
}
.cat-act.is-danger:hover {
  background: #fff1f3;
  color: #be123c;
}
.cat-act:disabled {
  opacity: 0.4;
  cursor: not-allowed;
}
.cat-sk {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 11px 10px;
}
.cat-error {
  padding: 12px 10px;
  text-align: center;
  font-size: 13px;
  color: #a5142f;
  line-height: 1.6;
}
.cat-error .el-button {
  margin-top: 6px;
}
.cat-add-empty {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 5px;
  padding: 14px 8px;
  border: 1px dashed #d6e4ed;
  border-radius: 11px;
  background: #fbfdfe;
  color: var(--wg-teal-700);
  font-size: 13px;
  font-weight: 600;
  font-family: inherit;
  cursor: pointer;
}
.cat-add-empty:hover {
  border-color: #9bd6d0;
  background: #f4fbfa;
}
.cat-foot {
  display: flex;
  align-items: flex-start;
  gap: 5px;
  padding: 9px 14px 13px;
  border-top: 1px solid #f1f5f8;
  font-size: 12px;
  line-height: 1.6;
  color: var(--wg-ink-400);
}
.cat-foot .el-icon {
  flex: none;
  margin-top: 2px;
  font-size: 12px;
  color: #c09a67;
}

/* 右侧 */
.dish-area {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-width: 0;
}
.dish-filter-card {
  padding: 13px 15px 11px;
}
.dish-filter-card .filter-bar {
  gap: 8px;
}
.dish-filter-card .filter-grow {
  flex: 1 1 170px;
  max-width: 240px;
  min-width: 150px;
}
.dish-filter-card .filter-select {
  width: 136px;
}
.dish-filter-meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 5px 10px;
  margin-top: 9px;
  padding-top: 9px;
  border-top: 1px dashed #eaf0f5;
  font-size: 12px;
  color: var(--wg-ink-500);
}
.dish-filter-title b {
  font-weight: 700;
  color: var(--wg-ink-800);
}
.dot-sep {
  margin: 0 4px;
  color: var(--wg-ink-300);
}
.dish-filter-active {
  display: inline-flex;
  align-items: center;
  gap: 8px;
}
.dish-filter-active .link-text {
  font-size: 12px;
}
.dish-filter-tip {
  font-size: 12px;
  color: var(--wg-ink-400);
}
.dm-inline-warn {
  font-size: 13px;
  padding: 8px 10px;
}

.dish-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(268px, 1fr));
  gap: 12px;
  align-items: stretch;
}
.dish-state-card {
  overflow: hidden;
}
.dish-card {
  display: flex;
  flex-direction: column;
  border-radius: 17px;
  background: #fff;
  border: 1px solid rgba(213, 225, 236, 0.72);
  box-shadow: var(--wg-shadow-card);
  overflow: hidden;
  transition:
    transform 0.2s ease,
    box-shadow 0.2s ease,
    border-color 0.2s ease;
  min-width: 0;
}
.dish-card:hover {
  transform: translateY(-2px);
  border-color: #b9e1dd;
  box-shadow: 0 24px 46px -34px rgba(13, 148, 136, 0.5);
}
.dish-cover {
  position: relative;
  height: 128px;
  background: #edf4f8;
  overflow: hidden;
}
.dish-cover :deep(.smart-image img) {
  transition: transform 0.4s ease;
}
.dish-card:hover .dish-cover :deep(.smart-image img) {
  transform: scale(1.035);
}
.dish-badges {
  position: absolute;
  left: 9px;
  top: 9px;
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  z-index: 1;
}
.dish-badges :deep(.status-tag) {
  box-shadow: 0 5px 12px -7px rgba(8, 28, 52, 0.45);
}
.dish-sales {
  position: absolute;
  right: 9px;
  bottom: 9px;
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 11px;
  font-weight: 650;
  color: #eafcfa;
  background: rgba(8, 32, 52, 0.7);
  backdrop-filter: blur(4px);
  z-index: 1;
}
.dish-body {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 11px 12px 9px;
  min-width: 0;
}
.dish-title-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 7px;
}
.dish-name {
  font-size: 14px;
  font-weight: 700;
  color: var(--wg-ink-900);
  line-height: 1.45;
  letter-spacing: -0.005em;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  min-width: 0;
}
.dish-cat {
  flex: none;
  max-width: 108px;
  padding: 1px 7px;
  border-radius: 6px;
  font-size: 11px;
  font-weight: 600;
  color: #47647b;
  background: #f1f6f9;
  border: 1px solid #e9f0f5;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.dish-desc {
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  font-size: 12px;
  line-height: 1.6;
  color: var(--wg-ink-500);
  min-height: 35px;
}
.dish-meta-row {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 3px 8px;
}
.dish-price {
  font-family: var(--wg-font-display);
  font-size: 18px;
  font-weight: 800;
  letter-spacing: -0.02em;
  color: var(--wg-teal-700);
  line-height: 1.2;
}
.dish-spec {
  font-size: 12px;
  color: var(--wg-ink-500);
}
.dish-updated {
  margin-left: auto;
  font-size: 11px;
  color: var(--wg-ink-400);
  white-space: nowrap;
}
.dish-audit-note {
  display: flex;
  align-items: flex-start;
  gap: 5px;
  padding: 6px 8px;
  border-radius: 9px;
  font-size: 12px;
  line-height: 1.55;
  color: #5d7085;
  background: #f6f9fb;
  border: 1px solid #edf2f6;
  word-break: break-word;
}
.dish-audit-note .el-icon {
  flex: none;
  font-size: 12px;
  margin-top: 2px;
}
.dish-audit-note b {
  font-weight: 700;
}
.dish-audit-note.is-rejected {
  color: #9f1f37;
  background: #fff4f6;
  border-color: #fbdde3;
}
.dish-audit-note.is-rejected .el-icon {
  color: #e11d48;
}
.dish-audit-note.is-pending {
  color: #8a5a12;
  background: #fffaf0;
  border-color: #f8e9cf;
}
.dish-audit-note.is-pending .el-icon {
  color: #d97706;
}
.dish-audit-note.is-approved {
  color: #0d6b5a;
  background: #f1fbf8;
  border-color: #d4efea;
}
.dish-audit-note.is-approved .el-icon {
  color: var(--wg-teal-600);
}
.dish-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  margin-top: auto;
  padding-top: 7px;
  border-top: 1px dashed #edf2f7;
}
.dish-foot-left {
  display: flex;
  align-items: center;
  gap: 1px;
  flex-wrap: wrap;
}
.dish-foot-left .text-action {
  padding: 4px 6px;
  font-size: 13px;
}
.dish-foot-left .text-action .el-icon {
  font-size: 12px;
}
.dish-foot-left .text-action.is-warn {
  color: #b45309;
}
.dish-foot-left .text-action.is-warn:hover {
  background: #fff6e5;
}
.dish-id {
  font-size: 11px;
  color: var(--wg-ink-300);
}
.dish-skeleton {
  padding: 10px;
  gap: 0;
}
.dish-sk-foot {
  display: flex;
  justify-content: space-between;
  margin-top: 13px;
  padding-top: 9px;
  border-top: 1px dashed #edf2f7;
}
.dish-pagination-card {
  overflow: hidden;
}

/* 弹窗 */
.dm-dialog {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.dialog-error {
  font-size: 12px;
  padding: 9px 11px;
  line-height: 1.6;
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
  margin-bottom: 13px;
}
.form-grid :deep(.el-form-item__label) {
  font-size: 12px;
  padding-bottom: 4px !important;
}
.dialog-note {
  font-size: 12px;
  line-height: 1.65;
  color: var(--wg-ink-400);
}
.img-picker {
  display: flex;
  gap: 11px;
  width: 100%;
  align-items: flex-start;
}
.img-preview {
  position: relative;
  flex: none;
  width: 132px;
  height: 92px;
  border-radius: 12px;
  overflow: hidden;
  border: 1px solid #e1eaf1;
  background: #edf4f8;
}
.img-preview-label {
  position: absolute;
  left: 6px;
  bottom: 6px;
  padding: 1px 6px;
  border-radius: 5px;
  font-size: 11px;
  font-weight: 600;
  color: #eafcfa;
  background: rgba(8, 32, 52, 0.68);
}
.img-picker-main {
  flex: 1;
  min-width: 0;
}
.img-presets {
  display: grid;
  grid-template-columns: repeat(7, 1fr);
  gap: 5px;
}
.img-preset {
  padding: 0;
  border: 1.5px solid transparent;
  border-radius: 8px;
  overflow: hidden;
  aspect-ratio: 4 / 3;
  background: #edf4f8;
  cursor: pointer;
  transition: all 0.16s ease;
}
.img-preset:hover {
  border-color: #8fd4cd;
}
.img-preset.is-active {
  border-color: var(--wg-teal-500);
  box-shadow: 0 0 0 2px rgba(20, 184, 166, 0.16);
}
.img-preset:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}
.img-tip {
  margin-top: 6px;
  font-size: 12px;
  line-height: 1.55;
  color: var(--wg-ink-400);
}

@media (max-width: 1023px) {
  .dm-layout {
    grid-template-columns: 1fr;
  }
  .cat-panel {
    position: static;
  }
  .cat-body {
    flex-direction: row;
    flex-wrap: wrap;
    gap: 5px;
    padding: 0 12px 10px;
  }
  .cat-all {
    width: auto;
    margin-bottom: 0;
    border-bottom: 1px solid transparent;
    padding: 7px 10px;
    flex-direction: row;
    align-items: center;
    gap: 6px;
    background: #f4f9fb;
    border: 1px solid #e9f0f5;
  }
  .cat-item {
    flex: 0 1 auto;
    border-color: #edf2f6;
    background: #fbfdfe;
  }
  .cat-main {
    padding: 6px 5px 6px 9px;
  }
  .cat-meta {
    display: none;
  }
  .cat-actions {
    padding-right: 2px;
  }
  .cat-foot {
    display: none;
  }
  .cat-error {
    width: 100%;
  }
}
@media (max-width: 767px) {
  .dish-grid {
    grid-template-columns: 1fr;
  }
  .dish-filter-card {
    padding: 11px 12px 9px;
  }
  .dish-filter-card .filter-grow {
    flex: 1 1 100%;
    max-width: none;
  }
  .dish-filter-card .filter-select {
    flex: 1 1 120px;
    width: auto;
  }
  .form-grid {
    grid-template-columns: 1fr;
  }
  .form-grid .span-2 {
    grid-column: auto;
  }
  .img-picker {
    flex-direction: column;
  }
  .img-preview {
    width: 100%;
    height: 120px;
  }
  .img-presets {
    grid-template-columns: repeat(7, 1fr);
  }
}
</style>
