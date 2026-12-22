<script setup lang="ts">
/**
 * 审核结论面板（商家入驻审核 / 菜品审核共用）
 * - 明确选择“通过 / 驳回”；驳回时审核意见必填（1–200 字），通过时选填（按契约 D-05 / D-20）
 * - 防重复提交由 busy 控制；服务端错误通过 defineExpose().setError 展示在表单内
 */
import { computed, ref } from 'vue'
import { CircleCheck, CircleClose } from '@element-plus/icons-vue'

const props = withDefaults(
  defineProps<{
    busy: boolean
    approveText?: string
    rejectText?: string
    approveHint?: string
    rejectHint?: string
    quickRemarks?: string[]
    disabled?: boolean
  }>(),
  {
    approveText: '通过申请',
    rejectText: '驳回申请',
    approveHint: '符合要求，同意通过',
    rejectHint: '不符合要求，需填写原因',
    quickRemarks: () => [],
    disabled: false,
  },
)

const emit = defineEmits<{
  (event: 'submit', payload: { approved: boolean; remark?: string }): void
}>()

const fieldId = `audit-remark-${Math.random().toString(36).slice(2, 8)}`
const decision = ref<'' | 'approve' | 'reject'>('')
const remark = ref('')
const error = ref('')

const placeholder = computed(() => {
  if (decision.value === 'reject') return '请填写驳回原因（必填，1–200 字），将展示给申请人以便修改后重新提交…'
  return '可填写通过意见（选填），例如：资料齐全，符合入驻要求。'
})

const submitText = computed(() => {
  if (decision.value === 'reject') return `确认${props.rejectText}`
  if (decision.value === 'approve') return `确认${props.approveText}`
  return '提交审核结果'
})

function select(value: 'approve' | 'reject'): void {
  if (props.busy) return
  decision.value = value
  error.value = ''
}

function pickRemark(text: string): void {
  if (props.busy) return
  remark.value = text
  error.value = ''
}

function submit(): void {
  if (props.busy || props.disabled) return
  if (!decision.value) {
    error.value = '请先选择审核结论：通过或驳回'
    return
  }
  const text = remark.value.trim()
  if (decision.value === 'reject' && !text) {
    error.value = '驳回时必须填写审核意见（1–200 字）'
    return
  }
  if (text.length > 200) {
    error.value = '审核意见不能超过 200 字'
    return
  }
  error.value = ''
  emit('submit', { approved: decision.value === 'approve', remark: text || undefined })
}

function setError(message: string): void {
  error.value = message || '审核提交失败，请稍后重试'
}

function reset(): void {
  decision.value = ''
  remark.value = ''
  error.value = ''
}

defineExpose({ setError, reset })
</script>

<template>
  <div class="audit-panel">
    <div class="ap-head">
      <h4 class="ap-title">审核结论</h4>
      <span class="ap-required">请选择通过或驳回</span>
    </div>

    <div class="ap-options" role="radiogroup" aria-label="审核结论">
      <button
        type="button"
        role="radio"
        class="ap-option is-approve"
        :class="{ 'is-active': decision === 'approve' }"
        :aria-checked="decision === 'approve'"
        :disabled="busy || disabled"
        @click="select('approve')"
      >
        <span class="apo-icon" aria-hidden="true"><el-icon><CircleCheck /></el-icon></span>
        <span class="apo-text">
          <b>{{ approveText }}</b>
          <small>{{ approveHint }}</small>
        </span>
        <span class="apo-radio" aria-hidden="true"><i></i></span>
      </button>
      <button
        type="button"
        role="radio"
        class="ap-option is-reject"
        :class="{ 'is-active': decision === 'reject' }"
        :aria-checked="decision === 'reject'"
        :disabled="busy || disabled"
        @click="select('reject')"
      >
        <span class="apo-icon" aria-hidden="true"><el-icon><CircleClose /></el-icon></span>
        <span class="apo-text">
          <b>{{ rejectText }}</b>
          <small>{{ rejectHint }}</small>
        </span>
        <span class="apo-radio" aria-hidden="true"><i></i></span>
      </button>
    </div>

    <div class="ap-field">
      <div class="ap-label-row">
        <label :for="fieldId" class="ap-label">
          审核意见
          <em v-if="decision === 'reject'">* 必填</em>
          <span v-else>{{ decision === 'approve' ? '选填' : '选择结论后填写' }}</span>
        </label>
        <span class="ap-count num">{{ remark.trim().length }} / 200</span>
      </div>
      <el-input
        :id="fieldId"
        v-model="remark"
        type="textarea"
        :rows="3"
        maxlength="200"
        :disabled="busy || disabled"
        :placeholder="placeholder"
        @input="error = ''"
      />
    </div>

    <div v-if="quickRemarks.length" class="ap-quick">
      <span class="ap-quick-label">快捷意见</span>
      <button
        v-for="text in quickRemarks"
        :key="text"
        type="button"
        class="ap-chip"
        :class="{ 'is-on': remark.trim() === text }"
        :disabled="busy"
        @click="pickRemark(text)"
      >
        {{ text }}
      </button>
    </div>

    <p v-if="error" class="ap-error" role="alert">{{ error }}</p>

    <div class="ap-actions">
      <span class="ap-note">仅「待审核」状态可提交；提交后将写入审核记录并即时生效。</span>
      <el-button type="primary" :loading="busy" :disabled="busy || disabled" @click="submit">
        {{ busy ? '正在提交审核…' : submitText }}
      </el-button>
    </div>
  </div>
</template>

<style scoped>
.audit-panel {
  display: flex;
  flex-direction: column;
  gap: 11px;
  padding: 14px 15px 15px;
  border-radius: 15px;
  border: 1px solid #dbece9;
  background: linear-gradient(160deg, #f5fcfb 0%, #ffffff 72%);
}
.ap-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
}
.ap-title {
  font-size: 14px;
  font-weight: 700;
  color: var(--wg-ink-900);
  letter-spacing: 0.01em;
}
.ap-required {
  font-size: 10.5px;
  color: var(--wg-ink-400);
}
.ap-options {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 9px;
}
.ap-option {
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 10px 10px;
  border-radius: 12px;
  border: 1.5px solid #e2eaf1;
  background: #fff;
  cursor: pointer;
  text-align: left;
  font-family: inherit;
  transition: all 0.18s ease;
}
.ap-option:disabled {
  cursor: not-allowed;
  opacity: 0.62;
}
.ap-option:hover:not(:disabled) {
  border-color: #c3dce6;
  box-shadow: 0 12px 24px -22px rgba(16, 36, 60, 0.5);
}
.apo-icon {
  flex: none;
  width: 32px;
  height: 32px;
  border-radius: 9px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 18px;
  background: #f1f6f9;
  color: #8297aa;
  transition: all 0.18s ease;
}
.apo-text {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 1px;
}
.apo-text b {
  font-size: 12.5px;
  font-weight: 650;
  color: var(--wg-ink-800);
  line-height: 1.45;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.apo-text small {
  font-size: 9.5px;
  color: var(--wg-ink-400);
  line-height: 1.45;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.apo-radio {
  flex: none;
  width: 17px;
  height: 17px;
  border-radius: 50%;
  border: 1.6px solid #c7d6e2;
  background: #fff;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  transition: all 0.18s ease;
}
.apo-radio i {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: transparent;
  transition: all 0.18s ease;
}
.ap-option.is-approve.is-active {
  border-color: #35a99f;
  background: #f2fcfb;
  box-shadow: 0 0 0 3px rgba(20, 184, 166, 0.1);
}
.ap-option.is-approve.is-active .apo-icon {
  color: #0b7a71;
  background: #d9f5f1;
}
.ap-option.is-approve.is-active .apo-radio {
  border-color: var(--wg-teal-600);
}
.ap-option.is-approve.is-active .apo-radio i {
  background: var(--wg-teal-600);
}
.ap-option.is-approve.is-active .apo-text b {
  color: var(--wg-teal-800);
}
.ap-option.is-reject.is-active {
  border-color: #e56a7e;
  background: #fff6f8;
  box-shadow: 0 0 0 3px rgba(244, 63, 94, 0.09);
}
.ap-option.is-reject.is-active .apo-icon {
  color: #be123c;
  background: #ffe4e9;
}
.ap-option.is-reject.is-active .apo-radio {
  border-color: #e11d48;
}
.ap-option.is-reject.is-active .apo-radio i {
  background: #e11d48;
}
.ap-option.is-reject.is-active .apo-text b {
  color: #9f1239;
}

.ap-field {
  display: flex;
  flex-direction: column;
  gap: 5px;
}
.ap-label-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}
.ap-label {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 12px;
  font-weight: 650;
  color: var(--wg-ink-700);
}
.ap-label em {
  font-style: normal;
  font-size: 10px;
  font-weight: 700;
  color: #be123c;
  padding: 0 5px;
  border-radius: 5px;
  background: #ffe9ed;
  line-height: 1.7;
}
.ap-label span {
  font-size: 10px;
  font-weight: 500;
  color: var(--wg-ink-400);
}
.ap-count {
  font-size: 10.5px;
  color: var(--wg-ink-400);
}
.ap-quick {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 5px;
}
.ap-quick-label {
  font-size: 10.5px;
  color: var(--wg-ink-500);
  margin-right: 2px;
}
.ap-chip {
  padding: 2px 8px;
  border-radius: 999px;
  border: 1px solid #e2ebf2;
  background: #fff;
  color: var(--wg-ink-600);
  font-size: 10.5px;
  font-family: inherit;
  cursor: pointer;
  transition: all 0.18s ease;
  line-height: 1.7;
}
.ap-chip:hover:not(:disabled) {
  border-color: #a7ddd7;
  color: var(--wg-teal-700);
}
.ap-chip.is-on {
  background: #eafaf7;
  border-color: #8fd4cd;
  color: var(--wg-teal-800);
  font-weight: 600;
}
.ap-error {
  display: flex;
  align-items: flex-start;
  gap: 5px;
  padding: 7px 10px;
  border-radius: 9px;
  background: #fff1f3;
  border: 1px solid #fbd5db;
  color: #a5142f;
  font-size: 11.5px;
  line-height: 1.6;
}
.ap-actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
  padding-top: 2px;
}
.ap-note {
  flex: 1;
  min-width: 160px;
  font-size: 10px;
  color: var(--wg-ink-400);
  line-height: 1.55;
}
@media (max-width: 520px) {
  .ap-options {
    grid-template-columns: 1fr;
  }
}
</style>
