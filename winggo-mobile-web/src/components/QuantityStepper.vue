<script setup lang="ts">
/** 数量步进器：加减按钮均为 44×44 触控热区。 */
const props = withDefaults(
  defineProps<{
    modelValue: number
    min?: number
    max?: number
    size?: 'md' | 'sm'
    label?: string
    disabled?: boolean
  }>(),
  { min: 1, max: 99, size: 'md', label: '数量', disabled: false },
)

const emit = defineEmits<{ 'update:modelValue': [value: number] }>()

function change(delta: number): void {
  if (props.disabled) return
  const next = Math.min(props.max, Math.max(props.min, props.modelValue + delta))
  if (next !== props.modelValue) emit('update:modelValue', next)
}
</script>

<template>
  <div class="stepper" :class="[`stepper--${props.size}`, { 'is-disabled': props.disabled }]" role="group" :aria-label="props.label">
    <button
      type="button"
      class="stepper__btn"
      :disabled="props.disabled || props.modelValue <= props.min"
      :aria-label="`减少${props.label}`"
      @click="change(-1)"
    >
      <van-icon name="minus" />
    </button>
    <span class="stepper__value num" aria-live="polite">{{ props.modelValue }}</span>
    <button
      type="button"
      class="stepper__btn"
      :disabled="props.disabled || props.modelValue >= props.max"
      :aria-label="`增加${props.label}`"
      @click="change(1)"
    >
      <van-icon name="plus" />
    </button>
  </div>
</template>

<style scoped>
.stepper {
  display: inline-flex;
  align-items: center;
  flex: 0 0 auto;
  gap: 2px;
  padding: 2px;
  border: 1px solid var(--wg-line);
  border-radius: 17px;
  background: #f4f9f8;
}

.stepper__btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 44px;
  height: 44px;
  border-radius: 13px;
  background: #ffffff;
  color: var(--wg-ink);
  font-size: 13px;
  box-shadow: 0 3px 8px -4px rgba(6, 66, 60, 0.28);
  transition:
    transform 0.15s ease,
    opacity 0.15s ease,
    background-color 0.15s ease;
}

.stepper__btn:active:not(:disabled) {
  transform: scale(0.9);
  background: var(--wg-primary-soft);
}

.stepper__btn:disabled {
  opacity: 0.32;
  box-shadow: none;
  cursor: not-allowed;
}

.stepper__value {
  min-width: 34px;
  padding: 0 2px;
  color: var(--wg-ink);
  font-size: 16px;
  font-weight: 750;
  text-align: center;
  line-height: 1;
}

.stepper--sm {
  border-radius: 15px;
}

.stepper--sm .stepper__btn {
  width: 44px;
  height: 44px;
  border-radius: 12px;
  font-size: 12px;
}

.stepper--sm .stepper__value {
  min-width: 24px;
  font-size: 15px;
}

.stepper.is-disabled {
  opacity: 0.6;
}
</style>
