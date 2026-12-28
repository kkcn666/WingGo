<script setup lang="ts">
/**
 * 商家 · 店铺信息（契约 D-06 / D-07 / D-21 / D-22，含评价摘要）
 * - 仅本店数据；展示店铺资料、审核状态、取餐点示意坐标
 * - 已通过审核商家可编辑资料（修改不会改变审核状态）并查看评价摘要与最近评价
 * - 待审核 / 已驳回商家仅可查看审核状态与店铺资料（不请求评价接口），审核通过后自动解锁
 */
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import {
  ChatDotRound,
  CircleCheck,
  Clock,
  Dish,
  Edit,
  Location,
  Lock,
  Phone,
  Refresh,
  Shop,
  StarFilled,
  User,
  WarningFilled,
} from '@element-plus/icons-vue'
import {
  getErrorMessage,
  getMerchantProfile,
  getMerchantReviews,
  getMerchantReviewSummary,
  updateMerchantProfile,
  type MerchantProfilePayload,
  type MerchantVO,
  type ReviewSummaryVO,
  type ReviewVO,
} from '@/api'
import EmptyState from '@/components/EmptyState.vue'
import ErrorState from '@/components/ErrorState.vue'
import CoordPicker from '@/components/CoordPicker.vue'
import PageHeader from '@/components/PageHeader.vue'
import SmartImage from '@/components/SmartImage.vue'
import StatusTag from '@/components/StatusTag.vue'
import { useAuthStore } from '@/stores/auth'
import { merchantStatusHint } from '@/utils/access'
import { FALLBACK_LOGO_IMAGE } from '@/utils/constants'
import { formatDateTime, formatRating, initialOf } from '@/utils/format'

const LOGO_PRESETS = ['/images/merchant-01.svg', '/images/merchant-02.svg']
const PHONE_RE = /^1[3-9]\d{9}$/

const auth = useAuthStore()
const isApproved = computed(() => auth.isApprovedMerchant)

/* ------------------------------ 店铺资料 ------------------------------ */
const profile = ref<MerchantVO | null>(null)
const loading = ref(false)
const error = ref('')
let profileSeq = 0

const statusHint = computed(() => merchantStatusHint(auth.user))

async function loadProfile(silent = false): Promise<void> {
  const seq = ++profileSeq
  if (!silent) loading.value = true
  try {
    const data = await getMerchantProfile({ silent: true })
    if (seq !== profileSeq) return
    profile.value = data
    error.value = ''
    // 以服务端最新审核状态同步登录态（如管理员刚刚审核通过，可即时解锁工作台菜单）
    auth.syncMerchantProfile(data)
  } catch (err) {
    if (seq !== profileSeq) return
    error.value = getErrorMessage(err, '店铺资料加载失败，请稍后重试')
  } finally {
    if (seq === profileSeq) loading.value = false
  }
}

/* ------------------------------ 编辑资料 ------------------------------ */
interface ShopForm {
  shopName: string
  contactName: string
  contactPhone: string
  businessHours: string
  addressDetail: string
  description: string
  logoUrl: string
  pickupX: number
  pickupY: number
}

const editMode = ref(false)
const saving = ref(false)
const formError = ref('')
const form = reactive<ShopForm>({
  shopName: '',
  contactName: '',
  contactPhone: '',
  businessHours: '',
  addressDetail: '',
  description: '',
  logoUrl: '',
  pickupX: 500,
  pickupY: 500,
})

const logoPreview = computed(() => form.logoUrl.trim() || '')

function startEdit(): void {
  const data = profile.value
  if (!data || !isApproved.value) return
  Object.assign(form, {
    shopName: data.shopName || '',
    contactName: data.contactName || '',
    contactPhone: data.contactPhone || '',
    businessHours: data.businessHours || '',
    addressDetail: data.addressDetail || '',
    description: data.description || '',
    logoUrl: data.logoUrl || '',
    pickupX: Number(data.pickupX) || 0,
    pickupY: Number(data.pickupY) || 0,
  })
  formError.value = ''
  editMode.value = true
}

function cancelEdit(): void {
  if (saving.value) return
  editMode.value = false
  formError.value = ''
}

function pickLogo(url: string): void {
  form.logoUrl = url
  formError.value = ''
}

function validateForm(): string {
  const shopName = form.shopName.trim()
  const contactName = form.contactName.trim()
  const phone = form.contactPhone.trim()
  const hours = form.businessHours.trim()
  const address = form.addressDetail.trim()
  const desc = form.description.trim()
  const logo = form.logoUrl.trim()
  if (!shopName) return '请输入店铺名称'
  if (Array.from(shopName).length > 30) return '店铺名称不能超过 30 个字'
  if (!contactName) return '请输入负责人姓名'
  if (Array.from(contactName).length > 30) return '负责人姓名不能超过 30 个字'
  if (!phone) return '请输入联系电话'
  if (!PHONE_RE.test(phone)) return '联系电话须为 11 位大陆手机号'
  if (!hours) return '请输入营业时间（如 10:00-21:30）'
  if (Array.from(hours).length > 30) return '营业时间不能超过 30 个字'
  if (!address) return '请输入店铺地址'
  if (Array.from(address).length > 120) return '店铺地址不能超过 120 个字'
  if (Array.from(desc).length > 255) return '店铺简介不能超过 255 个字'
  if (logo.length > 255) return 'Logo 图片地址不能超过 255 个字符'
  if (!Number.isFinite(form.pickupX) || form.pickupX < 0 || form.pickupX > 1000) return '取餐点 X 坐标须在 0–1000 之间'
  if (!Number.isFinite(form.pickupY) || form.pickupY < 0 || form.pickupY > 1000) return '取餐点 Y 坐标须在 0–1000 之间'
  return ''
}

async function saveProfile(): Promise<void> {
  if (saving.value || !profile.value) return
  const message = validateForm()
  if (message) {
    formError.value = message
    return
  }
  const payload: MerchantProfilePayload = {
    shopName: form.shopName.trim(),
    contactName: form.contactName.trim(),
    contactPhone: form.contactPhone.trim(),
    businessHours: form.businessHours.trim(),
    addressDetail: form.addressDetail.trim(),
    description: form.description.trim(),
    logoUrl: form.logoUrl.trim(),
    pickupX: Math.round(form.pickupX * 100) / 100,
    pickupY: Math.round(form.pickupY * 100) / 100,
  }
  saving.value = true
  formError.value = ''
  try {
    const updated = await updateMerchantProfile(payload, { silent: true })
    profile.value = updated
    auth.syncMerchantProfile(updated)
    editMode.value = false
    ElMessage.success('店铺资料已保存；资料修改不会改变审核状态')
  } catch (err) {
    formError.value = getErrorMessage(err, '保存店铺资料失败，请稍后重试')
  } finally {
    saving.value = false
  }
}

/* ------------------------------ 评价摘要与最近评价 ------------------------------ */
const summary = ref<ReviewSummaryVO | null>(null)
const reviews = ref<ReviewVO[]>([])
const reviewsTotal = ref(0)
const reviewLoading = ref(false)
const summaryError = ref('')
const reviewsError = ref('')
let reviewSeq = 0

const distributionRows = computed(() => {
  const list = summary.value?.ratingDistribution ?? []
  const totalCount = summary.value?.reviewCount ?? 0
  return [5, 4, 3, 2, 1].map((rating) => {
    const count = list.find((item) => item.rating === rating)?.count ?? 0
    return { rating, count, percent: totalCount > 0 ? Math.round((count / totalCount) * 1000) / 10 : 0 }
  })
})

async function loadReviews(silent = false): Promise<void> {
  if (!isApproved.value) return
  const seq = ++reviewSeq
  if (!silent) reviewLoading.value = true
  const [summaryRes, listRes] = await Promise.allSettled([
    getMerchantReviewSummary({ silent: true }),
    getMerchantReviews({ page: 1, size: 5 }, { silent: true }),
  ])
  if (seq !== reviewSeq) return
  if (summaryRes.status === 'fulfilled') {
    summary.value = summaryRes.value
    summaryError.value = ''
  } else {
    summaryError.value = getErrorMessage(summaryRes.reason, '评价摘要加载失败')
  }
  if (listRes.status === 'fulfilled') {
    reviews.value = listRes.value.items
    reviewsTotal.value = listRes.value.total
    reviewsError.value = ''
  } else {
    reviewsError.value = getErrorMessage(listRes.reason, '最近评价加载失败')
  }
  reviewLoading.value = false
}

function retryReviews(): void {
  void loadReviews()
}

/* ------------------------------ 加载与同步 ------------------------------ */
function refreshAll(): void {
  void loadProfile()
  if (isApproved.value) void loadReviews()
}

watch(isApproved, (approved) => {
  if (approved) void loadReviews()
})

onMounted(async () => {
  await loadProfile()
  if (!editMode.value) {
    /* 加载成功后 isApproved 可能由 syncMerchantProfile 更新并触发 watch；此处兜底首次加载 */
    if (isApproved.value && summary.value === null && !reviewLoading.value) void loadReviews()
  }
})
</script>

<template>
  <div class="page shop-page">
    <PageHeader
      eyebrow="STORE PROFILE · 店铺信息"
      title="店铺信息"
      description="查看并维护本店基础资料、营业时间与取餐点示意坐标，同时查看顾客评价摘要；仅展示本店数据。"
    >
      <template #actions>
        <el-button :icon="Refresh" :loading="loading || reviewLoading" @click="refreshAll">刷新</el-button>
        <el-button v-if="isApproved && !editMode && profile" type="primary" :icon="Edit" @click="startEdit">编辑店铺资料</el-button>
      </template>
    </PageHeader>

    <!-- 待审核 / 已驳回提示 -->
    <section v-if="!isApproved && profile" class="status-banner" :class="profile.status === 'REJECTED' ? 'is-rejected' : 'is-pending'">
      <span class="sb-icon" aria-hidden="true">
        <el-icon><WarningFilled v-if="profile.status === 'REJECTED'" /><Clock v-else /></el-icon>
      </span>
      <div class="sb-main">
        <p class="sb-title">{{ statusHint.title }}</p>
        <p class="sb-desc">{{ statusHint.description }}</p>
        <div class="sb-meta">
          <span>当前状态：<StatusTag kind="audit" :value="profile.status" :label="profile.statusLabel" size="sm" /></span>
          <span v-if="profile.auditedAt">审核时间：{{ formatDateTime(profile.auditedAt, 'minute') }}</span>
          <span v-if="profile.auditRemark" class="sb-remark">审核意见：{{ profile.auditRemark }}</span>
        </div>
      </div>
      <span class="sb-lock"><el-icon><Lock /></el-icon>资料只读</span>
    </section>

    <!-- 首次加载失败 -->
    <section v-if="error && !profile" class="surface-card shop-error">
      <ErrorState title="店铺资料加载失败" :message="error" :retrying="loading" @retry="loadProfile()" />
    </section>

    <!-- 首次加载骨架 -->
    <div v-else-if="loading && !profile" class="shop-layout">
      <div class="shop-main">
        <div class="surface-card shop-sk-hero">
          <div class="sk" style="width: 86px; height: 86px; border-radius: 20px"></div>
          <div class="shop-sk-col">
            <div class="sk sk-line" style="width: 36%; height: 20px"></div>
            <div class="sk sk-line" style="width: 64%; height: 11px"></div>
            <div class="sk sk-line" style="width: 48%; height: 11px"></div>
          </div>
        </div>
        <div class="surface-card" style="padding: 18px">
          <div class="sk sk-line" style="width: 24%; height: 14px"></div>
          <div class="sk sk-line" style="width: 82%; margin-top: 14px"></div>
          <div class="sk sk-line" style="width: 68%; margin-top: 9px"></div>
          <div class="sk sk-line" style="width: 74%; margin-top: 9px"></div>
        </div>
      </div>
      <div class="shop-side">
        <div class="surface-card shop-sk-side">
          <div class="sk sk-line" style="width: 40%; height: 14px"></div>
          <div class="sk" style="width: 120px; height: 42px; margin-top: 14px"></div>
          <div class="sk sk-line" style="width: 78%; margin-top: 14px"></div>
          <div class="sk sk-line" style="width: 66%; margin-top: 9px"></div>
          <div class="sk sk-line" style="width: 70%; margin-top: 9px"></div>
        </div>
      </div>
    </div>

    <template v-else-if="profile">
      <div class="shop-layout">
        <!-- 左：店铺主体 -->
        <div class="shop-main">
          <section class="shop-hero surface-card">
            <div class="shop-hero-decor" aria-hidden="true"></div>
            <div class="shop-hero-main">
              <span class="shop-logo">
                <SmartImage :src="profile.logoUrl" :alt="profile.shopName" :fallback="FALLBACK_LOGO_IMAGE" />
              </span>
              <div class="shop-title-main">
                <div class="shop-name-row">
                  <h2 class="shop-name">{{ profile.shopName }}</h2>
                  <StatusTag kind="audit" :value="profile.status" :label="profile.statusLabel" />
                </div>
                <p class="shop-intro">{{ profile.description || '商家暂未填写店铺简介。' }}</p>
                <div class="shop-chips">
                  <span class="shop-chip is-rating"><el-icon><StarFilled /></el-icon>{{ formatRating(profile.rating) }} 分 · {{ profile.reviewCount }} 条评价</span>
                  <span class="shop-chip"><el-icon><Dish /></el-icon>菜品 {{ profile.dishCount }} 道</span>
                  <span class="shop-chip"><el-icon><Clock /></el-icon>营业 {{ profile.businessHours || '—' }}</span>
                  <span class="shop-chip"><el-icon><Location /></el-icon>取餐点 ({{ Math.round(profile.pickupX) }}, {{ Math.round(profile.pickupY) }})</span>
                </div>
              </div>
            </div>
          </section>

          <!-- 查看模式 -->
          <section v-if="!editMode" class="surface-card shop-info-card">
            <header class="card-head">
              <div class="card-heading">
                <span class="card-icon" aria-hidden="true"><el-icon><Shop /></el-icon></span>
                <div>
                  <div class="card-title-row">
                    <h2 class="card-title">店铺资料</h2>
                    <span class="soft-pill">{{ isApproved ? '可编辑' : '只读' }}</span>
                  </div>
                  <p class="card-desc">资料修改不会改变审核状态；店铺名称全局唯一（重名由后端返回 40016）。</p>
                </div>
              </div>
              <div class="card-actions">
                <el-button v-if="isApproved" type="primary" plain :icon="Edit" @click="startEdit">编辑资料</el-button>
                <span v-else class="readonly-tag"><el-icon><Lock /></el-icon>审核通过后可编辑</span>
              </div>
            </header>
            <div class="card-body">
              <dl class="shop-view-grid">
                <div>
                  <dt><el-icon><Shop /></el-icon>店铺名称</dt>
                  <dd>{{ profile.shopName }}</dd>
                </div>
                <div>
                  <dt><el-icon><User /></el-icon>负责人</dt>
                  <dd>{{ profile.contactName || '—' }}</dd>
                </div>
                <div>
                  <dt><el-icon><Phone /></el-icon>联系电话</dt>
                  <dd class="num">{{ profile.contactPhone || '—' }}</dd>
                </div>
                <div>
                  <dt><el-icon><Clock /></el-icon>营业时间</dt>
                  <dd>{{ profile.businessHours || '—' }}</dd>
                </div>
                <div class="is-wide">
                  <dt><el-icon><Location /></el-icon>店铺地址</dt>
                  <dd>{{ profile.addressDetail || '—' }}</dd>
                </div>
                <div class="is-wide">
                  <dt><el-icon><Location /></el-icon>取餐点示意坐标（0–1000，教学模拟）</dt>
                  <dd>
                    <span class="coord-pill">X <b class="num">{{ profile.pickupX }}</b></span>
                    <span class="coord-pill">Y <b class="num">{{ profile.pickupY }}</b></span>
                    <span class="coord-note">用于调度候选距离计算与模拟航线，非真实地理定位</span>
                  </dd>
                </div>
                <div class="is-wide">
                  <dt><el-icon><ChatDotRound /></el-icon>店铺简介</dt>
                  <dd>{{ profile.description || '暂未填写店铺简介。' }}</dd>
                </div>
              </dl>
              <div class="shop-view-foot">
                <span>申请提交：{{ formatDateTime(profile.createdAt, 'minute') }}</span>
                <span>最近更新：{{ formatDateTime(profile.updatedAt, 'minute') }}</span>
                <span>审核时间：{{ formatDateTime(profile.auditedAt, 'minute') }}</span>
              </div>
            </div>
          </section>

          <!-- 编辑模式 -->
          <section v-else class="surface-card shop-edit-card">
            <header class="card-head">
              <div class="card-heading">
                <span class="card-icon" aria-hidden="true"><el-icon><Edit /></el-icon></span>
                <div>
                  <div class="card-title-row">
                    <h2 class="card-title">编辑店铺资料</h2>
                    <span class="soft-pill is-teal">仅修改本店资料</span>
                  </div>
                  <p class="card-desc">保存后将立即更新店铺资料，但不会修改审核状态；请确保店铺名称、联系电话与取餐点信息真实有效。</p>
                </div>
              </div>
            </header>
            <div class="card-body">
              <div v-if="formError" class="inline-alert is-danger shop-form-error" role="alert">
                <el-icon><WarningFilled /></el-icon><span>{{ formError }}</span>
              </div>
              <el-form label-position="top" @submit.prevent="saveProfile">
                <div class="shop-form-grid">
                  <el-form-item label="店铺名称" required>
                    <el-input v-model="form.shopName" placeholder="如 云栈轻食·东区店" maxlength="30" show-word-limit :disabled="saving" />
                  </el-form-item>
                  <el-form-item label="负责人" required>
                    <el-input v-model="form.contactName" placeholder="负责人姓名" maxlength="30" :disabled="saving" />
                  </el-form-item>
                  <el-form-item label="联系电话" required>
                    <el-input v-model="form.contactPhone" placeholder="11 位大陆手机号" maxlength="11" :disabled="saving" />
                  </el-form-item>
                  <el-form-item label="营业时间" required>
                    <el-input v-model="form.businessHours" placeholder="如 10:00-21:30" maxlength="30" :disabled="saving" />
                  </el-form-item>
                  <el-form-item label="店铺地址" required class="span-2">
                    <el-input v-model="form.addressDetail" placeholder="如 东区食堂一层 A12 档口" maxlength="120" show-word-limit :disabled="saving" />
                  </el-form-item>
                  <el-form-item label="店铺简介（≤255 字）" class="span-2">
                    <el-input v-model="form.description" type="textarea" :rows="2" maxlength="255" show-word-limit placeholder="一句话介绍你的店铺与招牌菜品…" :disabled="saving" />
                  </el-form-item>
                  <el-form-item label="店铺 Logo" class="span-2">
                    <div class="logo-picker">
                      <div class="logo-preview">
                        <SmartImage :src="logoPreview" :alt="form.shopName || '店铺 Logo 预览'" :fallback="FALLBACK_LOGO_IMAGE" />
                      </div>
                      <div class="logo-picker-main">
                        <el-input v-model="form.logoUrl" placeholder="留空使用占位图，或输入自定义 Logo 地址" maxlength="255" clearable :disabled="saving" />
                        <div class="logo-presets">
                          <button
                            v-for="(preset, index) in LOGO_PRESETS"
                            :key="preset"
                            type="button"
                            class="logo-preset"
                            :class="{ 'is-active': form.logoUrl === preset }"
                            :aria-label="`使用本地店铺占位图 ${index + 1}`"
                            :disabled="saving"
                            @click="pickLogo(preset)"
                          >
                            <SmartImage :src="preset" :alt="`本地店铺占位图 ${index + 1}`" :fallback="FALLBACK_LOGO_IMAGE" />
                          </button>
                          <span class="logo-tip">可选本地示例图，或填写自定义图片地址；加载失败自动回退占位图。</span>
                        </div>
                      </div>
                    </div>
                  </el-form-item>
                  <el-form-item label="取餐点示意坐标（0–1000）" class="span-2">
                    <CoordPicker
                      :x="form.pickupX"
                      :y="form.pickupY"
                      :disabled="saving"
                      @update:x="form.pickupX = $event"
                      @update:y="form.pickupY = $event"
                    />
                  </el-form-item>
                </div>
              </el-form>
              <div class="shop-form-actions">
                <span class="shop-form-note">保存后立即生效；若需修改审核状态，请等待平台审核。当前登录状态不会因此退出。</span>
                <div class="shop-form-btns">
                  <el-button :disabled="saving" @click="cancelEdit">取消</el-button>
                  <el-button type="primary" :loading="saving" @click="saveProfile">{{ saving ? '正在保存…' : '保存店铺资料' }}</el-button>
                </div>
              </div>
            </div>
          </section>
        </div>

        <!-- 右：审核状态 / 评价摘要 -->
        <aside class="shop-side">
          <!-- 非通过商家：审核说明卡 -->
          <section v-if="!isApproved" class="surface-card review-locked-card">
            <div class="rl-head">
              <span class="rl-icon" aria-hidden="true"><el-icon><Lock /></el-icon></span>
              <div>
                <h3 class="rl-title">评价摘要与顾客评价</h3>
                <p class="rl-sub">店铺通过平台审核并开始营业后，可在此查看评分与顾客评价。</p>
              </div>
            </div>
            <ul class="rl-steps">
              <li class="is-done"><span class="rl-step-dot"><el-icon><CircleCheck /></el-icon></span><span><b>提交入驻申请</b><small>店铺资料已提交，等待平台审核</small></span></li>
              <li :class="{ 'is-current': profile.status === 'PENDING', 'is-rejected': profile.status === 'REJECTED' }">
                <span class="rl-step-dot">2</span>
                <span><b>平台管理员审核</b><small>{{ profile.status === 'REJECTED' ? '申请被驳回，请根据审核意见修改后重新提交' : '审核通过后角色升级为商家，解锁接单工作台与菜品管理' }}</small></span>
              </li>
              <li :class="{ 'is-current': profile.status === 'APPROVED' }"><span class="rl-step-dot">3</span><span><b>开始营业与评价</b><small>顾客确认收货后可评价，评分聚合展示在店铺与工作台</small></span></li>
            </ul>
            <div class="rl-foot">
              <el-icon><ChatDotRound /></el-icon>
              <span>当前为{{ profile.statusLabel }}状态，评价接口仅在审核通过后开放；此处暂不展示数据。</span>
            </div>
          </section>

          <!-- 已通过：评价摘要 -->
          <template v-else>
            <section class="surface-card review-summary-card">
              <header class="card-head">
                <div class="card-heading">
                  <span class="card-icon" aria-hidden="true"><el-icon><StarFilled /></el-icon></span>
                  <div>
                    <div class="card-title-row">
                      <h2 class="card-title">评价摘要</h2>
                    </div>
                    <p class="card-desc">来自本店已评价订单的真实聚合。</p>
                  </div>
                </div>
                <div class="card-actions">
                  <el-button size="small" text :icon="Refresh" :loading="reviewLoading" @click="retryReviews">刷新</el-button>
                </div>
              </header>
              <div class="card-body">
                <div v-if="reviewLoading && !summary" class="review-sk">
                  <div class="sk" style="width: 96px; height: 50px; border-radius: 10px"></div>
                  <div class="sk sk-line" style="width: 70%; margin-top: 14px"></div>
                  <div class="sk sk-line" style="width: 60%; margin-top: 9px"></div>
                </div>
                <ErrorState v-else-if="summaryError && !summary" compact title="评价摘要加载失败" :message="summaryError" :retrying="reviewLoading" @retry="retryReviews" />
                <template v-else-if="summary">
                  <div class="rs-top">
                    <div class="rs-score">
                      <span class="rs-score-value num">{{ formatRating(summary.averageRating) }}</span>
                      <span class="rs-score-unit">/ 5.0</span>
                    </div>
                    <div class="rs-top-right">
                      <div class="rs-stars" :aria-label="`平均评分 ${formatRating(summary.averageRating)} 星`">
                        <el-icon v-for="n in 5" :key="n" :class="{ 'is-on': n <= Math.round(Number(summary.averageRating) || 0) }"><StarFilled /></el-icon>
                      </div>
                      <span class="rs-count">共 {{ summary.reviewCount }} 条顾客评价</span>
                    </div>
                  </div>
                  <ul class="rs-dist" aria-label="星级分布">
                    <li v-for="row in distributionRows" :key="row.rating">
                      <span class="rsd-label">{{ row.rating }} 星</span>
                      <span class="rsd-track"><i :style="{ width: `${row.percent}%` }"></i></span>
                      <span class="rsd-count num">{{ row.count }}</span>
                      <span class="rsd-pct num">{{ row.percent }}%</span>
                    </li>
                  </ul>
                  <div v-if="summary.reviewCount === 0" class="rs-empty">暂无评价数据：顾客确认收货并完成评价后，这里会展示平均分与星级分布。</div>
                  <div v-if="summaryError" class="inline-alert is-warn rs-warn">刷新失败：{{ summaryError }}</div>
                </template>
                <EmptyState v-else compact title="暂无评价摘要" description="顾客完成评价后，这里会展示评分与星级分布。" />
              </div>
            </section>

            <!-- 最近评价 -->
            <section class="surface-card recent-reviews-card">
              <header class="card-head">
                <div class="card-heading">
                  <span class="card-icon" aria-hidden="true"><el-icon><ChatDotRound /></el-icon></span>
                  <div>
                    <div class="card-title-row">
                      <h2 class="card-title">最近顾客评价</h2>
                      <span v-if="reviewsTotal > 0" class="soft-pill">{{ reviewsTotal }} 条</span>
                    </div>
                    <p class="card-desc">最新 5 条评价，按评价时间倒序。</p>
                  </div>
                </div>
              </header>
              <div class="card-body rr-body">
                <div v-if="reviewLoading && reviews.length === 0" class="review-sk">
                  <div v-for="n in 2" :key="n" class="rr-sk-row">
                    <div class="sk" style="width: 30px; height: 30px; border-radius: 50%"></div>
                    <div style="flex: 1">
                      <div class="sk sk-line" style="width: 36%"></div>
                      <div class="sk sk-line" style="width: 82%; height: 10px; margin-top: 8px"></div>
                    </div>
                  </div>
                </div>
                <ErrorState v-else-if="reviewsError && reviews.length === 0" compact title="最近评价加载失败" :message="reviewsError" :retrying="reviewLoading" @retry="retryReviews" />
                <template v-else-if="reviews.length > 0">
                  <div v-if="reviewsError" class="inline-alert is-warn rr-warn">刷新失败：{{ reviewsError }}</div>
                  <ul class="rr-list">
                    <li v-for="review in reviews" :key="review.id" class="rr-item">
                      <div class="rr-head">
                        <span class="rr-avatar" aria-hidden="true">{{ initialOf(review.userNickname) }}</span>
                        <div class="rr-who">
                          <span class="rr-name">{{ review.userNickname || '匿名顾客' }}</span>
                          <span class="rr-time">{{ formatDateTime(review.createdAt, 'minute') }}</span>
                        </div>
                        <span class="rr-stars" :aria-label="`评分 ${review.rating} 星`">
                          <el-icon v-for="n in 5" :key="n" :class="{ 'is-on': n <= review.rating }"><StarFilled /></el-icon>
                        </span>
                      </div>
                      <p class="rr-content">{{ review.content || '顾客未填写文字评价，仅给出星级评分。' }}</p>
                      <div v-if="review.tags && review.tags.length" class="rr-tags">
                        <span v-for="tag in review.tags" :key="tag" class="soft-pill is-teal">{{ tag }}</span>
                      </div>
                      <span class="rr-order mono">订单 {{ review.orderNo }}</span>
                    </li>
                  </ul>
                  <p v-if="reviewsTotal > reviews.length" class="rr-more">仅展示最新 {{ reviews.length }} 条，共 {{ reviewsTotal }} 条评价。</p>
                </template>
                <EmptyState v-else compact title="暂无顾客评价" description="顾客确认收货后可在点餐平台评价；新评价会展示在这里。" />
              </div>
            </section>
          </template>

          <div class="inline-alert is-info shop-side-note">
            <el-icon><Lock /></el-icon>
            <span>数据隔离：店铺资料、评价摘要与评价列表均只返回当前登录商家的本店数据（越权由后端返回 403 / 30001）。</span>
          </div>
        </aside>
      </div>
    </template>
  </div>
</template>

<style scoped>
.shop-page {
  gap: 16px;
}

/* 状态横幅 */
.status-banner {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  padding: 14px 16px;
  border-radius: 16px;
  background: #fffaf0;
  border: 1px solid #f8e8cd;
  box-shadow: var(--wg-shadow-xs);
}
.status-banner.is-rejected {
  background: #fff6f8;
  border-color: #fbdde3;
}
.sb-icon {
  flex: none;
  width: 40px;
  height: 40px;
  border-radius: 12px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 20px;
  color: #b45309;
  background: #fff0d8;
}
.status-banner.is-rejected .sb-icon {
  color: #be123c;
  background: #ffe4e9;
}
.sb-main {
  flex: 1;
  min-width: 0;
}
.sb-title {
  font-size: 14px;
  font-weight: 750;
  color: #7c4a08;
  line-height: 1.45;
}
.status-banner.is-rejected .sb-title {
  color: #9f1239;
}
.sb-desc {
  margin-top: 3px;
  font-size: 12px;
  line-height: 1.65;
  color: #88643a;
}
.status-banner.is-rejected .sb-desc {
  color: #8a5060;
}
.sb-meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 5px 14px;
  margin-top: 7px;
  font-size: 12px;
  color: #92724c;
}
.status-banner.is-rejected .sb-meta {
  color: #916070;
}
.sb-remark {
  font-weight: 600;
}
.sb-lock {
  flex: none;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 4px 9px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 600;
  color: #9a743f;
  background: rgba(255, 255, 255, 0.72);
  border: 1px solid rgba(220, 180, 120, 0.35);
  white-space: nowrap;
}
.status-banner.is-rejected .sb-lock {
  color: #a33a52;
  border-color: rgba(230, 150, 165, 0.4);
}

.shop-error {
  overflow: hidden;
}
.shop-layout {
  display: grid;
  grid-template-columns: minmax(0, 1.55fr) minmax(300px, 1fr);
  gap: 16px;
  align-items: start;
}
.shop-main {
  display: flex;
  flex-direction: column;
  gap: 16px;
  min-width: 0;
}
.shop-side {
  display: flex;
  flex-direction: column;
  gap: 16px;
  min-width: 0;
}
.shop-sk-hero {
  display: flex;
  gap: 15px;
  padding: 20px;
  align-items: center;
}
.shop-sk-col {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.shop-sk-side {
  padding: 18px;
}

/* 店铺 Hero */
.shop-hero {
  position: relative;
  overflow: hidden;
  padding: 20px 22px;
  background:
    radial-gradient(360px 220px at 100% 0%, rgba(45, 212, 191, 0.16), transparent 68%),
    linear-gradient(150deg, #f8fdfe 0%, #ffffff 58%, #f4fbfb 100%);
}
.shop-hero-decor {
  position: absolute;
  right: -60px;
  top: -80px;
  width: 260px;
  height: 260px;
  border-radius: 50%;
  border: 1px dashed rgba(20, 184, 166, 0.22);
  box-shadow:
    0 0 0 34px rgba(20, 184, 166, 0.035),
    0 0 0 70px rgba(20, 184, 166, 0.025);
  pointer-events: none;
}
.shop-hero-main {
  position: relative;
  display: flex;
  gap: 15px;
  align-items: flex-start;
}
.shop-logo {
  flex: none;
  width: 82px;
  height: 82px;
  border-radius: 19px;
  overflow: hidden;
  box-shadow: 0 16px 32px -20px rgba(8, 50, 70, 0.55);
  border: 2px solid #fff;
  background: #e8f4f7;
}
.shop-title-main {
  flex: 1;
  min-width: 0;
}
.shop-name-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 7px;
}
.shop-name {
  font-family: var(--wg-font-display);
  font-size: 21px;
  font-weight: 800;
  letter-spacing: -0.02em;
  color: var(--wg-ink-900);
  line-height: 1.3;
}
.shop-intro {
  margin-top: 5px;
  font-size: 13px;
  line-height: 1.7;
  color: var(--wg-ink-600);
  max-width: 620px;
}
.shop-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 5px;
  margin-top: 10px;
}
.shop-chip {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 3px 8px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 600;
  color: var(--wg-ink-600);
  background: rgba(255, 255, 255, 0.78);
  border: 1px solid #e5eef4;
  white-space: nowrap;
}
.shop-chip .el-icon {
  font-size: 12px;
  color: var(--wg-teal-600);
}
.shop-chip.is-rating {
  color: #8a5a10;
  background: #fffaf0;
  border-color: #f7e7c9;
}
.shop-chip.is-rating .el-icon {
  color: #f5b301;
}

/* 查看模式 */
.shop-info-card,
.shop-edit-card,
.review-summary-card,
.recent-reviews-card,
.review-locked-card {
  overflow: hidden;
}
.readonly-tag {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: var(--wg-ink-500);
  padding: 4px 9px;
  border-radius: 999px;
  background: #f5f9fb;
  border: 1px solid #e8eff5;
}
.shop-view-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 15px 22px;
  margin: 0;
}
.shop-view-grid > div {
  min-width: 0;
}
.shop-view-grid > div.is-wide {
  grid-column: 1 / -1;
}
.shop-view-grid dt {
  display: flex;
  align-items: center;
  gap: 5px;
  font-size: 12px;
  font-weight: 600;
  color: var(--wg-ink-400);
  letter-spacing: 0.02em;
  margin-bottom: 4px;
}
.shop-view-grid dt .el-icon {
  font-size: 12px;
  color: #9ab0c2;
}
.shop-view-grid dd {
  margin: 0;
  font-size: 13px;
  font-weight: 600;
  color: var(--wg-ink-800);
  line-height: 1.65;
  word-break: break-word;
}
.coord-pill {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 2px 9px;
  margin-right: 6px;
  border-radius: 7px;
  background: #f1faf9;
  border: 1px solid #d7eeeb;
  font-size: 12px;
  color: var(--wg-ink-500);
  font-weight: 500;
}
.coord-pill b {
  font-size: 13px;
  color: var(--wg-teal-800);
  font-weight: 750;
}
.coord-note {
  font-size: 12px;
  font-weight: 500;
  color: var(--wg-ink-400);
}
.shop-view-foot {
  display: flex;
  flex-wrap: wrap;
  gap: 5px 18px;
  margin-top: 16px;
  padding-top: 12px;
  border-top: 1px dashed #e9eff5;
  font-size: 12px;
  color: var(--wg-ink-400);
}

/* 编辑模式 */
.shop-form-error {
  margin-bottom: 12px;
  font-size: 12px;
  padding: 9px 11px;
}
.shop-form-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0 16px;
}
.shop-form-grid .span-2 {
  grid-column: 1 / -1;
}
.shop-form-grid :deep(.el-form-item) {
  margin-bottom: 14px;
}
.shop-form-grid :deep(.el-form-item__label) {
  font-size: 12px;
  padding-bottom: 4px !important;
}
.logo-picker {
  display: flex;
  gap: 11px;
  width: 100%;
  align-items: flex-start;
}
.logo-preview {
  flex: none;
  width: 126px;
  height: 72px;
  border-radius: 12px;
  overflow: hidden;
  border: 1px solid #e1eaf1;
  background: #edf4f8;
}
.logo-picker-main {
  flex: 1;
  min-width: 0;
}
.logo-presets {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 7px;
}
.logo-preset {
  width: 64px;
  height: 38px;
  padding: 0;
  border: 1.5px solid transparent;
  border-radius: 8px;
  overflow: hidden;
  background: #edf4f8;
  cursor: pointer;
  transition: all 0.16s ease;
}
.logo-preset:hover {
  border-color: #8fd4cd;
}
.logo-preset.is-active {
  border-color: var(--wg-teal-500);
  box-shadow: 0 0 0 2px rgba(20, 184, 166, 0.16);
}
.logo-tip {
  flex: 1 1 160px;
  font-size: 12px;
  line-height: 1.55;
  color: var(--wg-ink-400);
}
.shop-form-actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
  margin-top: 6px;
  padding-top: 14px;
  border-top: 1px dashed #e9eff5;
}
.shop-form-note {
  flex: 1 1 220px;
  font-size: 12px;
  line-height: 1.6;
  color: var(--wg-ink-400);
}
.shop-form-btns {
  display: flex;
  gap: 8px;
}

/* 评价摘要 */
.rs-top {
  display: flex;
  align-items: center;
  gap: 13px;
  flex-wrap: wrap;
}
.rs-score {
  display: flex;
  align-items: baseline;
  gap: 4px;
}
.rs-score-value {
  font-family: var(--wg-font-display);
  font-size: 45px;
  font-weight: 800;
  letter-spacing: -0.04em;
  line-height: 1;
  color: var(--wg-ink-900);
}
.rs-score-unit {
  font-size: 12px;
  color: var(--wg-ink-400);
  font-weight: 600;
}
.rs-top-right {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.rs-stars,
.rr-stars {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  color: #dce4eb;
  font-size: 16px;
}
.rs-stars .is-on,
.rr-stars .is-on {
  color: #f5b301;
}
.rs-count {
  font-size: 12px;
  color: var(--wg-ink-500);
}
.rs-dist {
  display: flex;
  flex-direction: column;
  gap: 7px;
  margin-top: 17px;
}
.rs-dist li {
  display: flex;
  align-items: center;
  gap: 7px;
  font-size: 12px;
  color: var(--wg-ink-500);
}
.rsd-label {
  flex: none;
  width: 28px;
  font-weight: 600;
}
.rsd-track {
  flex: 1;
  height: 6px;
  border-radius: 99px;
  background: #eef3f8;
  overflow: hidden;
}
.rsd-track i {
  display: block;
  height: 100%;
  border-radius: 99px;
  background: linear-gradient(90deg, #fbbf24, #f59e0b);
  transition: width 0.5s ease;
}
.rsd-count {
  flex: none;
  width: 22px;
  text-align: right;
  font-weight: 700;
  color: var(--wg-ink-800);
}
.rsd-pct {
  flex: none;
  width: 38px;
  text-align: right;
  color: var(--wg-ink-400);
  font-size: 11px;
}
.rs-empty {
  margin-top: 13px;
  padding: 9px 10px;
  border-radius: 10px;
  background: #f7fafc;
  border: 1px dashed #e4ecf3;
  font-size: 12px;
  line-height: 1.65;
  color: var(--wg-ink-500);
}
.rs-warn {
  margin-top: 10px;
  font-size: 12px;
  padding: 7px 9px;
}
.review-sk {
  display: flex;
  flex-direction: column;
  gap: 7px;
}
.rr-sk-row {
  display: flex;
  gap: 9px;
  align-items: flex-start;
  padding: 8px 0;
}

/* 最近评价 */
.rr-body {
  padding-top: 13px;
}
.rr-warn {
  margin-bottom: 9px;
  font-size: 12px;
  padding: 7px 9px;
}
.rr-list {
  display: flex;
  flex-direction: column;
  gap: 11px;
}
.rr-item {
  padding: 10px 11px;
  border-radius: 12px;
  background: #f9fcfd;
  border: 1px solid #edf3f7;
}
.rr-head {
  display: flex;
  align-items: center;
  gap: 8px;
}
.rr-avatar {
  flex: none;
  width: 30px;
  height: 30px;
  border-radius: 50%;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 13px;
  font-weight: 700;
  color: #fff;
  background: linear-gradient(140deg, #368ba2, #1c5a78);
}
.rr-who {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 0;
}
.rr-name {
  font-size: 12px;
  font-weight: 650;
  color: var(--wg-ink-800);
  line-height: 1.45;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.rr-time {
  font-size: 11px;
  color: var(--wg-ink-400);
  line-height: 1.5;
}
.rr-stars {
  flex: none;
  font-size: 12px;
  gap: 1px;
}
.rr-content {
  margin-top: 7px;
  font-size: 12px;
  line-height: 1.7;
  color: var(--wg-ink-700);
  word-break: break-word;
}
.rr-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  margin-top: 6px;
}
.rr-tags .soft-pill {
  font-size: 12px;
  padding: 1px 7px;
}
.rr-order {
  display: block;
  margin-top: 6px;
  font-size: 11px;
  color: var(--wg-ink-400);
}
.rr-more {
  margin-top: 10px;
  font-size: 12px;
  color: var(--wg-ink-400);
  text-align: center;
}

/* 锁定卡 */
.review-locked-card {
  padding: 17px 17px 15px;
}
.rl-head {
  display: flex;
  gap: 10px;
  align-items: flex-start;
}
.rl-icon {
  flex: none;
  width: 36px;
  height: 36px;
  border-radius: 11px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 17px;
  color: #b45309;
  background: #fff8ec;
  border: 1px solid #f8ecd6;
}
.rl-title {
  font-size: 14px;
  font-weight: 750;
  color: var(--wg-ink-900);
  line-height: 1.45;
}
.rl-sub {
  margin-top: 3px;
  font-size: 13px;
  line-height: 1.65;
  color: var(--wg-ink-500);
}
.rl-steps {
  display: flex;
  flex-direction: column;
  gap: 9px;
  margin-top: 14px;
  padding-top: 13px;
  border-top: 1px dashed #e9eff5;
}
.rl-steps li {
  display: flex;
  align-items: flex-start;
  gap: 9px;
}
.rl-step-dot {
  flex: none;
  width: 24px;
  height: 24px;
  border-radius: 50%;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  font-weight: 700;
  color: #8397aa;
  background: #f1f5f9;
  border: 1px solid #e6edf3;
}
.rl-steps li.is-done .rl-step-dot {
  background: #e6f8ef;
  border-color: #c9efdc;
  color: #059669;
}
.rl-steps li.is-current .rl-step-dot {
  background: #e8f9f6;
  border-color: #a8dfd9;
  color: var(--wg-teal-700);
  box-shadow: 0 0 0 3px rgba(20, 184, 166, 0.1);
}
.rl-steps li.is-rejected .rl-step-dot {
  background: #ffe9ed;
  border-color: #f8c4cd;
  color: #be123c;
}
.rl-steps li > span:last-child {
  display: flex;
  flex-direction: column;
  gap: 1px;
  padding-top: 1px;
}
.rl-steps b {
  font-size: 12px;
  font-weight: 650;
  color: var(--wg-ink-800);
  line-height: 1.5;
}
.rl-steps small {
  font-size: 12px;
  line-height: 1.6;
  color: var(--wg-ink-500);
}
.rl-foot {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  margin-top: 13px;
  padding: 8px 10px;
  border-radius: 10px;
  background: #f7fafc;
  font-size: 12px;
  line-height: 1.65;
  color: var(--wg-ink-500);
}
.rl-foot .el-icon {
  flex: none;
  margin-top: 2px;
  color: var(--wg-teal-600);
}
.shop-side-note {
  font-size: 12px;
  padding: 8px 10px;
  line-height: 1.65;
}

@media (max-width: 1023px) {
  .shop-layout {
    grid-template-columns: minmax(0, 1fr);
  }
  .shop-side {
    display: grid;
    grid-template-columns: 1fr 1fr;
    align-items: start;
  }
  .shop-side-note {
    grid-column: 1 / -1;
  }
}
@media (max-width: 767px) {
  .status-banner {
    flex-wrap: wrap;
    padding: 12px 12px;
  }
  .sb-lock {
    margin-left: 52px;
  }
  .shop-hero {
    padding: 15px 14px;
  }
  .shop-hero-main {
    flex-direction: column;
    gap: 10px;
  }
  .shop-logo {
    width: 64px;
    height: 64px;
    border-radius: 15px;
  }
  .shop-name {
    font-size: 19px;
  }
  .shop-view-grid {
    grid-template-columns: 1fr;
    gap: 12px;
  }
  .shop-form-grid {
    grid-template-columns: 1fr;
  }
  .shop-form-grid .span-2 {
    grid-column: auto;
  }
  .shop-side {
    display: flex;
    flex-direction: column;
  }
  .shop-form-actions {
    align-items: stretch;
  }
  .shop-form-btns {
    width: 100%;
    justify-content: flex-end;
  }
  .logo-picker {
    flex-direction: column;
  }
  .logo-preview {
    width: 100%;
    height: 100px;
  }
  .rr-head {
    flex-wrap: wrap;
  }
}
</style>
