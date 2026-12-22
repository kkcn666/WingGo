<script setup lang="ts">
/** 空状态：统一插画 + 标题 + 说明 + 操作插槽 */
withDefaults(
  defineProps<{
    title?: string
    description?: string
    compact?: boolean
  }>(),
  { title: '暂无数据', description: '', compact: false },
)
</script>

<template>
  <div class="empty-state" :class="{ 'is-compact': compact }" role="status">
    <div class="empty-art" aria-hidden="true">
      <svg viewBox="0 0 132 92" fill="none">
        <ellipse cx="66" cy="76" rx="44" ry="8" fill="#0e7490" opacity=".07" />
        <circle cx="66" cy="44" r="34" fill="#f0f9f8" />
        <circle cx="66" cy="44" r="34" stroke="#bfe6e2" stroke-dasharray="3 6" stroke-width="1.6" />
        <path d="M35 47c17-9 36-13 62-11" stroke="#7dd3c8" stroke-width="1.8" stroke-linecap="round" stroke-dasharray="2 6" />
        <circle cx="96" cy="36" r="3.2" fill="#2dd4bf" />
        <path d="M66 27 47 35l9 4.4 4 9L66 27Z" fill="#0d9488" />
        <path d="M66 27 56 39.4l4 9L66 27Z" fill="#0b7a71" opacity=".42" />
        <g stroke="#94c9d6" stroke-width="1.5" stroke-linecap="round">
          <path d="M34 26h7M88 63h7M98 22l4 4M27 58l4 4" opacity=".8" />
        </g>
        <circle cx="24" cy="36" r="2" fill="#bae6e1" />
        <circle cx="104" cy="52" r="2.2" fill="#c6e5ee" />
      </svg>
    </div>
    <p class="empty-title">{{ title }}</p>
    <p v-if="description" class="empty-desc">{{ description }}</p>
    <div v-if="$slots.default" class="empty-action"><slot /></div>
  </div>
</template>

<style scoped>
.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  text-align: center;
  padding: 44px 20px 48px;
  gap: 6px;
}
.empty-state.is-compact {
  padding: 22px 12px 24px;
}
.empty-art {
  width: 132px;
  height: 92px;
  margin-bottom: 8px;
}
.is-compact .empty-art {
  width: 96px;
  height: 68px;
  margin-bottom: 4px;
}
.empty-art svg {
  width: 100%;
  height: 100%;
  display: block;
}
.empty-title {
  font-size: 14.5px;
  font-weight: 700;
  color: var(--wg-ink-800);
  line-height: 1.5;
}
.is-compact .empty-title {
  font-size: 13px;
}
.empty-desc {
  max-width: 360px;
  font-size: 12.5px;
  color: var(--wg-ink-500);
  line-height: 1.65;
}
.empty-action {
  margin-top: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  flex-wrap: wrap;
}
</style>
