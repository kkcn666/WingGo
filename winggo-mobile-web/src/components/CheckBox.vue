<script setup lang="ts">
/** 自绘复选框：44px 触控热区，支持全选半选（indeterminate）状态。 */
const props = withDefaults(
  defineProps<{
    modelValue: boolean
    indeterminate?: boolean
    disabled?: boolean
    label?: string
    ariaLabel?: string
  }>(),
  { indeterminate: false, disabled: false, label: '', ariaLabel: '' },
)

const emit = defineEmits<{ 'update:modelValue': [value: boolean] }>()

function toggle(): void {
  if (props.disabled) return
  emit('update:modelValue', !props.modelValue)
}
</script>

<template>
  <button
    type="button"
    class="checkbox"
    :class="{ 'is-checked': props.modelValue, 'is-partial': props.indeterminate && !props.modelValue }"
    role="checkbox"
    :aria-checked="props.indeterminate && !props.modelValue ? 'mixed' : props.modelValue"
    :aria-label="props.ariaLabel || props.label || undefined"
    :disabled="props.disabled"
    @click="toggle"
  >
    <span class="checkbox__box" aria-hidden="true">
      <van-icon v-if="props.modelValue" name="success" />
      <i v-else-if="props.indeterminate" class="checkbox__dash"></i>
    </span>
    <span v-if="props.label || $slots.default" class="checkbox__label"><slot>{{ props.label }}</slot></span>
  </button>
</template>

<style scoped>
.checkbox {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  min-width: 44px;
  min-height: 44px;
  padding: 0 4px;
  color: var(--wg-text);
  font-size: 13.5px;
  line-height: 1.2;
  -webkit-tap-highlight-color: transparent;
}

.checkbox__box {
  display: inline-flex;
  flex: 0 0 22px;
  align-items: center;
  justify-content: center;
  width: 22px;
  height: 22px;
  border: 1.8px solid rgba(16, 73, 67, 0.24);
  border-radius: 8px;
  background: #ffffff;
  color: #ffffff;
  font-size: 12px;
  transition:
    background-color 0.18s ease,
    border-color 0.18s ease,
    transform 0.15s ease;
}

.checkbox:active .checkbox__box {
  transform: scale(0.9);
}

.checkbox.is-checked .checkbox__box,
.checkbox.is-partial .checkbox__box {
  border-color: var(--wg-primary);
  background: linear-gradient(140deg, #16a99b 0%, #0b7b72 100%);
}

.checkbox__dash {
  display: block;
  width: 10px;
  height: 2.4px;
  border-radius: 2px;
  background: #ffffff;
}

.checkbox__label {
  font-weight: 600;
}

.checkbox:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}
</style>
