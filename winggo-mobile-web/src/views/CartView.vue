<script setup lang="ts">
import { useRouter } from 'vue-router'
import { showConfirmDialog, showSuccessToast, showToast } from 'vant'
import CheckBox from '@/components/CheckBox.vue'
import DroneGlyph from '@/components/DroneGlyph.vue'
import EmptyState from '@/components/EmptyState.vue'
import PageHeader from '@/components/PageHeader.vue'
import PriceText from '@/components/PriceText.vue'
import QuantityStepper from '@/components/QuantityStepper.vue'
import SafeImage from '@/components/SafeImage.vue'
import { useCartStore } from '@/stores/cart'
import type { CartItem } from '@/stores/cart'
import { formatWeight } from '@/utils/format'

const router = useRouter()
const cart = useCartStore()

async function clearCart(): Promise<void> {
  if (cart.isEmpty) return
  try {
    await showConfirmDialog({
      title: '清空购物车？',
      message: '将移除购物车内的全部餐品，此操作不可撤销。',
      confirmButtonText: '清空',
      cancelButtonText: '再想想',
      confirmButtonColor: '#E25745',
    })
  } catch {
    return
  }
  cart.clear()
  showSuccessToast('购物车已清空')
}

function removeItem(item: CartItem): void {
  cart.removeItem(item.dishId)
  showToast(`已移除「${item.name}」`)
}

function goCheckout(): void {
  if (cart.selectedCount === 0) {
    showToast('请先勾选要结算的商品')
    return
  }
  void router.push('/checkout')
}

function goHome(): void {
  void router.push('/home')
}

function goOrders(): void {
  void router.push('/orders')
}
</script>

<template>
  <div class="cart-page page" :class="{ 'page--bar': !cart.isEmpty }">
    <PageHeader title="购物车" back fallback="/home">
      <template #subtitle>
        <p class="page-head__sub">一次只结算一个商家 · 无人机配送（模拟）</p>
      </template>
      <template #right>
        <button v-if="!cart.isEmpty" type="button" class="wg-btn wg-btn--text cart-clear" aria-label="清空购物车" @click="clearCart">
          清空
        </button>
      </template>
    </PageHeader>

    <!-- 空购物车 -->
    <EmptyState
      v-if="cart.isEmpty"
      class="page-x cart-empty"
      icon="shopping-cart-o"
      title="购物车还是空的"
      description="去首页挑一份热乎的，让无人机替你跑一趟。选好后可以在这里调整数量、勾选商品并去结算。"
    >
      <button type="button" class="wg-btn wg-btn--primary wg-btn--lg" @click="goHome">
        <van-icon name="shop-o" /> 去首页逛逛
      </button>
      <button type="button" class="wg-btn wg-btn--ghost wg-btn--lg" @click="goOrders">查看我的订单</button>
    </EmptyState>

    <template v-else>
      <!-- 单商家提示 -->
      <section class="cart-shop page-x" aria-label="当前商家">
        <div class="cart-shop__card wg-card">
          <span class="cart-shop__icon"><van-icon name="shop-o" /></span>
          <div class="cart-shop__body">
            <p class="cart-shop__eyebrow">本次结算商家</p>
            <h2 class="cart-shop__name ellipsis">{{ cart.merchantName }}</h2>
          </div>
          <span class="cart-shop__rule">单商家结算</span>
          <button type="button" class="cart-shop__more" @click="goHome">
            加菜 <van-icon name="arrow" />
          </button>
        </div>
      </section>

      <!-- 商品列表 -->
      <ul class="cart-list page-x" aria-label="购物车商品">
        <li v-for="item in cart.items" :key="item.dishId" class="cart-item wg-card">
          <CheckBox
            :model-value="item.selected"
            :aria-label="`选择${item.name}`"
            class="cart-item__check"
            @update:model-value="cart.toggleItem(item.dishId, $event)"
          />
          <router-link :to="`/dish/${item.dishId}`" class="cart-item__media" :aria-label="`查看${item.name}详情`">
            <SafeImage :src="item.imageUrl" :alt="item.name" />
          </router-link>
          <div class="cart-item__body">
            <div class="cart-item__top">
              <router-link :to="`/dish/${item.dishId}`" class="cart-item__name clamp-2">{{ item.name }}</router-link>
              <button
                type="button"
                class="cart-item__remove"
                :aria-label="`移除${item.name}`"
                @click="removeItem(item)"
              >
                <van-icon name="delete-o" />
              </button>
            </div>
            <p class="cart-item__meta">
              {{ item.categoryName || '现做餐品' }} · 约 {{ formatWeight(item.weightGrams) }}
            </p>
            <div class="cart-item__bottom">
              <PriceText :value="item.price" size="md" />
              <QuantityStepper
                :model-value="item.quantity"
                :min="1"
                :max="99"
                size="sm"
                :label="item.name"
                @update:model-value="cart.setQuantity(item.dishId, $event)"
              />
            </div>
          </div>
        </li>
      </ul>

      <!-- 配送方式 -->
      <section class="page-x cart-delivery-wrap" aria-label="配送方式">
        <div class="cart-delivery wg-card">
          <span class="cart-delivery__icon"><DroneGlyph :size="32" /></span>
          <div class="cart-delivery__body">
            <p class="cart-delivery__title">配送方式：<strong>无人机配送（模拟）</strong></p>
            <p class="cart-delivery__desc">由平台调度无人机从商家取餐点送至你的收货点，全程可在订单详情追踪。</p>
          </div>
          <div class="cart-delivery__fee">
            <span>配送费</span>
            <strong class="num">¥0.00</strong>
          </div>
        </div>
      </section>

      <p class="cart-note page-x">
        <van-icon name="info-o" />
        <span>购物车内金额为加购时的菜单快照，提交订单时会按服务端最新价格重新核算；支付与配送均为教学模拟。</span>
      </p>
    </template>

    <!-- 吸底结算栏 -->
    <div v-if="!cart.isEmpty" class="cart-bar">
      <CheckBox
        :model-value="cart.allSelected"
        :indeterminate="cart.someSelected && !cart.allSelected"
        label="全选"
        aria-label="全选购物车商品"
        class="cart-bar__all"
        @update:model-value="cart.setAllSelected($event)"
      />
      <div class="cart-bar__total">
        <span class="cart-bar__label">
          合计
          <small>{{ cart.selectedCount > 0 ? `已选 ${cart.selectedCount} 件` : '请勾选商品' }}</small>
        </span>
        <PriceText :value="cart.selectedAmount" size="lg" />
      </div>
      <button
        type="button"
        class="wg-btn wg-btn--primary cart-bar__cta"
        :disabled="cart.selectedCount === 0"
        @click="goCheckout"
      >
        去结算<span v-if="cart.selectedCount > 0" class="num">({{ cart.selectedCount }})</span>
      </button>
    </div>
  </div>
</template>

<style scoped>
.cart-page {
  background:
    radial-gradient(90% 30% at 50% 0%, rgba(14, 140, 130, 0.07), transparent 70%),
    var(--wg-bg);
}

.cart-clear {
  margin-right: -8px;
  color: var(--wg-danger);
}

.cart-empty {
  padding-top: 60px;
}

/* -------- 商家条 -------- */
.cart-shop {
  margin-top: 4px;
}

.cart-shop__card {
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 11px 12px;
  border-radius: 18px;
}

.cart-shop__icon {
  display: inline-flex;
  flex: 0 0 40px;
  align-items: center;
  justify-content: center;
  width: 40px;
  height: 40px;
  border-radius: 13px;
  background: var(--wg-primary-soft);
  color: var(--wg-primary-strong);
  font-size: 19px;
}

.cart-shop__body {
  flex: 1;
  min-width: 0;
}

.cart-shop__eyebrow {
  color: var(--wg-faint);
  font-size: 9px;
  letter-spacing: 0.08em;
  line-height: 1.3;
}

.cart-shop__name {
  color: var(--wg-ink);
  font-size: 14px;
  font-weight: 750;
  line-height: 1.4;
}

.cart-shop__rule {
  flex: 0 0 auto;
  padding: 3px 7px;
  border-radius: 999px;
  background: var(--wg-primary-mist);
  color: var(--wg-primary-strong);
  font-size: 9px;
  font-weight: 650;
  line-height: 1.5;
  white-space: nowrap;
}

.cart-shop__more {
  display: inline-flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 1px;
  min-height: 44px;
  margin: -8px -6px -8px 0;
  padding: 0 8px;
  color: var(--wg-primary-strong);
  font-size: 11.5px;
  font-weight: 700;
}

.cart-shop__more .van-icon {
  font-size: 10px;
}

/* -------- 商品 -------- */
.cart-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
  margin-top: 12px;
}

.cart-item {
  display: flex;
  align-items: center;
  gap: 2px;
  padding: 10px 8px 10px 4px;
  border-radius: 22px;
}

.cart-item__check {
  flex: 0 0 44px;
  align-self: stretch;
}

.cart-item__media {
  flex: 0 0 76px;
  width: 76px;
  height: 84px;
  overflow: hidden;
  border-radius: 15px;
  background: var(--wg-primary-mist);
}

.cart-item__body {
  flex: 1;
  min-width: 0;
  padding-left: 8px;
}

.cart-item__top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 2px;
}

.cart-item__name {
  flex: 1;
  min-width: 0;
  padding-top: 1px;
  color: var(--wg-ink);
  font-size: 14px;
  font-weight: 700;
  line-height: 1.4;
}

.cart-item__remove {
  display: inline-flex;
  flex: 0 0 44px;
  align-items: center;
  justify-content: center;
  width: 44px;
  height: 44px;
  margin: -10px -8px -12px 0;
  border-radius: 12px;
  color: var(--wg-faint);
  font-size: 17px;
}

.cart-item__remove:active {
  background: var(--wg-danger-soft);
  color: var(--wg-danger);
}

.cart-item__meta {
  margin-top: 1px;
  color: var(--wg-faint);
  font-size: 10px;
  line-height: 1.45;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.cart-item__bottom {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 4px;
  margin-top: 7px;
}

/* -------- 配送方式 -------- */
.cart-delivery-wrap {
  margin-top: 14px;
}

.cart-delivery {
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 12px;
  border-radius: 19px;
  background: linear-gradient(140deg, #f6fcfa 0%, #ffffff 70%);
}

.cart-delivery__icon {
  display: inline-flex;
  flex: 0 0 42px;
  align-items: center;
  justify-content: center;
  width: 42px;
  height: 42px;
  border-radius: 14px;
  background: var(--wg-primary-soft);
  color: var(--wg-primary-strong);
}

.cart-delivery__body {
  flex: 1;
  min-width: 0;
}

.cart-delivery__title {
  color: var(--wg-ink);
  font-size: 12px;
  line-height: 1.45;
}

.cart-delivery__title strong {
  font-weight: 750;
}

.cart-delivery__desc {
  margin-top: 2px;
  color: var(--wg-muted);
  font-size: 10.5px;
  line-height: 1.5;
}

.cart-delivery__fee {
  display: flex;
  flex: 0 0 auto;
  flex-direction: column;
  align-items: flex-end;
  gap: 2px;
}

.cart-delivery__fee span {
  color: var(--wg-faint);
  font-size: 9px;
  line-height: 1.3;
}

.cart-delivery__fee strong {
  color: var(--wg-ink);
  font-size: 13px;
  font-weight: 800;
}

.cart-note {
  display: flex;
  align-items: flex-start;
  gap: 5px;
  margin-top: 13px;
  color: var(--wg-faint);
  font-size: 10.5px;
  line-height: 1.6;
}

.cart-note .van-icon {
  flex: 0 0 auto;
  margin-top: 2px;
  font-size: 12px;
}

/* -------- 吸底结算栏 -------- */
.cart-bar {
  position: fixed;
  bottom: 0;
  left: 50%;
  z-index: 80;
  display: flex;
  align-items: center;
  gap: 8px;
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

.cart-bar__all {
  flex: 0 0 auto;
  padding: 0 2px;
}

.cart-bar__total {
  display: flex;
  flex: 1;
  flex-direction: column;
  align-items: flex-end;
  gap: 2px;
  min-width: 0;
}

.cart-bar__label {
  display: flex;
  align-items: baseline;
  gap: 5px;
  color: var(--wg-muted);
  font-size: 10.5px;
  line-height: 1.2;
}

.cart-bar__label small {
  color: var(--wg-faint);
  font-size: 9px;
}

.cart-bar__cta {
  flex: 0 0 auto;
  min-height: 50px;
  padding: 0 18px;
  border-radius: 16px;
  font-size: 14.5px;
}
</style>
