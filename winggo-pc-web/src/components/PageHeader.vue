<script setup lang="ts">
/** 页面标题区：eyebrow + 标题 + 一句话说明 + 右侧操作插槽 */
withDefaults(
  defineProps<{
    title: string
    description?: string
    eyebrow?: string
  }>(),
  { description: '', eyebrow: '' },
)
</script>

<template>
  <header class="page-header">
    <div class="ph-main">
      <div v-if="eyebrow" class="ph-eyebrow">
        <span class="ph-eyebrow-line"></span>
        <span>{{ eyebrow }}</span>
      </div>
      <h1 class="ph-title">{{ title }}</h1>
      <p v-if="description" class="ph-desc">{{ description }}</p>
    </div>
    <div v-if="$slots.actions" class="ph-actions">
      <slot name="actions" />
    </div>
  </header>
</template>

<style scoped>
.page-header {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 16px 24px;
  flex-wrap: wrap;
  padding-top: 4px;
}
.ph-main {
  min-width: 0;
  max-width: 820px;
}
.ph-eyebrow {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 5px;
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 0.16em;
  color: var(--wg-teal-700);
  text-transform: uppercase;
}
.ph-eyebrow-line {
  width: 18px;
  height: 2px;
  border-radius: 99px;
  background: linear-gradient(90deg, var(--wg-teal-500), var(--wg-cyan-500));
}
.ph-title {
  font-family: var(--wg-font-display);
  font-size: 28px;
  font-weight: 720;
  letter-spacing: 0;
  line-height: 1.25;
  color: var(--wg-ink-900);
}
.ph-desc {
  margin-top: 5px;
  font-size: 14px;
  line-height: 1.65;
  color: var(--wg-ink-500);
}
.ph-actions {
  display: flex;
  align-items: center;
  gap: 9px;
  flex-wrap: wrap;
  padding-bottom: 2px;
}

@media (max-width: 767px) {
  .ph-title {
    font-size: 23px;
  }
  .ph-actions {
    width: 100%;
  }
}
</style>
