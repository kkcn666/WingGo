<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import BottomSheet from './BottomSheet.vue'

/** 取消订单弹层：可选原因快捷填入 + 自定义说明（≤200 字）。 */
const props = withDefaults(
  defineProps<{
    show: boolean
    loading?: boolean
    orderStatus?: string
  }>(),
  { loading: false, orderStatus: '' },
)

const emit = defineEmits<{
  'update:show': [value: boolean]
  confirm: [reason: string]
}>()

const PRESET_REASONS = ['临时有事，不想要了', '点错了菜品或地址', '想换一家店', '其他原因']

const reason = ref('')

const visible = computed({
  get: () => props.show,
  set: (value: boolean) => emit('update:show', value),
})

const note = computed(() => {
  if (props.orderStatus === 'ASSIGNED') {
    return '无人机尚未起飞，取消后将自动释放机位、生成模拟退款编号；不会发生真实退款。'
  }
  return '订单取消后将生成模拟退款编号（演示数据），不会发生真实退款。订单进入配送中后不可取消。'
})

watch(
  () => props.show,
  (show) => {
    if (show) reason.value = ''
  },
)

function pickPreset(preset: string): void {
  reason.value = reason.value === preset ? '' : preset
}

function close(): void {
  if (props.loading) return
  visible.value = false
}

function confirmCancel(): void {
  if (props.loading) return
  emit('confirm', reason.value.trim())
}

function onOverlayUpdate(value: boolean): void {
  if (!value && props.loading) return
  visible.value = value
}
</script>

<template>
  <BottomSheet
    :show="props.show"
    title="取消订单"
    subtitle="请确认是否取消本次订单"
    :close-on-click-overlay="!props.loading"
    @update:show="onOverlayUpdate"
  >
    <div class="cancel-sheet">
      <div class="cancel-note">
        <van-icon name="info-o" />
        <p>{{ note }}</p>
      </div>

      <div class="cancel-sheet__block">
        <p class="cancel-sheet__label">取消原因 <small>选填</small></p>
        <div class="cancel-sheet__chips">
          <button
            v-for="preset in PRESET_REASONS"
            :key="preset"
            type="button"
            class="cancel-chip"
            :class="{ 'is-active': reason === preset }"
            :aria-pressed="reason === preset"
            :disabled="props.loading"
            @click="pickPreset(preset)"
          >
            {{ preset }}
          </button>
        </div>
      </div>

      <div class="field">
        <label class="field__label" for="cancel-reason-input">
          补充说明
          <small>{{ reason.length }}/200</small>
        </label>
        <div class="field__control field__control--area">
          <textarea
            id="cancel-reason-input"
            v-model="reason"
            rows="3"
            maxlength="200"
            placeholder="选填，可补充取消原因（最多 200 字）"
            :disabled="props.loading"
          ></textarea>
        </div>
      </div>
    </div>

    <template #footer>
      <button type="button" class="wg-btn wg-btn--ghost" :disabled="props.loading" @click="close">再想想</button>
      <button type="button" class="wg-btn wg-btn--danger-solid" :disabled="props.loading" :aria-busy="props.loading" @click="confirmCancel">
        <van-loading v-if="props.loading" size="16" color="currentColor" />
        <span>{{ props.loading ? '取消中…' : '确认取消订单' }}</span>
      </button>
    </template>
  </BottomSheet>
</template>

<style scoped>
.cancel-sheet {
  display: flex;
  flex-direction: column;
  gap: 14px;
  padding-top: 2px;
}

.cancel-note {
  display: flex;
  align-items: flex-start;
  gap: 7px;
  padding: 10px 12px;
  border-radius: 13px;
  background: var(--wg-amber-soft);
  color: #8a5a12;
  font-size: 12px;
  line-height: 1.6;
}

.cancel-note .van-icon {
  flex: 0 0 auto;
  margin-top: 2px;
  font-size: 15px;
}

.cancel-sheet__label {
  margin-bottom: 8px;
  color: var(--wg-text);
  font-size: 13px;
  font-weight: 650;
}

.cancel-sheet__label small {
  margin-left: 3px;
  color: var(--wg-muted);
  font-size: 11px;
  font-weight: 400;
}

.cancel-sheet__chips {
  display: flex;
  flex-wrap: wrap;
  gap: 7px;
}

.cancel-chip {
  display: inline-flex;
  align-items: center;
  min-height: 44px;
  padding: 0 12px;
  border: 1px solid var(--wg-line);
  border-radius: 13px;
  background: #f7faf9;
  color: var(--wg-text);
  font-size: 12.5px;
  line-height: 1.3;
  transition:
    border-color 0.18s ease,
    background-color 0.18s ease,
    color 0.18s ease;
}

.cancel-chip.is-active {
  border-color: var(--wg-danger);
  background: var(--wg-danger-soft);
  color: #b34434;
  font-weight: 650;
}

.cancel-chip:disabled {
  opacity: 0.5;
}

.field__control--area {
  align-items: flex-start;
  min-height: 92px;
}

.field__control--area textarea {
  padding: 12px 0;
  line-height: 1.6;
}
</style>
