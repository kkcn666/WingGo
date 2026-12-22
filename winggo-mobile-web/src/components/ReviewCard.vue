<script setup lang="ts">
import type { ReviewVO } from '@/types/api'
import { formatDateTime } from '@/utils/format'
import { ratingLabel } from '@/utils/review'
import StarRating from './StarRating.vue'

/** 已评价展示卡（订单详情 / 评价页共用）。 */
const props = withDefaults(
  defineProps<{
    review: ReviewVO
    title?: string
    highlight?: boolean
  }>(),
  { title: '我的评价', highlight: false },
)
</script>

<template>
  <section class="review-card wg-card" :class="{ 'review-card--highlight': props.highlight }" aria-label="我的评价">
    <header class="review-card__head">
      <div>
        <p class="eyebrow">MY REVIEW</p>
        <h3>{{ props.title }}</h3>
      </div>
      <span class="review-card__done"><van-icon name="passed" /> 已评价</span>
    </header>

    <div class="review-card__rating">
      <StarRating :model-value="props.review.rating" readonly size="md" />
      <strong class="num">{{ props.review.rating }}.0</strong>
      <span class="review-card__word">{{ ratingLabel(props.review.rating) }}</span>
    </div>

    <div v-if="props.review.tags?.length" class="review-card__tags">
      <span v-for="tag in props.review.tags" :key="tag" class="review-card__tag">{{ tag }}</span>
    </div>

    <p v-if="props.review.content" class="review-card__content">{{ props.review.content }}</p>
    <p v-else class="review-card__content review-card__content--empty">未填写文字评价，只留下了星级评分。</p>

    <footer class="review-card__foot">
      <span class="ellipsis">来自「{{ props.review.merchantName }}」的订单</span>
      <time class="num">{{ formatDateTime(props.review.createdAt) }}</time>
    </footer>
  </section>
</template>

<style scoped>
.review-card {
  padding: 16px;
  border-radius: 22px;
}

.review-card--highlight {
  border-color: rgba(255, 122, 61, 0.24);
  background: linear-gradient(180deg, #fffaf5 0%, #ffffff 46%);
}

.review-card__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}

.review-card__head h3 {
  margin-top: 2px;
  color: var(--wg-ink);
  font-size: 17px;
  font-weight: 800;
  letter-spacing: -0.01em;
  line-height: 1.3;
}

.review-card__done {
  display: inline-flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 4px;
  height: 26px;
  padding: 0 9px;
  border-radius: 999px;
  background: var(--wg-success-soft);
  color: #167855;
  font-size: 11px;
  font-weight: 700;
}

.review-card__rating {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 12px;
}

.review-card__rating strong {
  color: var(--wg-accent-strong);
  font-size: 19px;
  font-weight: 800;
  line-height: 1;
}

.review-card__word {
  color: var(--wg-muted);
  font-size: 12px;
}

.review-card__tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 11px;
}

.review-card__tag {
  display: inline-flex;
  align-items: center;
  height: 27px;
  padding: 0 10px;
  border-radius: 999px;
  background: var(--wg-primary-mist);
  color: var(--wg-primary-strong);
  font-size: 11px;
  font-weight: 600;
  line-height: 1;
}

.review-card__content {
  margin-top: 11px;
  padding: 11px 12px;
  border-radius: 13px;
  background: #f7faf9;
  color: var(--wg-text);
  font-size: 13px;
  line-height: 1.7;
  white-space: pre-wrap;
  word-break: break-word;
}

.review-card__content--empty {
  color: var(--wg-muted);
}

.review-card__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-top: 11px;
  color: var(--wg-faint);
  font-size: 10.5px;
  line-height: 1.4;
}

.review-card__foot time {
  flex: 0 0 auto;
}
</style>
