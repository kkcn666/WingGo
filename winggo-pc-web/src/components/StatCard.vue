<script setup lang="ts">
import type { Component } from 'vue'
import { RouterLink } from 'vue-router'
import { ArrowRight } from '@element-plus/icons-vue'

/** 指标卡：支持可点击跳转、图标色调、单位、说明与骨架加载 */
withDefaults(
  defineProps<{
    label: string
    value: string | number
    suffix?: string
    hint?: string
    icon: Component
    tone?: 'teal' | 'sky' | 'amber' | 'rose' | 'indigo' | 'violet' | 'emerald'
    to?: string
    loading?: boolean
    emphasis?: boolean
  }>(),
  { suffix: '', hint: '', tone: 'teal', to: '', loading: false, emphasis: false },
)
</script>

<template>
  <component
    :is="to ? RouterLink : 'div'"
    :to="to || undefined"
    class="stat-card"
    :class="[`tone-${tone}`, { 'is-clickable': !!to, 'is-emphasis': emphasis }]"
  >
    <div class="sc-head">
      <span class="sc-label">{{ label }}</span>
      <span class="sc-icon" aria-hidden="true"><el-icon><component :is="icon" /></el-icon></span>
    </div>
    <template v-if="loading">
      <div class="sk sc-sk-value"></div>
      <div class="sk sk-line sc-sk-hint"></div>
    </template>
    <template v-else>
      <div class="sc-value-row">
        <span class="sc-value num">{{ value }}</span>
        <span v-if="suffix" class="sc-suffix">{{ suffix }}</span>
      </div>
      <div class="sc-foot">
        <span v-if="hint" class="sc-hint">{{ hint }}</span>
        <span v-if="to" class="sc-arrow" aria-hidden="true"><el-icon><ArrowRight /></el-icon></span>
      </div>
    </template>
  </component>
</template>

<style scoped>
.stat-card {
  --sc-accent: #0d9488;
  --sc-accent-soft: rgba(13, 148, 136, 0.12);
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
  padding: 14px 18px 15px;
  background: #fff;
  border: 1px solid rgba(213, 225, 236, 0.72);
  border-radius: var(--wg-radius-lg);
  box-shadow: var(--wg-shadow-card);
  overflow: hidden;
  transition:
    transform 0.2s ease,
    box-shadow 0.2s ease,
    border-color 0.2s ease;
}
.stat-card.is-clickable {
  cursor: pointer;
}
.stat-card.is-clickable:hover {
  transform: translateY(-2px);
  box-shadow: var(--wg-shadow-lift);
  border-color: rgba(153, 217, 211, 0.85);
}
.sc-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}
.sc-label {
  font-size: 14px;
  font-weight: 600;
  color: var(--wg-ink-700);
  letter-spacing: 0.01em;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.sc-icon {
  flex: none;
  width: 34px;
  height: 34px;
  border-radius: 11px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 17px;
  color: var(--sc-accent);
  background: var(--sc-accent-soft);
}
.sc-value-row {
  display: flex;
  align-items: baseline;
  gap: 6px;
  min-width: 0;
}
.sc-value {
  font-family: var(--wg-font-display);
  font-size: 30px;
  font-weight: 700;
  letter-spacing: -0.015em;
  line-height: 1.15;
  color: var(--wg-ink-900);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.sc-suffix {
  font-size: 13px;
  font-weight: 600;
  color: var(--wg-ink-500);
  white-space: nowrap;
}
.sc-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  min-height: 18px;
}
.sc-hint {
  font-size: 13px;
  color: var(--wg-ink-500);
  line-height: 1.5;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.sc-arrow {
  color: var(--sc-accent);
  font-size: 14px;
  opacity: 0.7;
  transition: transform 0.2s ease;
  display: inline-flex;
}
.is-clickable:hover .sc-arrow {
  transform: translateX(3px);
  opacity: 1;
}
.sc-sk-value {
  height: 30px;
  width: 58%;
  margin-top: 2px;
}
.sc-sk-hint {
  width: 72%;
  margin-top: 2px;
}
.is-emphasis {
  background:
    radial-gradient(140px 120px at 100% 0%, rgba(45, 212, 191, 0.22), transparent 70%),
    linear-gradient(140deg, #0a2743, #0d3a55);
  border-color: rgba(45, 212, 191, 0.22);
}
.is-emphasis .sc-label,
.is-emphasis .sc-suffix,
.is-emphasis .sc-hint {
  color: rgba(214, 234, 248, 0.72);
}
.is-emphasis .sc-value {
  color: #fff;
}
.is-emphasis .sc-icon {
  color: #99f6e4;
  background: rgba(45, 212, 191, 0.16);
}
.is-emphasis .sc-arrow {
  color: #99f6e4;
}
.tone-teal {
  --sc-accent: #0d9488;
  --sc-accent-soft: rgba(13, 148, 136, 0.11);
}
.tone-sky {
  --sc-accent: #0284c7;
  --sc-accent-soft: rgba(14, 165, 233, 0.12);
}
.tone-amber {
  --sc-accent: #d97706;
  --sc-accent-soft: rgba(245, 158, 11, 0.14);
}
.tone-rose {
  --sc-accent: #e11d48;
  --sc-accent-soft: rgba(244, 63, 94, 0.11);
}
.tone-indigo {
  --sc-accent: #4f46e5;
  --sc-accent-soft: rgba(99, 102, 241, 0.12);
}
.tone-violet {
  --sc-accent: #7c3aed;
  --sc-accent-soft: rgba(139, 92, 246, 0.12);
}
.tone-emerald {
  --sc-accent: #059669;
  --sc-accent-soft: rgba(16, 185, 129, 0.12);
}
</style>
