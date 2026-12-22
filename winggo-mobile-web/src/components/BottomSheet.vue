<script setup lang="ts">
import { computed } from 'vue'

/** 底部弹层骨架：固定标题 + 可滚动内容 + 吸底操作区（带安全区）。 */
const props = withDefaults(
  defineProps<{
    show: boolean
    title?: string
    subtitle?: string
    closable?: boolean
    closeOnClickOverlay?: boolean
  }>(),
  { title: '', subtitle: '', closable: true, closeOnClickOverlay: true },
)

const emit = defineEmits<{ 'update:show': [value: boolean] }>()

const visible = computed({
  get: () => props.show,
  set: (value: boolean) => emit('update:show', value),
})

function close(): void {
  visible.value = false
}
</script>

<template>
  <van-popup
    v-model:show="visible"
    position="bottom"
    round
    teleport="body"
    :close-on-click-overlay="props.closeOnClickOverlay"
    :style="{ maxHeight: '92dvh' }"
  >
    <div class="sheet" role="dialog" aria-modal="true" :aria-label="props.title || '弹出面板'">
      <header class="sheet__head">
        <div class="sheet__titles">
          <h2 class="sheet__title">{{ props.title }}</h2>
          <p v-if="props.subtitle" class="sheet__subtitle">{{ props.subtitle }}</p>
        </div>
        <button v-if="props.closable" type="button" class="icon-btn sheet__close" aria-label="关闭" @click="close">
          <van-icon name="cross" />
        </button>
      </header>
      <div class="sheet__body">
        <slot />
      </div>
      <footer v-if="$slots.footer" class="sheet__foot">
        <slot name="footer" />
      </footer>
    </div>
  </van-popup>
</template>

<style scoped>
.sheet {
  display: flex;
  flex-direction: column;
  max-height: 92dvh;
  border-radius: 26px 26px 0 0;
  background: #ffffff;
  overflow: hidden;
}

.sheet__head {
  display: flex;
  flex: 0 0 auto;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  padding: 20px 18px 10px 20px;
}

.sheet__titles {
  flex: 1;
  min-width: 0;
}

.sheet__title {
  color: var(--wg-ink);
  font-size: 19px;
  font-weight: 800;
  letter-spacing: -0.01em;
  line-height: 1.3;
}

.sheet__subtitle {
  margin-top: 4px;
  color: var(--wg-muted);
  font-size: 12px;
  line-height: 1.5;
}

.sheet__close {
  flex: 0 0 40px;
  width: 40px;
  height: 40px;
  margin-top: -4px;
  border-radius: 13px;
  background: #f1f6f5;
  color: var(--wg-text);
  font-size: 16px;
}

.sheet__body {
  flex: 1 1 auto;
  min-height: 0;
  padding: 6px 18px 16px;
  overflow-y: auto;
  overscroll-behavior: contain;
  -webkit-overflow-scrolling: touch;
}

.sheet__foot {
  display: flex;
  flex: 0 0 auto;
  gap: 10px;
  padding: 10px 18px calc(12px + env(safe-area-inset-bottom));
  border-top: 1px solid var(--wg-line);
  background: #ffffff;
}

.sheet__foot :deep(.wg-btn) {
  flex: 1;
}

@media (max-height: 640px) {
  .sheet__head {
    padding-top: 16px;
  }
}
</style>
