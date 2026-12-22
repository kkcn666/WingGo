<script setup lang="ts">
import { computed } from 'vue'
import type { OrderSummaryVO } from '@/types/api'
import { formatShortDateTime } from '@/utils/format'
import { isActiveOrderStatus } from '@/utils/orderStatus'
import OrderStatusTag from './OrderStatusTag.vue'
import PriceText from './PriceText.vue'
import SafeImage from './SafeImage.vue'

/** 订单列表卡片：商家、状态、菜品摘要、金额、时间与快捷动作（追踪 / 去评价）。 */
const props = defineProps<{ order: OrderSummaryVO }>()

const isActive = computed(() => isActiveOrderStatus(props.order.status))
const canReview = computed(() => props.order.status === 'COMPLETED' && !props.order.reviewed)
const awaitingReceipt = computed(() => props.order.status === 'DELIVERED')
</script>

<template>
  <article class="order-card wg-card">
    <header class="order-card__head">
      <div class="order-card__shop">
        <span class="order-card__shop-icon"><van-icon name="shop-o" /></span>
        <span class="order-card__shop-name ellipsis">{{ props.order.merchantName }}</span>
      </div>
      <OrderStatusTag :status="props.order.status" :label="props.order.statusLabel" size="sm" />
    </header>

    <router-link :to="`/orders/${props.order.id}`" class="order-card__main" :aria-label="`查看订单 ${props.order.orderNo} 详情`">
      <div class="order-card__cover">
        <SafeImage :src="props.order.coverImage" :alt="props.order.itemSummary" />
      </div>
      <div class="order-card__info">
        <p class="order-card__summary clamp-2">{{ props.order.itemSummary }}</p>
        <p class="order-card__no num"><span class="sr-only">订单号</span>{{ props.order.orderNo }}</p>
        <p class="order-card__time">
          {{ formatShortDateTime(props.order.createdAt) }} 下单
          <template v-if="props.order.droneCode">
            <span class="order-card__dot">·</span>无人机 {{ props.order.droneCode }}
          </template>
        </p>
      </div>
      <div class="order-card__amount">
        <PriceText :value="props.order.totalAmount" size="md" />
        <span class="order-card__amount-label">合计</span>
      </div>
    </router-link>

    <footer class="order-card__foot">
      <div class="order-card__meta">
        <span v-if="props.order.reviewed" class="order-card__reviewed"><van-icon name="passed" /> 已评价</span>
        <span v-else-if="awaitingReceipt" class="order-card__hint"><i class="live-dot"></i> 待确认收货</span>
        <span v-else-if="isActive" class="order-card__hint order-card__hint--muted">配送进度可实时查看</span>
        <span v-else class="order-card__hint order-card__hint--muted">订单已结束</span>
      </div>
      <div class="order-card__actions">
        <router-link
          v-if="canReview"
          :to="`/review/${props.order.id}`"
          class="wg-btn wg-btn--accent wg-btn--sm"
        >
          去评价
        </router-link>
        <router-link :to="`/orders/${props.order.id}`" class="wg-btn wg-btn--soft wg-btn--sm">
          {{ isActive ? '查看追踪' : '查看详情' }}
          <van-icon name="arrow" />
        </router-link>
      </div>
    </footer>
  </article>
</template>

<style scoped>
.order-card {
  display: block;
  padding: 13px 14px 10px;
  border-radius: 22px;
  transition:
    transform 0.18s ease,
    box-shadow 0.22s ease;
}

.order-card__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}

.order-card__shop {
  display: flex;
  align-items: center;
  gap: 7px;
  min-width: 0;
}

.order-card__shop-icon {
  display: inline-flex;
  flex: 0 0 24px;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  border-radius: 8px;
  background: var(--wg-primary-soft);
  color: var(--wg-primary-strong);
  font-size: 14px;
}

.order-card__shop-name {
  color: var(--wg-ink);
  font-size: 14px;
  font-weight: 700;
  line-height: 1.3;
}

.order-card__main {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 10px;
  padding: 10px;
  border-radius: 16px;
  background: #f7faf9;
  border: 1px solid rgba(16, 73, 67, 0.05);
}

.order-card__main:active {
  background: #f0f7f5;
}

.order-card__cover {
  flex: 0 0 64px;
  width: 64px;
  height: 64px;
  border-radius: 14px;
  overflow: hidden;
  background: var(--wg-primary-mist);
}

.order-card__info {
  flex: 1;
  min-width: 0;
}

.order-card__summary {
  color: var(--wg-ink);
  font-size: 14px;
  font-weight: 650;
  line-height: 1.45;
}

.order-card__no {
  margin-top: 4px;
  color: var(--wg-muted);
  font-size: 12px;
  font-weight: 500;
  letter-spacing: 0.01em;
  line-height: 1.4;
  overflow-wrap: anywhere;
}

.order-card__time {
  margin-top: 2px;
  color: var(--wg-faint);
  font-size: 12px;
  line-height: 1.4;
}

.order-card__dot {
  margin: 0 2px;
}

.order-card__amount {
  display: flex;
  flex: 0 0 auto;
  flex-direction: column;
  align-items: flex-end;
  gap: 5px;
}

.order-card__amount-label {
  color: var(--wg-faint);
  font-size: 12px;
  line-height: 1;
}

.order-card__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-top: 10px;
}

.order-card__meta {
  min-width: 0;
  color: var(--wg-muted);
  font-size: 12px;
  line-height: 1.4;
}

.order-card__reviewed {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  color: var(--wg-success);
  font-weight: 600;
}

.order-card__hint {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: var(--wg-accent-strong);
  font-weight: 600;
}

.order-card__hint--muted {
  color: var(--wg-faint);
  font-weight: 500;
}

.order-card__actions {
  display: flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 6px;
}

.order-card__actions .wg-btn {
  min-height: 44px;
  padding: 0 12px;
  border-radius: 14px;
  font-size: 13px;
}

.order-card__actions .van-icon {
  font-size: 12px;
}
@media (max-width: 359px) {
  .order-card__main {
    display: grid;
    grid-template-columns: 56px minmax(0, 1fr);
  }
  .order-card__cover {
    width: 56px;
    height: 56px;
  }
  .order-card__amount {
    grid-column: 1 / -1;
    flex-direction: row-reverse;
    align-items: center;
  }
}
</style>
