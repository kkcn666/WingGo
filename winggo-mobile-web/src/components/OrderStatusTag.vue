<script setup lang="ts">
import { computed } from 'vue'
import { orderStatusLabel, orderStatusTone } from '@/utils/orderStatus'

/** 订单状态标签：中文来自后端 statusLabel（缺失时按冻结枚举回退），颜色由状态色调决定。 */
const props = withDefaults(
  defineProps<{
    status: string
    label?: string
    size?: 'sm' | 'md'
  }>(),
  { label: '', size: 'md' },
)

const tone = computed(() => orderStatusTone(props.status))
const text = computed(() => orderStatusLabel(props.status, props.label || undefined))
</script>

<template>
  <span class="status-tag" :class="[`status-tag--${tone}`, `status-tag--${props.size}`]">
    <i class="status-tag__dot" aria-hidden="true"></i>
    <span>{{ text }}</span>
  </span>
</template>

<style scoped>
.status-tag {
  display: inline-flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 5px;
  padding: 0 10px;
  border-radius: 999px;
  font-size: 13px;
  font-weight: 700;
  line-height: 1;
  white-space: nowrap;
  height: 27px;
}

.status-tag--sm {
  height: 23px;
  padding: 0 8px;
  gap: 4px;
  font-size: 12px;
}

.status-tag__dot {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: currentColor;
}

.status-tag--waiting {
  background: var(--wg-amber-soft);
  color: #9b6415;
}

.status-tag--progress {
  background: var(--wg-primary-soft);
  color: var(--wg-primary-strong);
}

.status-tag--done {
  background: var(--wg-success-soft);
  color: #167855;
}

.status-tag--muted {
  background: #edf2f1;
  color: #647875;
}

.status-tag--danger {
  background: var(--wg-danger-soft);
  color: #bd4534;
}
</style>
