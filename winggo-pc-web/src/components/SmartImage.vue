<script setup lang="ts">
import { ref, watch } from 'vue'
import { Picture } from '@element-plus/icons-vue'
import { FALLBACK_DISH_IMAGE } from '@/utils/constants'

/**
 * 本地图片组件：空地址 → fallback；加载失败 → 先换 fallback，仍失败 → CSS 占位。
 * 全程使用 public/images 下的本地静态资源，不依赖外网。
 */
const props = withDefaults(
  defineProps<{
    src?: string | null
    alt?: string
    fallback?: string
    fit?: 'cover' | 'contain'
  }>(),
  { src: '', alt: '', fallback: FALLBACK_DISH_IMAGE, fit: 'cover' },
)

const currentSrc = ref('')
const usedFallback = ref(false)
const hardFailed = ref(false)

function normalize(value: string | null | undefined): string {
  const text = (value || '').trim()
  return text || props.fallback
}

watch(
  () => props.src,
  (value) => {
    currentSrc.value = normalize(value)
    usedFallback.value = currentSrc.value === props.fallback
    hardFailed.value = false
  },
  { immediate: true },
)

watch(
  () => props.fallback,
  (value) => {
    if (hardFailed.value) return
    if (usedFallback.value) currentSrc.value = value
  },
)

function handleError(): void {
  if (!usedFallback.value && currentSrc.value !== props.fallback) {
    usedFallback.value = true
    currentSrc.value = props.fallback
    return
  }
  hardFailed.value = true
}
</script>

<template>
  <span class="smart-image" :class="{ 'is-hard-failed': hardFailed }">
    <img
      v-if="!hardFailed"
      :src="currentSrc"
      :alt="alt || '图片'"
      :style="{ objectFit: fit }"
      loading="lazy"
      decoding="async"
      @error="handleError"
    />
    <span v-else class="si-placeholder" role="img" :aria-label="alt || '图片暂不可用'">
      <el-icon><Picture /></el-icon>
    </span>
  </span>
</template>

<style scoped>
.smart-image {
  position: relative;
  display: block;
  width: 100%;
  height: 100%;
  overflow: hidden;
  background: #edf4f8;
}
.smart-image img {
  width: 100%;
  height: 100%;
  display: block;
}
.si-placeholder {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #93b3c6;
  font-size: 26px;
  background:
    radial-gradient(120px 80px at 80% 10%, rgba(45, 212, 191, 0.22), transparent 70%),
    linear-gradient(140deg, #0c3a55, #0e6a78);
}
</style>
