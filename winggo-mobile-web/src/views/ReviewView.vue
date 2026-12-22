<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showFailToast, showSuccessToast, showToast } from 'vant'
import { ApiError, getErrorMessage } from '@/api/http'
import { orderApi } from '@/api/orders'
import EmptyState from '@/components/EmptyState.vue'
import PageHeader from '@/components/PageHeader.vue'
import ReviewCard from '@/components/ReviewCard.vue'
import SafeImage from '@/components/SafeImage.vue'
import StarRating from '@/components/StarRating.vue'
import { useAuthStore } from '@/stores/auth'
import type { OrderDetailVO, ReviewVO } from '@/types/api'
import { formatShortDateTime } from '@/utils/format'
import { REVIEW_MAX_CONTENT, REVIEW_MAX_TAGS, REVIEW_TAG_PRESETS } from '@/utils/review'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const orderId = computed(() => Number(route.params.orderId))

const order = ref<OrderDetailVO | null>(null)
const loading = ref(true)
const error = ref('')
const submitting = ref(false)
const rating = ref(5)
const content = ref('')
const selectedTags = ref<string[]>([])
const submittedReview = ref<ReviewVO | null>(null)

let loadSeq = 0

const existingReview = computed<ReviewVO | null>(() => submittedReview.value ?? order.value?.review ?? null)
const isCompleted = computed(() => order.value?.status === 'COMPLETED')
const formMode = computed(() => Boolean(order.value && isCompleted.value && !existingReview.value))
const nickname = computed(() => auth.user?.nickname || auth.user?.username || '我')

async function loadOrder(): Promise<void> {
  const seq = ++loadSeq
  loading.value = true
  error.value = ''
  if (!Number.isInteger(orderId.value) || orderId.value <= 0) {
    order.value = null
    error.value = '订单编号无效'
    loading.value = false
    return
  }
  try {
    const result = await orderApi.get(orderId.value)
    if (seq !== loadSeq) return
    order.value = result
  } catch (err) {
    if (seq !== loadSeq) return
    order.value = null
    error.value = getErrorMessage(err, '订单加载失败，请稍后重试')
  } finally {
    if (seq === loadSeq) loading.value = false
  }
}

watch(
  orderId,
  () => {
    submittedReview.value = null
    rating.value = 5
    content.value = ''
    selectedTags.value = []
    void loadOrder()
  },
  { immediate: true },
)

function toggleTag(tag: string): void {
  const index = selectedTags.value.indexOf(tag)
  if (index >= 0) {
    selectedTags.value.splice(index, 1)
    return
  }
  if (selectedTags.value.length >= REVIEW_MAX_TAGS) {
    showToast(`最多选择 ${REVIEW_MAX_TAGS} 个快捷标签`)
    return
  }
  selectedTags.value.push(tag)
}

async function submitReview(): Promise<void> {
  if (submitting.value || !order.value) return
  if (!formMode.value) return
  if (!Number.isInteger(rating.value) || rating.value < 1 || rating.value > 5) {
    showToast('请先选择 1–5 星评分')
    return
  }
  if (content.value.length > REVIEW_MAX_CONTENT) {
    showToast(`文字评价最多 ${REVIEW_MAX_CONTENT} 字`)
    return
  }
  if (submitting.value) return

  submitting.value = true
  try {
    const review = await orderApi.review(order.value.id, {
      rating: rating.value,
      content: content.value.trim() || undefined,
      tags: selectedTags.value.length > 0 ? [...selectedTags.value] : undefined,
    })
    submittedReview.value = review
    order.value = { ...order.value, review, reviewed: true }
    showSuccessToast('评价已提交，感谢你的反馈')
    window.scrollTo({ top: 0, behavior: 'smooth' })
  } catch (err) {
    const message = getErrorMessage(err, '评价提交失败，请稍后重试')
    showFailToast(message)
    // 已评价（90000）/ 仅已完成可评价（90001）：拉取真实订单状态，避免重复提交
    if (err instanceof ApiError && (err.code === 90000 || err.code === 90001)) {
      try {
        const latest = await orderApi.get(order.value.id)
        order.value = latest
        if (latest.review) submittedReview.value = latest.review
      } catch {
        /* 保持当前表单与错误提示 */
      }
    }
  } finally {
    submitting.value = false
  }
}

function goOrderDetail(): void {
  void router.push(`/orders/${orderId.value}`)
}

function goHome(): void {
  void router.push('/home')
}
</script>

<template>
  <div class="review-page page" :class="{ 'page--bar': formMode }">
    <PageHeader title="评价订单" eyebrow="RATE YOUR FLIGHT" back :fallback="`/orders/${orderId}`">
      <template #subtitle>
        <p class="page-head__sub">每个订单仅可评价一次 · 1–5 星 + 文字 + 快捷标签</p>
      </template>
    </PageHeader>

    <!-- 加载骨架 -->
    <div v-if="loading" class="review-skeleton page-x" aria-hidden="true">
      <div class="sk review-skeleton__hero"></div>
      <div class="sk review-skeleton__card" style="height: 148px"></div>
      <div class="sk review-skeleton__card" style="height: 152px"></div>
      <div class="sk review-skeleton__card" style="height: 170px"></div>
    </div>

    <!-- 加载失败 -->
    <EmptyState
      v-else-if="error || !order"
      class="page-x"
      tone="error"
      icon="warning-o"
      title="无法加载该订单"
      :description="error || '订单不存在，或你没有评价它的权限。'"
    >
      <button type="button" class="wg-btn wg-btn--primary" @click="loadOrder">
        <van-icon name="replay" /> 重新加载
      </button>
      <button type="button" class="wg-btn wg-btn--ghost" @click="router.replace('/orders')">返回订单列表</button>
    </EmptyState>

    <!-- 已评价（本次提交成功 / 进入时已存在评价） -->
    <div v-else-if="existingReview" class="review-done page-x">
      <section class="done-hero">
        <span class="done-hero__badge"><van-icon :name="submittedReview ? 'passed' : 'star'" /></span>
        <p class="eyebrow">{{ submittedReview ? 'THANK YOU' : 'ALREADY REVIEWED' }}</p>
        <h2>{{ submittedReview ? '评价已提交，感谢你的反馈' : '该订单已评价' }}</h2>
        <p>
          {{
            submittedReview
              ? '你的真实感受已被记录，会帮助商家把下一趟低空外卖做得更好。'
              : '每个订单仅可评价一次。你可以在下方查看已提交的评价内容。'
          }}
        </p>
      </section>

      <ReviewCard :review="existingReview" title="我的评价" highlight />

      <div class="review-done__actions">
        <button type="button" class="wg-btn wg-btn--primary wg-btn--lg wg-btn--block" @click="goOrderDetail">
          <van-icon name="orders-o" /> 查看订单详情
        </button>
        <button type="button" class="wg-btn wg-btn--ghost wg-btn--lg wg-btn--block" @click="goHome">
          <van-icon name="wap-home-o" /> 返回首页
        </button>
      </div>
      <p class="review-foot">翼递 WingGo · 教学演示原型｜评价数据真实写入后端，不涉及真实交易</p>
    </div>

    <!-- 状态不允许评价 -->
    <template v-else-if="!isCompleted">
      <EmptyState
        class="page-x review-not-allowed"
        icon="star-o"
        title="暂不能评价"
        :description="`仅已完成订单可评价，当前订单状态为「${order.statusLabel}」。请先完成收货，订单变为已完成后再来评价。`"
      >
        <button type="button" class="wg-btn wg-btn--primary" @click="goOrderDetail">查看订单详情</button>
        <button type="button" class="wg-btn wg-btn--ghost" @click="router.replace('/orders')">返回订单列表</button>
      </EmptyState>
    </template>

    <!-- 评价表单 -->
    <form v-else class="review-form page-x" novalidate @submit.prevent="submitReview">
      <!-- 订单摘要 -->
      <section class="review-order wg-card" aria-label="评价的订单">
        <div class="review-order__top">
          <span class="review-order__icon"><van-icon name="shop-o" /></span>
          <div class="review-order__titles">
            <p class="eyebrow">YOUR ORDER</p>
            <h2 class="ellipsis">{{ order.merchantName }}</h2>
            <p class="num">{{ order.orderNo }} · {{ formatShortDateTime(order.createdAt) }} 下单</p>
          </div>
        </div>
        <div class="review-order__items">
          <div v-for="item in order.items.slice(0, 4)" :key="item.id" class="review-order__thumb">
            <SafeImage :src="item.dishImage" :alt="item.dishName" />
          </div>
          <span v-if="order.items.length > 4" class="review-order__more num">+{{ order.items.length - 4 }}</span>
          <p class="review-order__summary clamp-2">{{ order.itemSummary }}</p>
        </div>
      </section>

      <!-- 星级 -->
      <section class="review-card wg-card review-stars" aria-label="总体评分">
        <p class="eyebrow">OVERALL RATING</p>
        <h3>这次低空外卖体验如何？</h3>
        <StarRating v-model="rating" size="lg" show-label />
        <p class="review-stars__hint">点击星星评分 · 1 星非常不满意，5 星非常满意</p>
      </section>

      <!-- 快捷标签 -->
      <section class="review-card wg-card" aria-label="快捷标签">
        <header class="review-card__head">
          <div>
            <p class="eyebrow">QUICK TAGS</p>
            <h3>说说哪里让你满意</h3>
          </div>
          <span class="review-card__count num">已选 {{ selectedTags.length }}/{{ REVIEW_MAX_TAGS }}</span>
        </header>
        <div class="review-tags" role="group" aria-label="快捷标签（可多选）">
          <button
            v-for="tag in REVIEW_TAG_PRESETS"
            :key="tag"
            type="button"
            class="review-tag"
            :class="{ 'is-active': selectedTags.includes(tag) }"
            :aria-pressed="selectedTags.includes(tag)"
            @click="toggleTag(tag)"
          >
            <van-icon v-if="selectedTags.includes(tag)" name="success" />
            {{ tag }}
          </button>
        </div>
        <p class="review-card__tip">选填，最多选择 {{ REVIEW_MAX_TAGS }} 个标签，可再次点击取消。</p>
      </section>

      <!-- 文字评价 -->
      <section class="review-card wg-card" aria-label="文字评价">
        <header class="review-card__head">
          <div>
            <p class="eyebrow">YOUR WORDS</p>
            <h3>写下你的真实感受</h3>
          </div>
          <span class="review-card__count num">{{ content.length }}/{{ REVIEW_MAX_CONTENT }}</span>
        </header>
        <div class="review-textarea">
          <textarea
            v-model="content"
            rows="5"
            :maxlength="REVIEW_MAX_CONTENT"
            placeholder="餐品口味、分量、包装、无人机配送体验……选填，最多 500 字"
            aria-label="文字评价（选填）"
          ></textarea>
        </div>
        <p class="review-card__tip">
          评价将展示商家名称、你的昵称「{{ nickname }}」与提交时间；提交后不可修改，请勿填写手机号等敏感信息。
        </p>
      </section>

      <button type="button" class="wg-btn wg-btn--text review-skip" @click="goOrderDetail">
        暂不评价，返回订单详情
      </button>
      <p class="review-foot">翼递 WingGo · 教学演示原型｜评价数据真实写入后端，不涉及真实交易</p>
    </form>

    <!-- 吸底提交 -->
    <div v-if="formMode" class="review-bar">
      <div class="review-bar__meta">
        <StarRating :model-value="rating" readonly size="sm" />
        <span class="review-bar__label">已选 {{ selectedTags.length }} 个标签</span>
      </div>
      <button
        type="button"
        class="wg-btn wg-btn--primary review-bar__cta"
        :disabled="submitting"
        :aria-busy="submitting"
        @click="submitReview"
      >
        <van-loading v-if="submitting" size="16" color="currentColor" />
        <span>{{ submitting ? '提交中…' : '提交评价' }}</span>
      </button>
    </div>
  </div>
</template>

<style scoped>
.review-page {
  background:
    radial-gradient(90% 24% at 50% 0%, rgba(255, 140, 80, 0.09), transparent 72%),
    var(--wg-bg);
}

/* -------- 骨架 -------- */
.review-skeleton {
  display: flex;
  flex-direction: column;
  gap: 11px;
  padding-top: 4px;
}

.review-skeleton__hero {
  height: 116px;
  border-radius: 22px;
}

.review-skeleton__card {
  border-radius: 22px;
}

/* -------- 表单 -------- */
.review-form {
  display: flex;
  flex-direction: column;
  gap: 11px;
  padding-top: 4px;
}

.review-order {
  padding: 13px;
  border-radius: 22px;
  background: linear-gradient(150deg, #fffaf5 0%, #ffffff 55%);
}

.review-order__top {
  display: flex;
  align-items: center;
  gap: 9px;
}

.review-order__icon {
  display: inline-flex;
  flex: 0 0 40px;
  align-items: center;
  justify-content: center;
  width: 40px;
  height: 40px;
  border-radius: 13px;
  background: var(--wg-accent-soft);
  color: var(--wg-accent-strong);
  font-size: 18px;
}

.review-order__titles {
  flex: 1;
  min-width: 0;
}

.review-order__titles h2 {
  margin-top: 1px;
  color: var(--wg-ink);
  font-size: 14px;
  font-weight: 750;
  line-height: 1.4;
}

.review-order__titles p:last-child {
  margin-top: 2px;
  color: var(--wg-faint);
  font-size: 9.5px;
  line-height: 1.4;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.review-order__items {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 10px;
  padding-top: 10px;
  border-top: 1px dashed var(--wg-line);
}

.review-order__thumb {
  flex: 0 0 38px;
  width: 38px;
  height: 38px;
  overflow: hidden;
  border-radius: 11px;
  background: var(--wg-primary-mist);
}

.review-order__more {
  display: inline-flex;
  flex: 0 0 30px;
  align-items: center;
  justify-content: center;
  height: 38px;
  color: var(--wg-muted);
  font-size: 10px;
}

.review-order__summary {
  flex: 1;
  min-width: 0;
  color: var(--wg-muted);
  font-size: 10.5px;
  line-height: 1.5;
}

.review-card {
  padding: 15px;
  border-radius: 22px;
}

.review-card__head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 11px;
}

.review-card h3 {
  margin-top: 2px;
  color: var(--wg-ink);
  font-size: 15.5px;
  font-weight: 800;
  letter-spacing: -0.01em;
  line-height: 1.35;
}

.review-card__count {
  flex: 0 0 auto;
  padding-bottom: 2px;
  color: var(--wg-faint);
  font-size: 10px;
}

.review-stars {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding-top: 18px;
  padding-bottom: 15px;
  text-align: center;
  background:
    radial-gradient(80% 90% at 50% 0%, rgba(245, 179, 49, 0.12), transparent 70%),
    #ffffff;
}

.review-stars h3 {
  margin-top: 4px;
  margin-bottom: 6px;
  font-size: 17px;
}

.review-stars__hint {
  margin-top: 9px;
  color: var(--wg-faint);
  font-size: 10px;
  line-height: 1.5;
}

.review-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 7px;
}

.review-tag {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  min-height: 44px;
  padding: 0 13px;
  border: 1px solid var(--wg-line);
  border-radius: 999px;
  background: #f7faf9;
  color: var(--wg-text);
  font-size: 12.5px;
  font-weight: 550;
  line-height: 1;
  white-space: nowrap;
  transition:
    border-color 0.18s ease,
    background-color 0.18s ease,
    color 0.18s ease,
    transform 0.15s ease;
}

.review-tag:active {
  transform: scale(0.95);
}

.review-tag .van-icon {
  font-size: 11px;
}

.review-tag.is-active {
  border-color: var(--wg-accent);
  background: var(--wg-accent-soft);
  color: var(--wg-accent-strong);
  font-weight: 700;
}

.review-card__tip {
  margin-top: 9px;
  color: var(--wg-faint);
  font-size: 10px;
  line-height: 1.6;
}

.review-textarea {
  padding: 2px 12px;
  border: 1.5px solid var(--wg-line);
  border-radius: 15px;
  background: #f7faf9;
  transition:
    border-color 0.2s ease,
    background-color 0.2s ease,
    box-shadow 0.2s ease;
}

.review-textarea:focus-within {
  border-color: var(--wg-primary);
  background: #ffffff;
  box-shadow: 0 0 0 4px rgba(14, 140, 130, 0.1);
}

.review-textarea textarea {
  display: block;
  width: 100%;
  padding: 11px 0;
  border: 0;
  outline: 0;
  background: transparent;
  color: var(--wg-ink);
  font-size: 15px;
  line-height: 1.65;
}

.review-textarea textarea::placeholder {
  color: var(--wg-faint);
  font-size: 12.5px;
}

.review-skip {
  align-self: center;
  margin-top: -2px;
  color: var(--wg-muted);
  font-size: 12px;
  font-weight: 600;
}

.review-foot {
  padding: 0 2px 8px;
  color: var(--wg-faint);
  font-size: 10px;
  line-height: 1.6;
  text-align: center;
}

/* -------- 已评价 -------- */
.review-done {
  display: flex;
  flex-direction: column;
  gap: 11px;
  padding-top: 4px;
}

.done-hero {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 22px 18px 20px;
  border: 1px solid rgba(29, 154, 108, 0.16);
  border-radius: 24px;
  background:
    radial-gradient(80% 90% at 50% 0%, rgba(29, 154, 108, 0.14), transparent 70%),
    linear-gradient(160deg, #fbfffd 0%, #ffffff 70%);
  text-align: center;
}

.done-hero__badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 58px;
  height: 58px;
  margin-bottom: 11px;
  border-radius: 20px;
  background: linear-gradient(145deg, #1eae8c 0%, #0e8269 100%);
  color: #ffffff;
  font-size: 27px;
  box-shadow: 0 16px 28px -14px rgba(14, 130, 105, 0.6);
}

.done-hero h2 {
  margin-top: 4px;
  color: var(--wg-ink);
  font-size: 19px;
  font-weight: 800;
  letter-spacing: -0.01em;
  line-height: 1.35;
}

.done-hero p:last-child {
  max-width: 280px;
  margin-top: 6px;
  color: var(--wg-muted);
  font-size: 12px;
  line-height: 1.65;
}

.review-done__actions {
  display: flex;
  flex-direction: column;
  gap: 9px;
  margin-top: 3px;
}

.review-done__actions .wg-btn {
  min-height: 50px;
  font-size: 14.5px;
}

.review-not-allowed {
  padding-top: 44px;
}

/* -------- 吸底提交 -------- */
.review-bar {
  position: fixed;
  bottom: 0;
  left: 50%;
  z-index: 80;
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  max-width: var(--wg-app-max);
  padding: 10px 14px calc(10px + env(safe-area-inset-bottom));
  border-top: 1px solid rgba(16, 73, 67, 0.08);
  background: rgba(255, 255, 255, 0.96);
  box-shadow: 0 -14px 30px -24px rgba(5, 54, 50, 0.4);
  -webkit-backdrop-filter: blur(16px);
  backdrop-filter: blur(16px);
  transform: translateX(-50%);
}

.review-bar__meta {
  display: flex;
  flex: 1;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
}

.review-bar__label {
  color: var(--wg-muted);
  font-size: 9.5px;
  line-height: 1.3;
}

.review-bar__cta {
  flex: 0 0 auto;
  min-width: 140px;
  min-height: 50px;
  padding: 0 22px;
  border-radius: 16px;
  font-size: 15px;
}
</style>
