<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showConfirmDialog, showFailToast, showSuccessToast } from 'vant'
import { ApiError, getErrorMessage } from '@/api/http'
import { merchantApplicationApi } from '@/api/merchantApplications'
import EmptyState from '@/components/EmptyState.vue'
import LocationPicker from '@/components/LocationPicker.vue'
import PageHeader from '@/components/PageHeader.vue'
import { useAuthStore } from '@/stores/auth'
import type { MerchantApplicationPayload, MerchantVO } from '@/types/api'
import { formatDateTime, round2 } from '@/utils/format'
import { isValidCoordinate, validatePhone } from '@/utils/validation'

const router = useRouter()
const auth = useAuthStore()

const PREVIEW_PICKUP = { x: 310, y: 520 }

const loading = ref(true)
const error = ref('')
const refreshing = ref(false)
const application = ref<MerchantVO | null>(null)
const editingForm = ref(false)
const submitting = ref(false)
const formError = ref('')

const form = reactive({
  shopName: '',
  contactName: '',
  contactPhone: '',
  addressDetail: '',
  businessHours: '',
  description: '',
  pickupX: PREVIEW_PICKUP.x,
  pickupY: PREVIEW_PICKUP.y,
})

const errors = reactive({
  shopName: '',
  contactName: '',
  contactPhone: '',
  addressDetail: '',
  businessHours: '',
  description: '',
  coords: '',
})

let loadSeq = 0

const formMode = computed(() => application.value === null || (application.value.status === 'REJECTED' && editingForm.value))
const isApproved = computed(() => application.value?.status === 'APPROVED')
const isRejected = computed(() => application.value?.status === 'REJECTED')

const pickupModel = computed({
  get: () => ({ x: form.pickupX, y: form.pickupY }),
  set: (value: { x: number; y: number }) => {
    form.pickupX = value.x
    form.pickupY = value.y
    errors.coords = ''
  },
})

function resetFormFromApplication(source: MerchantVO | null): void {
  errors.shopName = ''
  errors.contactName = ''
  errors.contactPhone = ''
  errors.addressDetail = ''
  errors.businessHours = ''
  errors.description = ''
  errors.coords = ''
  formError.value = ''
  if (source) {
    form.shopName = source.shopName
    form.contactName = source.contactName
    form.contactPhone = source.contactPhone
    form.addressDetail = source.addressDetail
    form.businessHours = source.businessHours
    form.description = source.description || ''
    form.pickupX = Number(source.pickupX)
    form.pickupY = Number(source.pickupY)
  } else {
    form.shopName = ''
    form.contactName = ''
    form.contactPhone = ''
    form.addressDetail = ''
    form.businessHours = ''
    form.description = ''
    form.pickupX = PREVIEW_PICKUP.x
    form.pickupY = PREVIEW_PICKUP.y
  }
}

async function loadApplication(options: { silent?: boolean } = {}): Promise<void> {
  const seq = ++loadSeq
  if (!options.silent) {
    loading.value = true
    error.value = ''
  } else {
    refreshing.value = true
  }
  try {
    const result = await merchantApplicationApi.getMine()
    if (seq !== loadSeq) return
    application.value = result && typeof result === 'object' ? result : null
    error.value = ''
    if (!result) {
      editingForm.value = false
      resetFormFromApplication(null)
    }
  } catch (err) {
    if (seq !== loadSeq) return
    if (options.silent) showFailToast(getErrorMessage(err, '刷新审核状态失败'))
    else error.value = getErrorMessage(err, '入驻申请状态加载失败，请检查网络后重试')
  } finally {
    if (seq === loadSeq) {
      loading.value = false
      refreshing.value = false
    }
  }
}

function editRejected(): void {
  if (!application.value) return
  resetFormFromApplication(application.value)
  editingForm.value = true
  window.scrollTo({ top: 0, behavior: 'smooth' })
}

function validate(): boolean {
  errors.shopName = !form.shopName.trim()
    ? '请输入店铺名称'
    : form.shopName.trim().length > 80
      ? '店铺名称不能超过 80 个字'
      : ''
  errors.contactName = !form.contactName.trim()
    ? '请输入联系人姓名'
    : form.contactName.trim().length > 50
      ? '联系人姓名不能超过 50 个字'
      : ''
  errors.contactPhone = validatePhone(form.contactPhone, '联系电话') ?? ''
  errors.addressDetail = !form.addressDetail.trim()
    ? '请输入店铺 / 取餐点地址'
    : form.addressDetail.trim().length > 255
      ? '地址不能超过 255 个字'
      : ''
  errors.businessHours = !form.businessHours.trim()
    ? '请输入营业时间，如 10:00-21:30'
    : form.businessHours.trim().length > 80
      ? '营业时间不能超过 80 个字'
      : ''
  errors.description = form.description.trim().length > 255 ? '店铺简介不能超过 255 个字' : ''
  errors.coords =
    isValidCoordinate(form.pickupX) && isValidCoordinate(form.pickupY)
      ? ''
      : '请选择取餐点位置，或填写 0–1000 之间的坐标'
  return (
    !errors.shopName &&
    !errors.contactName &&
    !errors.contactPhone &&
    !errors.addressDetail &&
    !errors.businessHours &&
    !errors.description &&
    !errors.coords
  )
}

async function submitApplication(): Promise<void> {
  if (submitting.value) return
  formError.value = ''
  if (!validate()) return
  submitting.value = true
  try {
    const payload: MerchantApplicationPayload = {
      shopName: form.shopName.trim(),
      contactName: form.contactName.trim(),
      contactPhone: form.contactPhone.trim(),
      addressDetail: form.addressDetail.trim(),
      pickupX: round2(form.pickupX),
      pickupY: round2(form.pickupY),
      businessHours: form.businessHours.trim(),
      description: form.description.trim() || undefined,
    }
    const saved = await merchantApplicationApi.submit(payload)
    application.value = saved
    editingForm.value = false
    showSuccessToast('入驻申请已提交，等待平台审核')
    window.scrollTo({ top: 0, behavior: 'smooth' })
  } catch (err) {
    const message = getErrorMessage(err, '提交失败，请稍后重试')
    formError.value = message
    if (err instanceof ApiError && err.code === 40002) {
      // 已有待审核 / 已通过申请：刷新后展示真实状态
      editingForm.value = false
      await loadApplication({ silent: true })
    }
  } finally {
    submitting.value = false
  }
}

async function leaveToPc(): Promise<void> {
  try {
    await showConfirmDialog({
      title: '前往 PC 端登录',
      message: '将退出当前移动端登录。\n请使用你的商家账号登录 PC 端商家工作台。',
      confirmButtonText: '退出并前往',
      cancelButtonText: '先留在本页',
      confirmButtonColor: '#0E8C82',
    })
  } catch {
    return
  }
  await auth.logout()
  showSuccessToast('已退出移动端登录')
  await router.replace({ path: '/login', query: { notice: 'role' } })
}

function goProfile(): void {
  void router.push('/profile')
}

onMounted(() => {
  void loadApplication()
})
</script>

<template>
  <div class="apply-page page" :class="{ 'page--bar': formMode && !loading && !error }">
    <PageHeader title="商家入驻申请" eyebrow="MERCHANT ONBOARDING" back fallback="/profile">
      <template #subtitle>
        <p class="page-head__sub">消费者可申请入驻；审核通过后角色升级为商家，请使用 PC 端工作台</p>
      </template>
    </PageHeader>

    <!-- 加载骨架 -->
    <div v-if="loading" class="apply-skeleton page-x" aria-hidden="true">
      <div class="sk apply-skeleton__hero"></div>
      <div class="sk apply-skeleton__card" style="height: 220px"></div>
      <div class="sk apply-skeleton__card" style="height: 140px"></div>
    </div>

    <!-- 加载失败 -->
    <EmptyState
      v-else-if="error"
      class="page-x"
      tone="error"
      icon="warning-o"
      title="入驻申请状态加载失败"
      :description="error"
    >
      <button type="button" class="wg-btn wg-btn--primary" @click="loadApplication()">
        <van-icon name="replay" /> 重新加载
      </button>
      <button type="button" class="wg-btn wg-btn--ghost" @click="goProfile">返回个人中心</button>
    </EmptyState>

    <!-- 状态：审核中 / 已通过 / 已驳回 -->
    <template v-else-if="!formMode && application">
      <div class="page-x">
        <section class="apply-status" :class="`apply-status--${application.status.toLowerCase()}`">
          <span class="apply-status__icon">
            <van-icon :name="isApproved ? 'passed' : isRejected ? 'warning-o' : 'clock-o'" />
          </span>
          <p class="eyebrow">
            {{ isApproved ? 'APPROVED' : isRejected ? 'NEEDS REVISION' : 'UNDER REVIEW' }}
          </p>
          <h2>
            {{ isApproved ? '入驻申请已通过' : isRejected ? '申请被驳回，可修改后重提' : '申请已提交，等待平台审核' }}
          </h2>
          <p class="apply-status__desc">
            <template v-if="isApproved">
              恭喜，「{{ application.shopName }}」已通过审核，你的账号角色已升级为商家。请前往 PC 端登录商家工作台。
            </template>
            <template v-else-if="isRejected">
              {{ application.auditRemark || '申请未通过审核，请根据审核意见修改资料后重新提交。' }}
            </template>
            <template v-else>
              平台管理员审核通过后，你的账号将升级为商家，可登录 PC 端商家工作台。请耐心等待，或点击下方按钮刷新状态。
            </template>
          </p>
          <span class="apply-status__badge">{{ application.statusLabel || (isApproved ? '已通过' : isRejected ? '已驳回' : '待审核') }}</span>
        </section>

        <section class="apply-detail wg-card" aria-label="申请信息">
          <header class="apply-card__head">
            <div>
              <p class="eyebrow">APPLICATION DETAIL</p>
              <h3>申请信息</h3>
            </div>
            <span class="apply-card__hint">商家 #{{ application.id }}</span>
          </header>

          <dl class="apply-info">
            <div><dt>店铺名称</dt><dd>{{ application.shopName }}</dd></div>
            <div><dt>联系人</dt><dd>{{ application.contactName }} · <span class="num">{{ application.contactPhone }}</span></dd></div>
            <div><dt>取餐点地址</dt><dd>{{ application.addressDetail }}</dd></div>
            <div>
              <dt>取餐点坐标</dt>
              <dd class="num">X {{ application.pickupX }} · Y {{ application.pickupY }}（演示点位）</dd>
            </div>
            <div><dt>营业时间</dt><dd>{{ application.businessHours || '—' }}</dd></div>
            <div v-if="application.description"><dt>店铺简介</dt><dd>{{ application.description }}</dd></div>
            <div><dt>提交时间</dt><dd class="num">{{ formatDateTime(application.createdAt) }}</dd></div>
            <div v-if="application.auditedAt"><dt>审核时间</dt><dd class="num">{{ formatDateTime(application.auditedAt) }}</dd></div>
            <div v-if="application.auditRemark && !isRejected"><dt>审核意见</dt><dd>{{ application.auditRemark }}</dd></div>
          </dl>
        </section>

        <div class="apply-actions">
          <template v-if="isApproved">
            <button type="button" class="wg-btn wg-btn--primary wg-btn--lg wg-btn--block" @click="leaveToPc">
              <van-icon name="desktop-o" /> 退出并前往 PC 登录
            </button>
            <button type="button" class="wg-btn wg-btn--ghost wg-btn--lg wg-btn--block" @click="goProfile">返回个人中心</button>
          </template>
          <template v-else-if="isRejected">
            <button type="button" class="wg-btn wg-btn--primary wg-btn--lg wg-btn--block" @click="editRejected">
              <van-icon name="edit" /> 修改并重新提交
            </button>
            <button type="button" class="wg-btn wg-btn--ghost wg-btn--lg wg-btn--block" :disabled="refreshing" @click="loadApplication({ silent: true })">
              <van-loading v-if="refreshing" size="16" color="currentColor" />
              <van-icon v-else name="replay" /> 刷新审核状态
            </button>
            <button type="button" class="wg-btn wg-btn--text" @click="goProfile">返回个人中心</button>
          </template>
          <template v-else>
            <button type="button" class="wg-btn wg-btn--primary wg-btn--lg wg-btn--block" :disabled="refreshing" @click="loadApplication({ silent: true })">
              <van-loading v-if="refreshing" size="16" color="currentColor" />
              <van-icon v-else name="replay" /> 刷新审核状态
            </button>
            <button type="button" class="wg-btn wg-btn--ghost wg-btn--lg wg-btn--block" @click="goProfile">返回个人中心</button>
          </template>
        </div>

        <p class="apply-foot">
          <van-icon name="info-o" />
          <span>审核由平台管理员在 PC 端完成；本页不提供审核操作。请确保资料真实、完整，店铺名称不可与已有商家重名。</span>
        </p>
      </div>
    </template>

    <!-- 申请 / 重新提交表单 -->
    <form v-else class="apply-form page-x" novalidate @submit.prevent="submitApplication">
      <p class="notice-strip apply-intro">
        <van-icon name="info-o" />
        <span>
          {{ isRejected ? '修改后将重新进入待审核状态（同一商家记录重置为 PENDING）。' : '提交申请不会立即改变你的消费者账号；审核通过后角色升级为商家，请使用 PC 端登录。' }}
        </span>
      </p>

      <p v-if="formError" class="form-error" role="alert">
        <van-icon name="warning-o" />
        <span>{{ formError }}</span>
      </p>

      <section class="apply-card wg-card" aria-label="店铺基本信息">
        <header class="apply-card__head">
          <div>
            <p class="eyebrow">STEP 01 · SHOP</p>
            <h3>店铺基本信息</h3>
          </div>
        </header>

        <div class="apply-fields">
          <div class="field">
            <label class="field__label" for="apply-shop-name">店铺名称 <small>{{ form.shopName.length }}/80</small></label>
            <div class="field__control" :class="{ 'is-error': errors.shopName }">
              <van-icon name="shop-o" class="field__icon" />
              <input
                id="apply-shop-name"
                v-model="form.shopName"
                type="text"
                maxlength="80"
                placeholder="例如：云栈轻食·东区店"
                :aria-invalid="Boolean(errors.shopName)"
                @input="errors.shopName = ''; formError = ''"
              />
            </div>
            <p v-if="errors.shopName" class="field__error" role="alert"><van-icon name="warning-o" />{{ errors.shopName }}</p>
            <p v-else class="field__hint">店铺名称不可与已有商家重名（后端校验）。</p>
          </div>

          <div class="apply-row">
            <div class="field">
              <label class="field__label" for="apply-contact-name">联系人</label>
              <div class="field__control" :class="{ 'is-error': errors.contactName }">
                <van-icon name="user-o" class="field__icon" />
                <input
                  id="apply-contact-name"
                  v-model="form.contactName"
                  type="text"
                  maxlength="50"
                  placeholder="负责人姓名"
                  :aria-invalid="Boolean(errors.contactName)"
                  @input="errors.contactName = ''; formError = ''"
                />
              </div>
              <p v-if="errors.contactName" class="field__error" role="alert"><van-icon name="warning-o" />{{ errors.contactName }}</p>
            </div>
            <div class="field">
              <label class="field__label" for="apply-phone">联系电话</label>
              <div class="field__control" :class="{ 'is-error': errors.contactPhone }">
                <van-icon name="phone-o" class="field__icon" />
                <input
                  id="apply-phone"
                  v-model="form.contactPhone"
                  type="tel"
                  inputmode="numeric"
                  maxlength="11"
                  placeholder="11 位手机号"
                  :aria-invalid="Boolean(errors.contactPhone)"
                  @input="errors.contactPhone = ''; formError = ''"
                />
              </div>
              <p v-if="errors.contactPhone" class="field__error" role="alert"><van-icon name="warning-o" />{{ errors.contactPhone }}</p>
            </div>
          </div>

          <div class="field">
            <label class="field__label" for="apply-hours">营业时间 <small>展示文案</small></label>
            <div class="field__control" :class="{ 'is-error': errors.businessHours }">
              <van-icon name="clock-o" class="field__icon" />
              <input
                id="apply-hours"
                v-model="form.businessHours"
                type="text"
                maxlength="80"
                placeholder="例如：10:00-21:30"
                :aria-invalid="Boolean(errors.businessHours)"
                @input="errors.businessHours = ''; formError = ''"
              />
            </div>
            <p v-if="errors.businessHours" class="field__error" role="alert"><van-icon name="warning-o" />{{ errors.businessHours }}</p>
          </div>
        </div>
      </section>

      <section class="apply-card wg-card" aria-label="取餐点信息">
        <header class="apply-card__head">
          <div>
            <p class="eyebrow">STEP 02 · PICKUP</p>
            <h3>取餐点信息</h3>
          </div>
          <span class="apply-card__hint">无人机取餐位置</span>
        </header>

        <div class="apply-fields">
          <div class="field">
            <label class="field__label" for="apply-address">取餐点地址 <small>{{ form.addressDetail.length }}/255</small></label>
            <div class="field__control field__control--area" :class="{ 'is-error': errors.addressDetail }">
              <textarea
                id="apply-address"
                v-model="form.addressDetail"
                rows="2"
                maxlength="255"
                placeholder="例如：东区食堂一层 A12 档口"
                :aria-invalid="Boolean(errors.addressDetail)"
                @input="errors.addressDetail = ''; formError = ''"
              ></textarea>
            </div>
            <p v-if="errors.addressDetail" class="field__error" role="alert"><van-icon name="warning-o" />{{ errors.addressDetail }}</p>
          </div>

          <div class="field">
            <span class="field__label">取餐点位置 <small>点击楼栋点位快速填入，也可手动微调坐标</small></span>
            <LocationPicker v-model="pickupModel" :error="errors.coords" />
          </div>

          <div class="field">
            <label class="field__label" for="apply-desc">店铺简介 <small>选填 · {{ form.description.length }}/255</small></label>
            <div class="field__control field__control--area">
              <textarea
                id="apply-desc"
                v-model="form.description"
                rows="3"
                maxlength="255"
                placeholder="一句话介绍你的招牌与特色（选填）"
                @input="errors.description = ''; formError = ''"
              ></textarea>
            </div>
            <p v-if="errors.description" class="field__error" role="alert"><van-icon name="warning-o" />{{ errors.description }}</p>
          </div>
        </div>

        <p class="apply-card__note">
          <van-icon name="info-o" />
          <span>店铺 Logo 暂使用系统本地占位图；取餐点坐标 0–1000 为教学演示数据，将用于模拟无人机航线。</span>
        </p>
      </section>

      <p class="apply-foot">
        <van-icon name="shield-o" />
        <span>本申请仅用于课程教学演示，不会产生真实经营资质或线上交易。</span>
      </p>
    </form>

    <!-- 吸底提交 -->
    <div v-if="formMode && !loading && !error" class="apply-bar">
      <div class="apply-bar__hint">
        <strong>{{ isRejected ? '修改后重新提交' : '准备好了吗？' }}</strong>
        <span>提交后由平台管理员审核</span>
      </div>
      <button
        type="button"
        class="wg-btn wg-btn--primary apply-bar__cta"
        :disabled="submitting"
        :aria-busy="submitting"
        @click="submitApplication"
      >
        <van-loading v-if="submitting" size="16" color="currentColor" />
        <span>{{ submitting ? '提交中…' : isRejected ? '重新提交申请' : '提交入驻申请' }}</span>
      </button>
    </div>
  </div>
</template>

<style scoped>
.apply-page {
  background:
    radial-gradient(90% 24% at 50% 0%, rgba(14, 140, 130, 0.07), transparent 72%),
    var(--wg-bg);
}

.apply-skeleton {
  display: flex;
  flex-direction: column;
  gap: 11px;
  padding-top: 4px;
}

.apply-skeleton__hero {
  height: 190px;
  border-radius: 24px;
}

.apply-skeleton__card {
  border-radius: 22px;
}

/* -------- 状态卡 -------- */
.apply-status {
  position: relative;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  padding: 18px 16px 16px;
  border-radius: 24px;
  background: radial-gradient(120% 130% at 92% -10%, #1ea99c 0%, #0c7c73 48%, #063f3b 100%);
  color: #ffffff;
  box-shadow: 0 20px 34px -22px rgba(5, 64, 59, 0.6);
}

.apply-status--rejected {
  background: radial-gradient(120% 130% at 92% -10%, #d98652 0%, #a65032 52%, #6f3123 100%);
  box-shadow: 0 20px 34px -22px rgba(96, 42, 25, 0.52);
}

.apply-status--approved {
  background: radial-gradient(120% 130% at 92% -10%, #1eab8c 0%, #0b7c68 48%, #06443b 100%);
}

.apply-status::before {
  content: '';
  position: absolute;
  inset: 0;
  background-image: radial-gradient(rgba(255, 255, 255, 0.13) 1px, transparent 1px);
  background-size: 15px 15px;
  opacity: 0.45;
  mask-image: linear-gradient(110deg, transparent 30%, #000 100%);
  -webkit-mask-image: linear-gradient(110deg, transparent 30%, #000 100%);
  pointer-events: none;
}

.apply-status__icon {
  position: relative;
  z-index: 1;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 46px;
  height: 46px;
  margin-bottom: 10px;
  border: 1px solid rgba(255, 255, 255, 0.24);
  border-radius: 16px;
  background: rgba(255, 255, 255, 0.14);
  color: #ffffff;
  font-size: 23px;
}

.apply-status .eyebrow {
  position: relative;
  z-index: 1;
  color: rgba(255, 255, 255, 0.68);
}

.apply-status h2 {
  position: relative;
  z-index: 1;
  margin-top: 4px;
  color: #ffffff;
  font-size: 21px;
  font-weight: 800;
  letter-spacing: -0.01em;
  line-height: 1.32;
}

.apply-status__desc {
  position: relative;
  z-index: 1;
  margin-top: 7px;
  color: rgba(255, 255, 255, 0.82);
  font-size: 12px;
  line-height: 1.65;
}

.apply-status__badge {
  position: absolute;
  top: 15px;
  right: 14px;
  z-index: 1;
  display: inline-flex;
  align-items: center;
  height: 26px;
  padding: 0 9px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.92);
  color: var(--wg-primary-strong);
  font-size: 10px;
  font-weight: 700;
  line-height: 1;
}

.apply-status--rejected .apply-status__badge {
  color: #a14a2e;
}

.apply-detail {
  margin-top: 11px;
  padding: 15px;
  border-radius: 22px;
}

.apply-card__head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 11px;
}

.apply-card__head h3 {
  margin-top: 2px;
  color: var(--wg-ink);
  font-size: 16px;
  font-weight: 800;
  letter-spacing: -0.01em;
  line-height: 1.35;
}

.apply-card__hint {
  flex: 0 0 auto;
  padding-bottom: 2px;
  color: var(--wg-muted);
  font-size: 9.5px;
  line-height: 1.4;
  text-align: right;
}

.apply-info {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin: 0;
}

.apply-info > div {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 14px;
}

.apply-info dt {
  flex: 0 0 auto;
  color: var(--wg-muted);
  font-size: 11.5px;
  line-height: 1.65;
}

.apply-info dd {
  min-width: 0;
  margin: 0;
  color: var(--wg-text);
  font-size: 11.5px;
  line-height: 1.65;
  text-align: right;
  word-break: break-word;
}

.apply-actions {
  display: flex;
  flex-direction: column;
  gap: 9px;
  margin-top: 13px;
}

.apply-actions .wg-btn--lg {
  min-height: 50px;
  font-size: 14px;
}

.apply-actions .wg-btn--text {
  align-self: center;
  color: var(--wg-muted);
  font-size: 12px;
}

.apply-foot {
  display: flex;
  align-items: flex-start;
  gap: 5px;
  margin-top: 13px;
  padding: 0 2px 8px;
  color: var(--wg-faint);
  font-size: 10px;
  line-height: 1.65;
}

.apply-foot .van-icon {
  flex: 0 0 auto;
  margin-top: 2px;
  font-size: 11px;
}

/* -------- 表单 -------- */
.apply-form {
  display: flex;
  flex-direction: column;
  gap: 11px;
  padding-top: 4px;
}

.apply-intro {
  align-items: flex-start;
}

.apply-intro .van-icon {
  margin-top: 2px;
}

.apply-card {
  padding: 15px;
  border-radius: 22px;
}

.apply-card__head .eyebrow {
  font-size: 9px;
}

.apply-fields {
  display: flex;
  flex-direction: column;
  gap: 13px;
}

.apply-row {
  display: flex;
  gap: 9px;
}

.apply-row .field {
  flex: 1;
  min-width: 0;
}

.apply-row .field__control {
  padding: 0 10px;
  gap: 7px;
}

.apply-row .field__icon {
  font-size: 16px;
}

.apply-row input {
  font-size: 14px;
}

.field__control--area {
  align-items: flex-start;
  min-height: 74px;
}

.field__control--area textarea {
  padding: 12px 0;
  line-height: 1.55;
}

.apply-card__note {
  display: flex;
  align-items: flex-start;
  gap: 5px;
  margin-top: 12px;
  padding-top: 10px;
  border-top: 1px dashed var(--wg-line);
  color: var(--wg-faint);
  font-size: 10px;
  line-height: 1.6;
}

.apply-card__note .van-icon {
  flex: 0 0 auto;
  margin-top: 2px;
  font-size: 11px;
}

/* -------- 吸底提交 -------- */
.apply-bar {
  position: fixed;
  bottom: 0;
  left: 50%;
  z-index: 80;
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  max-width: var(--wg-app-max);
  padding: 10px 14px calc(10px + env(safe-area-inset-bottom));
  border-top: 1px solid rgba(16, 73, 67, 0.08);
  background: rgba(255, 255, 255, 0.96);
  box-shadow: 0 -14px 30px -24px rgba(5, 54, 50, 0.4);
  -webkit-backdrop-filter: blur(16px);
  backdrop-filter: blur(16px);
  transform: translateX(-50%);
}

.apply-bar__hint {
  display: flex;
  flex: 1;
  flex-direction: column;
  gap: 1px;
  min-width: 0;
}

.apply-bar__hint strong {
  color: var(--wg-ink);
  font-size: 12.5px;
  font-weight: 750;
  line-height: 1.4;
}

.apply-bar__hint span {
  color: var(--wg-muted);
  font-size: 9.5px;
  line-height: 1.4;
}

.apply-bar__cta {
  flex: 0 0 auto;
  min-height: 50px;
  padding: 0 18px;
  border-radius: 16px;
  font-size: 14px;
}
</style>
