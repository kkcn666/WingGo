<script setup lang="ts">
import type { DishVO } from '@/types/api'
import { formatSales, formatWeight } from '@/utils/format'
import PriceText from './PriceText.vue'
import SafeImage from './SafeImage.vue'

/** 菜品卡片（单列）：图、名、描述、重量、销量、价格与快捷加购。整卡可点进详情。 */
const props = withDefaults(
  defineProps<{
    dish: DishVO
    showMerchant?: boolean
    eager?: boolean
  }>(),
  { showMerchant: false, eager: false },
)

defineEmits<{ add: [dish: DishVO] }>()
</script>

<template>
  <article class="dish-card">
    <router-link :to="`/dish/${props.dish.id}`" class="dish-card__link" :aria-label="`查看${props.dish.name}详情`">
      <span class="sr-only">查看{{ props.dish.name }}详情</span>
    </router-link>

    <div class="dish-card__media">
      <SafeImage :src="props.dish.imageUrl" :alt="props.dish.name" :eager="props.eager" />
      <span v-if="props.dish.categoryName" class="dish-card__category">{{ props.dish.categoryName }}</span>
    </div>

    <div class="dish-card__body">
      <div class="dish-card__head">
        <h3 class="dish-card__name">{{ props.dish.name }}</h3>
        <span class="dish-card__weight num">{{ formatWeight(props.dish.weightGrams) }}</span>
      </div>

      <p class="dish-card__desc clamp-2">{{ props.dish.description || '新鲜现做，等待你来品尝。' }}</p>

      <div class="dish-card__meta">
        <span v-if="props.showMerchant" class="dish-card__merchant">
          <van-icon name="shop-o" />{{ props.dish.merchantName }}
        </span>
        <span class="dish-card__sales">已售 {{ formatSales(props.dish.salesCount) }}</span>
      </div>

      <div class="dish-card__foot">
        <PriceText :value="props.dish.price" size="md" />
        <button
          type="button"
          class="dish-card__add"
          :aria-label="`将${props.dish.name}加入购物车`"
          @click="$emit('add', props.dish)"
        >
          <van-icon name="plus" />
        </button>
      </div>
    </div>
  </article>
</template>

<style scoped>
.dish-card {
  position: relative;
  display: flex;
  gap: 11px;
  padding: 12px;
  border: 1px solid var(--wg-line);
  border-radius: 18px;
  background: #ffffff;
  box-shadow: var(--wg-shadow-card);
  transition:
    box-shadow 0.22s ease,
    border-color 0.22s ease;
}

.dish-card:active {
  border-color: rgba(14, 140, 130, 0.22);
}

.dish-card__link {
  position: absolute;
  inset: 0;
  z-index: 1;
  border-radius: 18px;
}

.dish-card__link:focus-visible {
  outline: 2px solid var(--wg-primary);
  outline-offset: 2px;
}

.dish-card__media {
  position: relative;
  flex: 0 0 clamp(78px, 26vw, 110px);
  align-self: center;
  aspect-ratio: 1;
  border-radius: 16px;
  overflow: hidden;
  background: var(--wg-primary-mist);
}

.dish-card__category {
  position: absolute;
  bottom: 7px;
  left: 7px;
  z-index: 1;
  max-width: calc(100% - 14px);
  padding: 2px 7px;
  border-radius: 999px;
  background: rgba(11, 41, 38, 0.62);
  color: #ffffff;
  font-size: 11px;
  font-weight: 600;
  line-height: 1.5;
  letter-spacing: 0.02em;
  -webkit-backdrop-filter: blur(6px);
  backdrop-filter: blur(6px);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.dish-card__body {
  display: flex;
  flex: 1;
  flex-direction: column;
  min-width: 0;
  padding: 1px 0 0;
}

.dish-card__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 8px;
}

.dish-card__name {
  flex: 1;
  min-width: 0;
  color: var(--wg-ink);
  font-size: 16px;
  font-weight: 680;
  letter-spacing: -0.005em;
  line-height: 1.35;
  overflow: hidden;
  text-overflow: ellipsis;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
}

.dish-card__weight {
  flex: 0 0 auto;
  margin-top: 2px;
  padding: 1px 7px;
  border-radius: 999px;
  background: var(--wg-primary-mist);
  color: var(--wg-primary-strong);
  font-size: 12px;
  font-weight: 600;
  line-height: 1.55;
}

.dish-card__desc {
  margin-top: 4px;
  color: var(--wg-muted);
  font-size: 13px;
  line-height: 1.55;
}

.dish-card__meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 8px;
  margin-top: 6px;
  color: var(--wg-muted);
  font-size: 12px;
  line-height: 1.4;
}

.dish-card__merchant {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.dish-card__merchant .van-icon {
  font-size: 11px;
  color: var(--wg-primary);
}

.dish-card__sales {
  color: var(--wg-faint);
  white-space: nowrap;
}

.dish-card__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-top: auto;
  padding-top: 4px;
}

.dish-card__add {
  position: relative;
  z-index: 2;
  display: inline-flex;
  flex: 0 0 44px;
  align-items: center;
  justify-content: center;
  width: 44px;
  height: 44px;
  margin: 0;
  border-radius: 15px;
  background: linear-gradient(140deg, #ff8f50 0%, #f06a27 100%);
  color: #ffffff;
  font-size: 17px;
  box-shadow: 0 10px 18px -9px rgba(240, 106, 39, 0.72);
  transition:
    transform 0.16s ease,
    box-shadow 0.2s ease;
}

.dish-card__add:active {
  transform: scale(0.9);
  box-shadow: 0 5px 10px -6px rgba(240, 106, 39, 0.7);
}
</style>
