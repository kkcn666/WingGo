<script setup lang="ts">
import { computed, useId } from 'vue'

/** 翼递品牌标：渐变圆角方块内的一枚「纸飞机 / 翼」+ 暖橙圆点。 */
const props = withDefaults(defineProps<{ size?: number; variant?: 'color' | 'white' }>(), {
  size: 40,
  variant: 'color',
})

const rawId = useId()
const gradientId = computed(() => `wg-brand-${rawId.replace(/[^a-zA-Z0-9_-]/g, '')}`)
</script>

<template>
  <svg
    :width="props.size"
    :height="props.size"
    viewBox="0 0 48 48"
    role="img"
    aria-label="翼递 WingGo"
    class="brand-mark"
  >
    <defs>
      <linearGradient :id="gradientId" x1="0" y1="0" x2="1" y2="1">
        <stop offset="0" stop-color="#1ab8a7" />
        <stop offset="1" stop-color="#07665f" />
      </linearGradient>
    </defs>
    <template v-if="props.variant === 'color'">
      <rect width="48" height="48" rx="15" :fill="`url(#${gradientId})`" />
      <circle cx="39" cy="38" r="4.2" fill="#FFB27F" />
      <path d="M10.5 24.6 L37.5 11.6 L30.2 36.6 L23.6 27.7 Z" fill="#fff" />
      <path d="M23.6 27.7 L37.5 11.6" stroke="#0A6F67" stroke-width="2" stroke-linecap="round" opacity=".55" />
      <path d="M10.5 24.6 L23.6 27.7" stroke="#0A6F67" stroke-width="1.6" stroke-linecap="round" opacity=".35" />
    </template>
    <template v-else>
      <path d="M6 25.4 L42 8.5 L32.6 40 L24.3 28.9 Z" fill="#fff" />
      <path d="M24.3 28.9 L42 8.5" stroke="#ffffff" stroke-width="2.2" stroke-linecap="round" opacity=".5" />
      <circle cx="41" cy="38" r="4" fill="#FFB27F" />
    </template>
  </svg>
</template>

<style scoped>
.brand-mark {
  display: block;
  flex: 0 0 auto;
}
</style>
