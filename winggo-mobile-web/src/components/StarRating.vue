<script setup lang="ts">
import { computed } from 'vue'
import { RATING_LABELS, RATING_STARS, ratingLabel } from '@/utils/review'

/** 星级评分：readonly 用于展示；可编辑时每颗星按钮 ≥44px，键盘可聚焦。 */
const props = withDefaults(
  defineProps<{
    modelValue: number
    readonly?: boolean
    size?: 'sm' | 'md' | 'lg'
    showLabel?: boolean
  }>(),
  { readonly: false, size: 'md', showLabel: false },
)

const emit = defineEmits<{ 'update:modelValue': [value: number] }>()

const rounded = computed(() => Math.min(5, Math.max(0, Math.round(Number(props.modelValue) || 0))))
const text = computed(() => ratingLabel(rounded.value))

function select(value: number): void {
  if (props.readonly) return
  emit('update:modelValue', value)
}
</script>

<template>
  <div v-if="props.readonly" class="stars stars--readonly" :class="`stars--${props.size}`" role="img" :aria-label="`评分 ${rounded} 星，${text || '未评分'}`">
    <van-icon v-for="star in RATING_STARS" :key="star" :name="star <= rounded ? 'star' : 'star-o'" />
  </div>
  <div v-else class="stars-wrap" :class="`stars--${props.size}`">
    <div class="stars" role="radiogroup" aria-label="评分（1–5 星）">
      <button
        v-for="star in RATING_STARS"
        :key="star"
        type="button"
        class="stars__btn"
        :class="{ 'is-active': star <= rounded }"
        role="radio"
        :aria-checked="rounded === star"
        :aria-label="`${star} 星 ${RATING_LABELS[star]}`"
        @click="select(star)"
      >
        <van-icon :name="star <= rounded ? 'star' : 'star-o'" />
      </button>
    </div>
    <span v-if="props.showLabel" class="stars__label" aria-live="polite">{{ text || '点击星星评分' }}</span>
  </div>
</template>

<style scoped>
.stars {
  display: inline-flex;
  align-items: center;
  gap: 2px;
}

.stars--readonly {
  color: #f5b331;
  line-height: 1;
}

.stars--readonly .van-icon {
  font-size: 15px;
}

.stars--readonly.stars--md .van-icon {
  font-size: 18px;
}

.stars--readonly.stars--lg .van-icon {
  font-size: 22px;
}

.stars-wrap {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
}

.stars-wrap .stars {
  gap: 2px;
}

.stars__btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 46px;
  height: 46px;
  border-radius: 15px;
  color: #d8e3e1;
  font-size: 33px;
  line-height: 1;
  transition:
    transform 0.16s ease,
    color 0.2s ease;
}

.stars__btn:active {
  transform: scale(0.86);
}

.stars__btn.is-active {
  color: #f5b331;
  filter: drop-shadow(0 5px 8px rgba(245, 179, 49, 0.25));
}

.stars__label {
  color: var(--wg-accent-strong);
  font-size: 13px;
  font-weight: 700;
  line-height: 1.4;
}

.stars-wrap.stars--sm .stars__btn {
  width: 40px;
  height: 40px;
  font-size: 26px;
}

.stars-wrap.stars--md .stars__btn {
  width: 46px;
  height: 46px;
  font-size: 33px;
}
</style>
