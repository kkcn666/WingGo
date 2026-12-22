<script setup lang="ts">
import { computed } from 'vue'
import { resolveStatus, type StatusKind } from '@/utils/constants'

/**
 * 统一状态 Tag：订单 / 无人机 / 任务 / 审核 / 菜品上下架 / 机巢 / 角色
 * 优先展示后端返回的 statusLabel（保证与接口文案一致），无则使用冻结枚举中文映射；绝不裸露英文枚举。
 */
const props = withDefaults(
  defineProps<{
    kind: StatusKind
    value: string | null | undefined
    label?: string | null
    size?: 'sm' | 'md'
    dot?: boolean
  }>(),
  { label: '', size: 'md', dot: true },
)

const meta = computed(() => resolveStatus(props.kind, props.value))
const text = computed(() => (props.label && props.label.trim()) || meta.value.label)
</script>

<template>
  <span class="status-tag" :class="[`tone-${meta.tone}`, `size-${size}`, { 'no-dot': !dot }]">
    <i v-if="dot" class="st-dot" aria-hidden="true"></i>
    <span class="st-text">{{ text }}</span>
  </span>
</template>

<style scoped>
.status-tag {
  --tone-bg: #f1f5f9;
  --tone-fg: #52677f;
  --tone-dot: #94a3b8;
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 2px 9px;
  border-radius: 999px;
  background: var(--tone-bg);
  color: var(--tone-fg);
  font-size: 13px;
  font-weight: 600;
  line-height: 1.7;
  white-space: nowrap;
  letter-spacing: 0.01em;
  vertical-align: middle;
}
.status-tag.size-sm {
  padding: 1px 7px;
  font-size: 12px;
  gap: 4px;
  line-height: 1.65;
}
.st-dot {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: var(--tone-dot);
  flex: none;
}
.tone-neutral {
  --tone-bg: #f1f5f9;
  --tone-fg: #52677f;
  --tone-dot: #94a3b8;
}
.tone-teal {
  --tone-bg: #e3f8f5;
  --tone-fg: #0b7a71;
  --tone-dot: #14b8a6;
}
.tone-cyan {
  --tone-bg: #e3f8fc;
  --tone-fg: #0e7490;
  --tone-dot: #06b6d4;
}
.tone-emerald {
  --tone-bg: #e6f8ef;
  --tone-fg: #047857;
  --tone-dot: #10b981;
}
.tone-blue {
  --tone-bg: #e9f1ff;
  --tone-fg: #1d4ed8;
  --tone-dot: #3b82f6;
}
.tone-sky {
  --tone-bg: #e8f5ff;
  --tone-fg: #0369a1;
  --tone-dot: #0ea5e9;
}
.tone-amber {
  --tone-bg: #fff4df;
  --tone-fg: #b45309;
  --tone-dot: #f59e0b;
}
.tone-orange {
  --tone-bg: #fff0e3;
  --tone-fg: #c2410c;
  --tone-dot: #f97316;
}
.tone-rose {
  --tone-bg: #ffecf0;
  --tone-fg: #be123c;
  --tone-dot: #f43f5e;
}
.tone-indigo {
  --tone-bg: #eef0ff;
  --tone-fg: #4338ca;
  --tone-dot: #6366f1;
}
.tone-violet {
  --tone-bg: #f3edff;
  --tone-fg: #6d28d9;
  --tone-dot: #8b5cf6;
}
</style>
