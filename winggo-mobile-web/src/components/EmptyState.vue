<script setup lang="ts">
/** 空态 / 错误态统一插画：轨道环 + 渐变圆底 + 图标，可通过插槽放操作按钮。 */
withDefaults(
  defineProps<{
    icon?: string
    title: string
    description?: string
    tone?: 'default' | 'error'
  }>(),
  { icon: 'default', description: '', tone: 'default' },
)
</script>

<template>
  <div class="empty-state" :class="`empty-state--${tone}`" role="status">
    <div class="empty-state__art" aria-hidden="true">
      <span class="empty-state__orbit"></span>
      <span class="empty-state__orbit empty-state__orbit--inner"></span>
      <span class="empty-state__core"><van-icon :name="icon" /></span>
      <span class="empty-state__spark empty-state__spark--a"></span>
      <span class="empty-state__spark empty-state__spark--b"></span>
      <span class="empty-state__spark empty-state__spark--c"></span>
    </div>
    <h3 class="empty-state__title">{{ title }}</h3>
    <p v-if="description" class="empty-state__desc">{{ description }}</p>
    <div v-if="$slots.default" class="empty-state__actions">
      <slot />
    </div>
  </div>
</template>

<style scoped>
.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 36px 20px 28px;
  text-align: center;
}

.empty-state__art {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  width: 116px;
  height: 116px;
  margin-bottom: 18px;
}

.empty-state__orbit {
  position: absolute;
  inset: 0;
  border: 1.5px dashed rgba(14, 140, 130, 0.26);
  border-radius: 50%;
  transform: rotate(-18deg);
}

.empty-state__orbit--inner {
  inset: 14px;
  border-style: solid;
  border-color: rgba(14, 140, 130, 0.08);
  transform: none;
}

.empty-state__core {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  width: 68px;
  height: 68px;
  border-radius: 24px;
  background: linear-gradient(145deg, #eaf8f5 0%, #ffffff 100%);
  color: var(--wg-primary);
  font-size: 32px;
  box-shadow:
    0 14px 26px -14px rgba(8, 94, 86, 0.4),
    inset 0 0 0 1px rgba(255, 255, 255, 0.9);
}

.empty-state__spark {
  position: absolute;
  border-radius: 50%;
  background: var(--wg-accent);
  opacity: 0.85;
}

.empty-state__spark--a {
  top: 12px;
  right: 16px;
  width: 8px;
  height: 8px;
}

.empty-state__spark--b {
  bottom: 16px;
  left: 8px;
  width: 5px;
  height: 5px;
  background: var(--wg-primary-bright);
}

.empty-state__spark--c {
  top: 26px;
  left: 6px;
  width: 4px;
  height: 4px;
  background: var(--wg-amber);
}

.empty-state__title {
  color: var(--wg-ink);
  font-size: 16px;
  font-weight: 750;
  line-height: 1.4;
}

.empty-state__desc {
  max-width: 270px;
  margin-top: 6px;
  color: var(--wg-muted);
  font-size: 12.5px;
  line-height: 1.65;
  word-break: break-word;
}

.empty-state--error .empty-state__core {
  color: var(--wg-danger);
  background: linear-gradient(145deg, #fff3f0 0%, #ffffff 100%);
}

.empty-state--error .empty-state__orbit {
  border-color: rgba(226, 87, 69, 0.24);
}

.empty-state__actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: center;
  gap: 10px;
  margin-top: 18px;
}
</style>
