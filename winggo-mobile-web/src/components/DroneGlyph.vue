<script setup lang="ts">
/** 翼递无人机线描图标（四旋翼 + 餐盒），颜色跟随 currentColor，餐盒为暖橙。 */
withDefaults(defineProps<{ size?: number }>(), { size: 40 })
</script>

<template>
  <svg :width="size" :height="size" viewBox="0 0 48 48" fill="none" aria-hidden="true">
    <g stroke="currentColor" stroke-width="2.6" stroke-linecap="round" opacity=".9">
      <path d="M15 18 L20 23" />
      <path d="M33 18 L28 23" />
      <path d="M15 36 L20 31" />
      <path d="M33 36 L28 31" />
    </g>
    <g fill="currentColor" opacity=".78">
      <ellipse cx="11.5" cy="15.5" rx="8" ry="2.3" />
      <ellipse cx="36.5" cy="15.5" rx="8" ry="2.3" />
      <ellipse cx="11.5" cy="38.5" rx="8" ry="2.3" />
      <ellipse cx="36.5" cy="38.5" rx="8" ry="2.3" />
    </g>
    <rect x="16.5" y="18.5" width="15" height="13" rx="5.5" fill="currentColor" />
    <circle cx="24" cy="25" r="2.2" fill="#ffffff" opacity=".9" />
    <path d="M24 31.5 v3" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" />
    <rect x="19" y="34.5" width="10" height="7" rx="2.4" fill="var(--wg-accent, #ff7a3d)" />
    <path d="M24 34.5 v7" stroke="#ffffff" stroke-width="1.5" opacity=".7" />
  </svg>
</template>
