<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { resolveImageUrl } from '@/utils/image'

/** 本地占位图 / 后端相对图片路径加载；失败或为空时展示 CSS 渐变占位，不引用外网图片。 */
const props = withDefaults(
  defineProps<{
    src?: string | null
    alt?: string
    eager?: boolean
    fit?: 'cover' | 'contain'
  }>(),
  { src: '', alt: '', eager: false, fit: 'cover' },
)

const resolved = computed(() => resolveImageUrl(props.src))
const failed = ref(false)
const loaded = ref(false)

watch(resolved, () => {
  failed.value = false
  loaded.value = false
})

function onLoad(): void {
  loaded.value = true
}

function onError(): void {
  failed.value = true
  loaded.value = false
}
</script>

<template>
  <span
    class="safe-img"
    :class="{ 'is-failed': failed || !resolved, 'is-loaded': loaded, 'safe-img--contain': props.fit === 'contain' }"
  >
    <img
      v-if="resolved && !failed"
      :src="resolved"
      :alt="props.alt"
      :loading="props.eager ? 'eager' : 'lazy'"
      decoding="async"
      draggable="false"
      @load="onLoad"
      @error="onError"
    />
    <span v-else class="safe-img__fallback" role="img" :aria-label="props.alt || '图片占位'">
      <van-icon name="photo-o" />
    </span>
  </span>
</template>

<style scoped>
.safe-img {
  position: relative;
  display: block;
  overflow: hidden;
  width: 100%;
  height: 100%;
  background: linear-gradient(135deg, #d9efe9 0%, #f1f9f6 55%, #fdf3ea 100%);
}

.safe-img::after {
  content: '';
  position: absolute;
  inset: 0;
  background: linear-gradient(110deg, transparent 30%, rgba(255, 255, 255, 0.45) 48%, transparent 62%);
  background-size: 240% 100%;
  animation: wg-shimmer 1.7s ease-in-out infinite;
  pointer-events: none;
}

.safe-img.is-loaded::after,
.safe-img.is-failed::after {
  display: none;
}

.safe-img img {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: cover;
  opacity: 0;
  transition: opacity 0.35s ease;
  user-select: none;
}

.safe-img--contain img {
  object-fit: contain;
}

.safe-img.is-loaded img {
  opacity: 1;
}

.safe-img__fallback {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  color: rgba(14, 140, 130, 0.55);
  font-size: 30px;
  background:
    radial-gradient(circle at 22% 18%, rgba(255, 255, 255, 0.8), transparent 42%),
    linear-gradient(135deg, #d9efe9 0%, #eef8f5 55%, #ffeadb 100%);
}
</style>
