<script setup lang="ts">
import { computed, reactive, ref, useId, watch } from 'vue'
import { showSuccessToast } from 'vant'
import { addressApi } from '@/api/addresses'
import { getErrorMessage } from '@/api/http'
import type { AddressPayload, AddressVO } from '@/types/api'
import { round2 } from '@/utils/format'
import { isValidCoordinate, validateAddressDetail, validatePhone, validateReceiverName } from '@/utils/validation'
import BottomSheet from './BottomSheet.vue'
import LocationPicker from './LocationPicker.vue'

/** 新增 / 编辑收货地址底部弹层（地址管理页与结算页共用）。 */
const props = withDefaults(defineProps<{ show: boolean; address?: AddressVO | null }>(), { address: null })

const emit = defineEmits<{
  'update:show': [value: boolean]
  saved: [address: AddressVO]
}>()

const formId = `wg-address-form-${useId().replace(/[^a-zA-Z0-9_-]/g, '')}`

const visible = computed({
  get: () => props.show,
  set: (value: boolean) => emit('update:show', value),
})

const form = reactive({
  receiverName: '',
  phone: '',
  addressDetail: '',
  x: 310,
  y: 520,
  isDefault: false,
})

const errors = reactive({
  receiverName: '',
  phone: '',
  addressDetail: '',
  coords: '',
})

const submitting = ref(false)
const formError = ref('')

const isEditing = computed(() => Boolean(props.address))
const title = computed(() => (isEditing.value ? '编辑收货地址' : '新增收货地址'))

const locationModel = computed({
  get: () => ({ x: form.x, y: form.y }),
  set: (value: { x: number; y: number }) => {
    form.x = value.x
    form.y = value.y
    errors.coords = ''
  },
})

function resetForm(): void {
  const target = props.address
  errors.receiverName = ''
  errors.phone = ''
  errors.addressDetail = ''
  errors.coords = ''
  formError.value = ''
  if (target) {
    form.receiverName = target.receiverName
    form.phone = target.phone
    form.addressDetail = target.addressDetail
    form.x = Number(target.x)
    form.y = Number(target.y)
    form.isDefault = Boolean(target.isDefault)
  } else {
    form.receiverName = ''
    form.phone = ''
    form.addressDetail = ''
    form.x = 310
    form.y = 520
    form.isDefault = false
  }
}

watch(
  () => props.show,
  (show) => {
    if (show) resetForm()
  },
  { immediate: true },
)

watch(
  () => props.address,
  () => {
    if (props.show) resetForm()
  },
)

function validate(): boolean {
  errors.receiverName = validateReceiverName(form.receiverName) ?? ''
  errors.phone = validatePhone(form.phone, '收货手机号') ?? ''
  errors.addressDetail = validateAddressDetail(form.addressDetail) ?? ''
  errors.coords =
    isValidCoordinate(form.x) && isValidCoordinate(form.y)
      ? ''
      : '请选择楼栋点位，或填写 0–1000 之间的坐标'
  return !errors.receiverName && !errors.phone && !errors.addressDetail && !errors.coords
}

async function submit(): Promise<void> {
  if (submitting.value) return
  formError.value = ''
  if (!validate()) return
  submitting.value = true
  try {
    const payload: AddressPayload = {
      receiverName: form.receiverName.trim(),
      phone: form.phone.trim(),
      addressDetail: form.addressDetail.trim(),
      x: round2(form.x),
      y: round2(form.y),
      isDefault: form.isDefault,
    }
    const saved = props.address
      ? await addressApi.update(props.address.id, payload)
      : await addressApi.create(payload)
    showSuccessToast(props.address ? '收货地址已更新' : '收货地址已添加')
    emit('saved', saved)
    visible.value = false
  } catch (error) {
    formError.value = getErrorMessage(error, '保存失败，请稍后重试')
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <BottomSheet
    v-model:show="visible"
    :title="title"
    :subtitle="isEditing ? '修改后会同步到结算页' : '坐标将用于模拟无人机配送到你的收货点'"
    :close-on-click-overlay="!submitting"
  >
    <form :id="formId" class="address-form" novalidate @submit.prevent="submit">
      <p v-if="formError" class="form-error" role="alert">
        <van-icon name="warning-o" />
        <span>{{ formError }}</span>
      </p>

      <div class="field">
        <label class="field__label" :for="`${formId}-name`">收货人</label>
        <div class="field__control" :class="{ 'is-error': errors.receiverName }">
          <van-icon name="user-o" class="field__icon" />
          <input
            :id="`${formId}-name`"
            v-model="form.receiverName"
            type="text"
            maxlength="50"
            autocomplete="name"
            placeholder="请输入收货人姓名"
            :aria-invalid="Boolean(errors.receiverName)"
            @input="errors.receiverName = ''"
          />
        </div>
        <p v-if="errors.receiverName" class="field__error" role="alert">
          <van-icon name="warning-o" />{{ errors.receiverName }}
        </p>
      </div>

      <div class="field">
        <label class="field__label" :for="`${formId}-phone`">手机号 <small>用于取餐联系（演示）</small></label>
        <div class="field__control" :class="{ 'is-error': errors.phone }">
          <van-icon name="phone-o" class="field__icon" />
          <input
            :id="`${formId}-phone`"
            v-model="form.phone"
            type="tel"
            inputmode="numeric"
            maxlength="11"
            autocomplete="tel"
            placeholder="请输入 11 位手机号"
            :aria-invalid="Boolean(errors.phone)"
            @input="errors.phone = ''"
          />
        </div>
        <p v-if="errors.phone" class="field__error" role="alert">
          <van-icon name="warning-o" />{{ errors.phone }}
        </p>
      </div>

      <div class="field">
        <label class="field__label" :for="`${formId}-detail`">
          详细地址
          <small>{{ form.addressDetail.length }}/255</small>
        </label>
        <div class="field__control field__control--textarea" :class="{ 'is-error': errors.addressDetail }">
          <textarea
            :id="`${formId}-detail`"
            v-model="form.addressDetail"
            rows="2"
            maxlength="255"
            placeholder="如：东区 1 号宿舍楼 305 室 / 图书馆南门取餐点"
            :aria-invalid="Boolean(errors.addressDetail)"
            @input="errors.addressDetail = ''"
          ></textarea>
        </div>
        <p v-if="errors.addressDetail" class="field__error" role="alert">
          <van-icon name="warning-o" />{{ errors.addressDetail }}
        </p>
      </div>

      <div class="field">
        <span class="field__label">楼栋点位 <small>点击快速填入演示坐标，也可手动微调</small></span>
        <LocationPicker v-model="locationModel" :error="errors.coords" />
      </div>

      <button
        type="button"
        class="default-toggle"
        role="switch"
        :aria-checked="form.isDefault"
        @click="form.isDefault = !form.isDefault"
      >
        <span class="default-toggle__text">
          <strong>设为默认地址</strong>
          <small>结算时优先选中该地址</small>
        </span>
        <span class="toggle" :class="{ 'is-on': form.isDefault }" aria-hidden="true"><i></i></span>
      </button>
    </form>

    <template #footer>
      <button type="button" class="wg-btn wg-btn--ghost" :disabled="submitting" @click="visible = false">取消</button>
      <button type="submit" :form="formId" class="wg-btn wg-btn--primary" :disabled="submitting" :aria-busy="submitting">
        <van-loading v-if="submitting" size="16" color="currentColor" />
        <span>{{ submitting ? '保存中…' : '保存地址' }}</span>
      </button>
    </template>
  </BottomSheet>
</template>

<style scoped>
.address-form {
  display: flex;
  flex-direction: column;
  gap: 14px;
  padding-top: 4px;
}

.field__control--textarea {
  align-items: flex-start;
  min-height: 76px;
}

.field__control--textarea textarea {
  padding: 12px 0;
  line-height: 1.55;
}

.default-toggle {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  min-height: 60px;
  padding: 10px 13px;
  border: 1px solid var(--wg-line);
  border-radius: 15px;
  background: #f7faf9;
  text-align: left;
}

.default-toggle__text {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.default-toggle__text strong {
  color: var(--wg-ink);
  font-size: 13px;
  font-weight: 650;
}

.default-toggle__text small {
  color: var(--wg-muted);
  font-size: 11px;
}

.toggle {
  position: relative;
  flex: 0 0 auto;
  width: 48px;
  height: 28px;
  border-radius: 999px;
  background: #d9e5e2;
  transition: background-color 0.22s ease;
}

.toggle i {
  position: absolute;
  top: 3px;
  left: 3px;
  width: 22px;
  height: 22px;
  border-radius: 50%;
  background: #ffffff;
  box-shadow: 0 2px 6px rgba(6, 66, 60, 0.2);
  transition: transform 0.22s cubic-bezier(0.22, 0.8, 0.3, 1.15);
}

.toggle.is-on {
  background: var(--wg-primary);
}

.toggle.is-on i {
  transform: translateX(20px);
}
</style>
