<script setup lang="ts">
import { useRouter } from 'vue-router'
import { useBack } from '@/composables/useBack'

const props = withDefaults(
  defineProps<{
    title: string
    eyebrow?: string
    back?: boolean
    fallback?: string
    /** 指定时返回按钮固定跳转该路径（如「下单成功」进入详情后返回订单列表）。 */
    backTo?: string
  }>(),
  { eyebrow: '', back: false, fallback: '/home', backTo: '' },
)

const router = useRouter()
const goBack = useBack(props.fallback)

function onBack(): void {
  if (props.backTo) {
    void router.replace(props.backTo)
    return
  }
  goBack()
}
</script>

<template>
  <header class="page-head page-x" :class="{ 'page-head--back': props.back }">
    <button v-if="props.back" type="button" class="icon-btn icon-btn--surface page-head__back" aria-label="返回" @click="onBack">
      <van-icon name="arrow-left" />
    </button>
    <div class="page-head__titles">
      <p v-if="props.eyebrow" class="eyebrow page-head__eyebrow">{{ props.eyebrow }}</p>
      <h1 class="page-head__title">{{ props.title }}</h1>
      <slot name="subtitle" />
    </div>
    <div class="page-head__right">
      <slot name="right" />
    </div>
  </header>
</template>

<style scoped>
.page-head {
  display: flex;
  align-items: center;
  gap: 10px;
  padding-top: 16px;
  padding-bottom: 10px;
}

.page-head__back {
  flex: 0 0 44px;
  margin-left: -4px;
}

.page-head__titles {
  flex: 1;
  min-width: 0;
}

.page-head__eyebrow {
  margin-bottom: 3px;
}

.page-head__title {
  color: var(--wg-ink);
  font-size: 26px;
  font-weight: 800;
  letter-spacing: -0.02em;
  line-height: 1.2;
}

.page-head--back .page-head__title {
  font-size: 20px;
  letter-spacing: -0.01em;
}

.page-head__right {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 4px;
  min-width: 0;
}

.page-head :deep(.page-head__sub) {
  margin-top: 4px;
  color: var(--wg-muted);
  font-size: 12px;
  line-height: 1.45;
}
</style>
