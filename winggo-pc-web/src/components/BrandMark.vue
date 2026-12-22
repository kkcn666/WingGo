<script setup lang="ts">
/** 翼递 WingGo 品牌标识：折纸机翼 + 航迹弧线，是整套界面的视觉锚点 */
withDefaults(
  defineProps<{
    /** 图标尺寸（px） */
    size?: number
    /** light：深色底上使用（白色文字）；dark：浅色底上使用 */
    variant?: 'light' | 'dark'
    iconOnly?: boolean
    showTagline?: boolean
  }>(),
  { size: 38, variant: 'dark', iconOnly: false, showTagline: true },
)
</script>

<template>
  <div class="brand-mark" :class="[`is-${variant}`, { 'is-icon-only': iconOnly }]" :style="{ '--brand-icon': `${size}px` }">
    <span class="bm-icon" aria-hidden="true">
      <svg viewBox="0 0 48 48" role="img" aria-label="翼递 WingGo">
        <defs>
          <linearGradient id="bm-grad" x1="0" y1="0" x2="1" y2="1">
            <stop offset="0" stop-color="#16b3a4" />
            <stop offset="1" stop-color="#0b90a8" />
          </linearGradient>
          <linearGradient id="bm-shine" x1="0" y1="0" x2="1" y2="1">
            <stop offset="0" stop-color="#ffffff" stop-opacity=".32" />
            <stop offset=".6" stop-color="#ffffff" stop-opacity="0" />
          </linearGradient>
        </defs>
        <rect width="48" height="48" rx="14" fill="url(#bm-grad)" />
        <rect width="48" height="48" rx="14" fill="url(#bm-shine)" />
        <path d="M38.5 9.5 9.5 21.6l12.4 5.2L27.8 37.2 38.5 9.5Z" fill="#ffffff" />
        <path d="M38.5 9.5 21.9 26.8l5.9 10.4L38.5 9.5Z" fill="#073e4a" fill-opacity=".28" />
        <path
          d="M8.2 32.6c8.9 6.2 22.2 6.8 31.4 1.6"
          fill="none"
          stroke="#ffffff"
          stroke-opacity=".62"
          stroke-width="2"
          stroke-linecap="round"
          stroke-dasharray="1.5 5"
        />
        <circle cx="38.8" cy="33.6" r="1.9" fill="#ffffff" fill-opacity=".9" />
      </svg>
    </span>
    <span v-if="!iconOnly" class="bm-text">
      <span class="bm-name">翼递<span class="bm-en">WingGo</span></span>
      <span v-if="showTagline" class="bm-tag">低空校园配送调度平台</span>
    </span>
  </div>
</template>

<style scoped>
.brand-mark {
  display: inline-flex;
  align-items: center;
  gap: 11px;
  min-width: 0;
  line-height: 1;
}
.bm-icon {
  flex: none;
  width: var(--brand-icon);
  height: var(--brand-icon);
  border-radius: calc(var(--brand-icon) * 0.29);
  box-shadow: 0 10px 24px -12px rgba(13, 148, 136, 0.72);
  overflow: hidden;
  display: inline-flex;
}
.bm-icon svg {
  width: 100%;
  height: 100%;
  display: block;
}
.bm-text {
  display: flex;
  flex-direction: column;
  gap: 5px;
  min-width: 0;
}
.bm-name {
  display: inline-flex;
  align-items: baseline;
  gap: 6px;
  font-size: calc(var(--brand-icon) * 0.5 + 2px);
  font-weight: 800;
  letter-spacing: 0.02em;
  color: var(--wg-ink-900);
  white-space: nowrap;
}
.bm-en {
  font-family: 'Inter', 'Segoe UI', var(--wg-font);
  font-size: 0.76em;
  font-weight: 700;
  letter-spacing: 0.01em;
  opacity: 0.82;
}
.bm-tag {
  font-size: 12px;
  font-weight: 500;
  letter-spacing: 0.08em;
  color: var(--wg-ink-500);
  white-space: nowrap;
}
.is-light .bm-name {
  color: #ffffff;
}
.is-light .bm-en {
  color: #a7f3ea;
  opacity: 1;
}
.is-light .bm-tag {
  color: #b8d2e3;
}
.is-icon-only {
  gap: 0;
}
</style>
