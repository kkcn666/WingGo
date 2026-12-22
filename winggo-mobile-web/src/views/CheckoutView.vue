<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showDialog, showFailToast, showSuccessToast, showToast } from 'vant'
import { addressApi } from '@/api/addresses'
import { ApiError, getErrorMessage } from '@/api/http'
import { orderApi } from '@/api/orders'
import AddressFormPopup from '@/components/AddressFormPopup.vue'
import AddressPickerSheet from '@/components/AddressPickerSheet.vue'
import DroneGlyph from '@/components/DroneGlyph.vue'
import EmptyState from '@/components/EmptyState.vue'
import PageHeader from '@/components/PageHeader.vue'
import PriceText from '@/components/PriceText.vue'
import SafeImage from '@/components/SafeImage.vue'
import { useCartStore } from '@/stores/cart'
import type { AddressVO } from '@/types/api'
import { formatMoney, formatWeight } from '@/utils/format'
import { clearCheckoutRequest, ensureCheckoutRequestId } from '@/utils/requestId'

const ADDRESS_DRAFT_KEY = 'winggo_checkout_address_v1'

const router = useRouter()
const cart = useCartStore()

const items = computed(() => cart.selectedItems)
const isEmpty = computed(() => items.value.length === 0)
const totalCount = computed(() => items.value.reduce((sum, item) => sum + item.quantity, 0))
const totalWeight = computed(() => items.value.reduce((sum, item) => sum + item.weightGrams * item.quantity, 0))
const expectedAmount = computed(() => cart.selectedAmount)

const addresses = ref<AddressVO[]>([])
const addressesLoading = ref(true)
const addressesError = ref('')
const selectedAddressId = ref<number | null>(readAddressDraft())
const selectedAddress = computed<AddressVO | null>(
  () => addresses.value.find((item) => item.id === selectedAddressId.value) ?? null,
)

const remark = ref('')
const submitting = ref(false)
const pickerOpen = ref(false)
const addressFormOpen = ref(false)

function readAddressDraft(): number | null {
  try {
    const raw = sessionStorage.getItem(ADDRESS_DRAFT_KEY)
    const id = Number(raw)
    return Number.isInteger(id) && id > 0 ? id : null
  } catch {
    return null
  }
}

function writeAddressDraft(id: number | null): void {
  try {
    if (id) sessionStorage.setItem(ADDRESS_DRAFT_KEY, String(id))
    else sessionStorage.removeItem(ADDRESS_DRAFT_KEY)
  } catch {
    /* ignore */
  }
}

async function loadAddresses(options: { silent?: boolean } = {}): Promise<void> {
  if (!options.silent) {
    addressesLoading.value = true
    addressesError.value = ''
  }
  try {
    const list = await addressApi.list()
    addresses.value = Array.isArray(list) ? list : []
    // 保留本次结算已选地址；失效时优先默认地址，其次第一条
    const kept = addresses.value.find((item) => item.id === selectedAddressId.value)
    if (!kept) {
      const fallback = addresses.value.find((item) => item.isDefault) ?? addresses.value[0] ?? null
      selectedAddressId.value = fallback?.id ?? null
      writeAddressDraft(selectedAddressId.value)
    }
    addressesError.value = ''
  } catch (error) {
    if (options.silent && addresses.value.length > 0) {
      showFailToast(getErrorMessage(error, '地址刷新失败'))
    } else {
      addressesError.value = getErrorMessage(error, '收货地址加载失败，请检查网络后重试')
    }
  } finally {
    addressesLoading.value = false
  }
}

function openPicker(): void {
  if (addresses.value.length === 0) {
    addressFormOpen.value = true
    return
  }
  pickerOpen.value = true
}

function openAddAddress(): void {
  pickerOpen.value = false
  addressFormOpen.value = true
}

function selectAddress(address: AddressVO): void {
  selectedAddressId.value = address.id
  writeAddressDraft(address.id)
}

async function onAddressSaved(saved: AddressVO): Promise<void> {
  selectedAddressId.value = saved.id
  writeAddressDraft(saved.id)
  pickerOpen.value = false
  await loadAddresses({ silent: true })
  if (!addresses.value.some((item) => item.id === saved.id)) {
    addresses.value = [saved, ...addresses.value]
  }
}

function goAddressPage(): void {
  pickerOpen.value = false
  void router.push('/address')
}

function goCart(): void {
  void router.replace('/cart')
}

function goHome(): void {
  void router.push('/home')
}

/** 结算意图签名：商品+数量、地址、备注一致时复用同一 requestId（幂等防重）。 */
function buildSignature(): string {
  return JSON.stringify({
    items: items.value.map((item) => ({ dishId: item.dishId, quantity: item.quantity })),
    addressId: selectedAddressId.value,
    remark: remark.value.trim(),
  })
}

async function submitOrder(): Promise<void> {
  if (submitting.value) return
  if (items.value.length === 0) {
    showToast('没有可结算的餐品')
    return
  }
  const address = selectedAddress.value
  if (!address) {
    showToast('请先选择或新增收货地址')
    openPicker()
    return
  }
  if (remark.value.length > 200) {
    showToast('订单备注最多 200 字')
    return
  }

  const snapshot = items.value.map((item) => ({ dishId: item.dishId, quantity: item.quantity }))
  const expected = expectedAmount.value
  // 同一结算意图复用 requestId：超时 / 重复点击重试时后端返回已创建订单，不会重复建单
  const requestId = ensureCheckoutRequestId(buildSignature())

  submitting.value = true
  try {
    const order = await orderApi.create({
      items: snapshot,
      addressId: address.id,
      remark: remark.value.trim() || undefined,
      requestId,
    })

    clearCheckoutRequest()
    // 仅移除本次已结算（勾选并提交）的餐品；未勾选商品保留在购物车
    cart.removeItems(snapshot.map((item) => item.dishId))

    const adjusted = Math.abs(Number(order.totalAmount) - expected) > 0.005
    if (adjusted) {
      try {
        await showDialog({
          title: '金额已按服务端更新',
          message: `提交时商品价格发生变化，订单已按服务端最新价格核算：\n原显示 ${formatMoney(expected)} → 实付 ${formatMoney(order.totalAmount)}。\n订单详情将展示最终金额。`,
          confirmButtonText: '查看订单',
          confirmButtonColor: '#0E8C82',
        })
      } catch {
        /* 用户直接关闭也继续进入订单详情 */
      }
    }

    showSuccessToast('下单成功 · 模拟支付已完成')
    await router.replace({
      path: `/orders/${order.id}`,
      query: adjusted ? { created: '1', adjusted: '1' } : { created: '1' },
    })
  } catch (error) {
    const message = getErrorMessage(error, '提交失败，请稍后重试')
    showFailToast(message)
    if (error instanceof ApiError) {
      // 地址无效 / 不属于本人：刷新地址列表，便于重新选择
      if (error.code === 50005) void loadAddresses({ silent: true })
      // 50003 菜品不可售 / 50004 跨商家等：保留购物车与 requestId，让用户返回调整后重试
    }
  } finally {
    submitting.value = false
  }
}

onMounted(() => {
  if (!isEmpty.value) void loadAddresses()
})
</script>

<template>
  <div class="checkout-page page" :class="{ 'page--bar': !isEmpty }">
    <PageHeader title="确认订单" back fallback="/cart">
      <template #subtitle>
        <p class="page-head__sub">核对配送信息与餐品，提交后即模拟支付成功</p>
      </template>
    </PageHeader>

    <!-- 空态：没有勾选可结算的餐品 -->
    <EmptyState
      v-if="isEmpty"
      class="page-x checkout-empty"
      icon="shopping-cart-o"
      title="还没有可结算的餐品"
      description="请先在购物车勾选要结算的商品，或去首页挑一份热乎的。"
    >
      <button type="button" class="wg-btn wg-btn--primary" @click="goCart">返回购物车</button>
      <button type="button" class="wg-btn wg-btn--ghost" @click="goHome">去首页逛逛</button>
    </EmptyState>

    <template v-else>
      <!-- 收货地址 -->
      <section class="checkout-section page-x" aria-label="收货地址">
        <div class="checkout-section__head">
          <h2 class="section-title">配送至</h2>
          <button v-if="addresses.length > 0" type="button" class="checkout-link" @click="goAddressPage">
            管理地址 <van-icon name="arrow" />
          </button>
        </div>

        <div v-if="addressesLoading && addresses.length === 0" class="sk checkout-address-sk" aria-hidden="true"></div>

        <div v-else-if="addressesError && addresses.length === 0" class="notice-strip notice-strip--error" role="alert">
          <van-icon name="warning-o" />
          <span>{{ addressesError }}</span>
          <button type="button" class="checkout-retry" @click="loadAddresses()">重试</button>
        </div>

        <button
          v-else-if="!selectedAddress"
          type="button"
          class="address-card address-card--empty"
          aria-label="新增收货地址"
          @click="openAddAddress"
        >
          <span class="address-card__pin address-card__pin--empty"><van-icon name="plus" /></span>
          <span class="address-card__body">
            <strong class="address-card__add-title">新增收货地址</strong>
            <span class="address-card__detail">还没有收货地址，新增后无人机才能找到你</span>
          </span>
          <van-icon name="arrow" class="address-card__arrow" />
        </button>

        <button v-else type="button" class="address-card wg-card" aria-label="更换收货地址" @click="openPicker">
          <span class="address-card__pin"><van-icon name="location-o" /></span>
          <span class="address-card__body">
            <span class="address-card__line">
              <strong>{{ selectedAddress.receiverName }}</strong>
              <span class="num">{{ selectedAddress.phone }}</span>
              <span v-if="selectedAddress.isDefault" class="address-card__default">默认</span>
            </span>
            <span class="address-card__detail">{{ selectedAddress.addressDetail }}</span>
            <span class="address-card__coord num">
              演示点位 X {{ selectedAddress.x }} · Y {{ selectedAddress.y }}
            </span>
          </span>
          <span class="address-card__switch">更换 <van-icon name="arrow" /></span>
        </button>
      </section>

      <!-- 商品清单 -->
      <section class="checkout-section page-x" aria-label="商品清单">
        <div class="checkout-card wg-card">
          <header class="checkout-card__head">
            <div>
              <p class="eyebrow">ORDER ITEMS</p>
              <h2 class="checkout-card__shop ellipsis">{{ cart.merchantName }}</h2>
            </div>
            <span class="checkout-card__count num">共 {{ totalCount }} 件 · 约 {{ formatWeight(totalWeight) }}</span>
          </header>

          <ul class="checkout-items">
            <li v-for="item in items" :key="item.dishId" class="checkout-item">
              <div class="checkout-item__img">
                <SafeImage :src="item.imageUrl" :alt="item.name" />
              </div>
              <div class="checkout-item__body">
                <p class="checkout-item__name clamp-2">{{ item.name }}</p>
                <p class="checkout-item__meta num">¥{{ formatMoney(item.price, false) }} × {{ item.quantity }}</p>
              </div>
              <PriceText :value="item.price * item.quantity" size="sm" tone="ink" />
            </li>
          </ul>

          <div class="checkout-delivery">
            <span class="checkout-delivery__icon"><DroneGlyph :size="28" /></span>
            <div class="checkout-delivery__body">
              <p class="checkout-delivery__title">配送方式：<strong>无人机配送（模拟）</strong></p>
              <p class="checkout-delivery__desc">由平台调度无人机送达收货点，运费固定 ¥0.00（演示）。</p>
            </div>
          </div>
        </div>
      </section>

      <!-- 备注 -->
      <section class="checkout-section page-x" aria-label="订单备注">
        <div class="checkout-card wg-card checkout-remark">
          <div class="checkout-field-label">
            <label for="checkout-remark">订单备注 <small>选填</small></label>
            <span class="num">{{ remark.length }}/200</span>
          </div>
          <div class="checkout-textarea">
            <textarea
              id="checkout-remark"
              v-model="remark"
              rows="2"
              maxlength="200"
              placeholder="口味偏好、取餐说明等（选填，最多 200 字）"
            ></textarea>
          </div>
        </div>
      </section>

      <!-- 支付方式 -->
      <section class="checkout-section page-x" aria-label="支付方式">
        <div class="checkout-card wg-card">
          <p class="checkout-field-label checkout-field-label--plain">支付方式</p>
          <div class="pay-option">
            <span class="pay-option__icon"><van-icon name="balance-pay" /></span>
            <div class="pay-option__body">
              <p class="pay-option__title">模拟支付 <span>演示</span></p>
              <p class="pay-option__desc">不会发起真实扣款；提交后订单直接标记为「模拟支付成功」。</p>
            </div>
            <span class="pay-option__check" aria-label="已选择模拟支付"><van-icon name="success" /></span>
          </div>
        </div>
      </section>

      <!-- 金额 -->
      <section class="checkout-section page-x" aria-label="金额明细">
        <div class="checkout-card wg-card checkout-totals">
          <div class="checkout-total-row">
            <span>商品金额</span>
            <span class="num">{{ formatMoney(expectedAmount) }}</span>
          </div>
          <div class="checkout-total-row">
            <span>配送费 <small>无人机配送（模拟）</small></span>
            <span class="num">{{ formatMoney(0) }}</span>
          </div>
          <div class="checkout-total-row checkout-total-row--sum">
            <span>合计</span>
            <PriceText :value="expectedAmount" size="lg" />
          </div>
          <p class="checkout-totals__hint">
            <van-icon name="info-o" />
            <span>合计 = 商品金额之和；最终金额以服务端按最新菜单重算的订单为准，若有差异会提示并展示服务端金额。</span>
          </p>
        </div>
      </section>

      <p class="checkout-safety page-x">
        <van-icon name="shield-o" />
        <span>本页为教学演示：支付、配送、无人机与轨迹均为模拟，请勿当作真实交易。</span>
      </p>
    </template>

    <!-- 吸底提交栏 -->
    <div v-if="!isEmpty" class="checkout-bar">
      <div class="checkout-bar__total">
        <span class="checkout-bar__label">合计 <small>共 {{ totalCount }} 件</small></span>
        <PriceText :value="expectedAmount" size="lg" />
      </div>
      <button
        type="button"
        class="wg-btn wg-btn--accent checkout-bar__cta"
        :disabled="submitting || !selectedAddress || addressesLoading"
        :aria-busy="submitting"
        @click="submitOrder"
      >
        <van-loading v-if="submitting" size="16" color="currentColor" />
        <span>{{ submitting ? '提交中…' : '提交订单（模拟支付）' }}</span>
      </button>
    </div>

    <!-- 地址选择 / 新增 -->
    <AddressPickerSheet
      v-model:show="pickerOpen"
      :addresses="addresses"
      :selected-id="selectedAddressId"
      :loading="addressesLoading"
      @select="selectAddress"
      @add="openAddAddress"
      @manage="goAddressPage"
    />
    <AddressFormPopup v-model:show="addressFormOpen" :address="null" @saved="onAddressSaved" />
  </div>
</template>

<style scoped>
.checkout-page {
  background:
    radial-gradient(90% 26% at 50% 0%, rgba(14, 140, 130, 0.07), transparent 70%),
    var(--wg-bg);
}

.checkout-empty {
  padding-top: 54px;
}

.checkout-section {
  margin-top: 16px;
}

.checkout-section__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 9px;
}

.checkout-section__head .section-title {
  font-size: 17px;
}

.checkout-link {
  display: inline-flex;
  align-items: center;
  gap: 1px;
  min-height: 44px;
  margin: -8px -6px -8px 0;
  padding: 0 8px;
  color: var(--wg-primary-strong);
  font-size: 12px;
  font-weight: 650;
}

.checkout-link .van-icon {
  font-size: 10px;
}

.checkout-address-sk {
  height: 96px;
  border-radius: 20px;
}

/* -------- 地址卡 -------- */
.address-card {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  padding: 13px 12px;
  border-radius: 20px;
  text-align: left;
  transition:
    transform 0.16s ease,
    border-color 0.2s ease;
}

.address-card:active {
  transform: scale(0.99);
}

.address-card--empty {
  border: 1.5px dashed rgba(14, 140, 130, 0.34);
  background: linear-gradient(140deg, #f6fcfa 0%, #ffffff 80%);
}

.address-card__pin {
  display: inline-flex;
  flex: 0 0 42px;
  align-items: center;
  justify-content: center;
  width: 42px;
  height: 42px;
  border-radius: 14px;
  background: var(--wg-primary-soft);
  color: var(--wg-primary-strong);
  font-size: 20px;
}

.address-card__pin--empty {
  background: #ffffff;
  border: 1px dashed rgba(14, 140, 130, 0.34);
  color: var(--wg-primary);
  font-size: 18px;
}

.address-card__body {
  display: flex;
  flex: 1;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.address-card__line {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 7px;
  color: var(--wg-ink);
  font-size: 14px;
  line-height: 1.4;
}

.address-card__line strong {
  font-weight: 750;
}

.address-card__line .num {
  color: var(--wg-text);
  font-size: 12px;
}

.address-card__default {
  display: inline-flex;
  align-items: center;
  height: 19px;
  padding: 0 6px;
  border-radius: 999px;
  background: var(--wg-primary);
  color: #ffffff;
  font-size: 9px;
  font-weight: 700;
  line-height: 1;
}

.address-card__detail {
  color: var(--wg-text);
  font-size: 12.5px;
  line-height: 1.55;
  overflow-wrap: anywhere;
}

.address-card__coord {
  color: var(--wg-faint);
  font-size: 9.5px;
  line-height: 1.4;
}

.address-card__switch {
  display: inline-flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 1px;
  color: var(--wg-primary-strong);
  font-size: 11px;
  font-weight: 650;
  white-space: nowrap;
}

.address-card__switch .van-icon,
.address-card__arrow {
  color: var(--wg-faint);
  font-size: 11px;
}

.address-card__add-title {
  color: var(--wg-ink);
  font-size: 13.5px;
  font-weight: 700;
  line-height: 1.4;
}

.checkout-retry {
  flex: 0 0 auto;
  min-height: 44px;
  margin: -10px -6px -10px 0;
  padding: 0 10px;
  color: var(--wg-primary-strong);
  font-size: 12px;
  font-weight: 700;
}

/* -------- 通用卡片 -------- */
.checkout-card {
  padding: 14px;
  border-radius: 21px;
}

.checkout-card__head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 8px;
  padding-bottom: 10px;
  border-bottom: 1px dashed var(--wg-line);
}

.checkout-card__shop {
  margin-top: 2px;
  color: var(--wg-ink);
  font-size: 15.5px;
  font-weight: 800;
  line-height: 1.35;
}

.checkout-card__count {
  flex: 0 0 auto;
  padding-bottom: 2px;
  color: var(--wg-muted);
  font-size: 10px;
}

.checkout-items {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 12px 0 11px;
}

.checkout-item {
  display: flex;
  align-items: center;
  gap: 9px;
}

.checkout-item__img {
  flex: 0 0 52px;
  width: 52px;
  height: 52px;
  overflow: hidden;
  border-radius: 13px;
  background: var(--wg-primary-mist);
}

.checkout-item__body {
  flex: 1;
  min-width: 0;
}

.checkout-item__name {
  color: var(--wg-ink);
  font-size: 13px;
  font-weight: 650;
  line-height: 1.45;
}

.checkout-item__meta {
  margin-top: 2px;
  color: var(--wg-muted);
  font-size: 10.5px;
  line-height: 1.4;
}

.checkout-delivery {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 9px 10px;
  border-radius: 14px;
  background: var(--wg-primary-mist);
}

.checkout-delivery__icon {
  display: inline-flex;
  flex: 0 0 34px;
  align-items: center;
  justify-content: center;
  width: 34px;
  height: 34px;
  border-radius: 11px;
  background: #ffffff;
  color: var(--wg-primary-strong);
}

.checkout-delivery__body {
  flex: 1;
  min-width: 0;
}

.checkout-delivery__title {
  color: var(--wg-ink);
  font-size: 11.5px;
  line-height: 1.4;
}

.checkout-delivery__title strong {
  font-weight: 750;
}

.checkout-delivery__desc {
  margin-top: 1px;
  color: var(--wg-muted);
  font-size: 10px;
  line-height: 1.45;
}

/* -------- 备注 -------- */
.checkout-remark {
  padding-bottom: 12px;
}

.checkout-field-label {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 8px;
  color: var(--wg-ink);
  font-size: 13px;
  font-weight: 650;
  line-height: 1.4;
}

.checkout-field-label small {
  margin-left: 3px;
  color: var(--wg-muted);
  font-size: 10.5px;
  font-weight: 400;
}

.checkout-field-label > .num {
  color: var(--wg-faint);
  font-size: 10px;
  font-weight: 400;
}

.checkout-field-label--plain {
  margin-bottom: 9px;
}

.checkout-textarea {
  padding: 2px 11px;
  border: 1.5px solid transparent;
  border-radius: 14px;
  background: #f5faf9;
  transition:
    border-color 0.2s ease,
    background-color 0.2s ease,
    box-shadow 0.2s ease;
}

.checkout-textarea:focus-within {
  border-color: var(--wg-primary);
  background: #ffffff;
  box-shadow: 0 0 0 4px rgba(14, 140, 130, 0.1);
}

.checkout-textarea textarea {
  display: block;
  width: 100%;
  padding: 11px 0;
  border: 0;
  outline: 0;
  background: transparent;
  color: var(--wg-ink);
  font-size: 15px;
  line-height: 1.55;
}

.checkout-textarea textarea::placeholder {
  color: var(--wg-faint);
  font-size: 12.5px;
}

/* -------- 支付 -------- */
.pay-option {
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 10px;
  border: 1px solid rgba(14, 140, 130, 0.2);
  border-radius: 15px;
  background: linear-gradient(140deg, #f5fcfa 0%, #ffffff 80%);
}

.pay-option__icon {
  display: inline-flex;
  flex: 0 0 40px;
  align-items: center;
  justify-content: center;
  width: 40px;
  height: 40px;
  border-radius: 13px;
  background: var(--wg-primary-soft);
  color: var(--wg-primary-strong);
  font-size: 21px;
}

.pay-option__body {
  flex: 1;
  min-width: 0;
}

.pay-option__title {
  color: var(--wg-ink);
  font-size: 13px;
  font-weight: 750;
  line-height: 1.4;
}

.pay-option__title span {
  display: inline-block;
  margin-left: 5px;
  padding: 1px 5px;
  border-radius: 5px;
  background: var(--wg-amber-soft);
  color: #96610f;
  font-size: 8.5px;
  font-weight: 700;
  vertical-align: 1px;
}

.pay-option__desc {
  margin-top: 2px;
  color: var(--wg-muted);
  font-size: 10.5px;
  line-height: 1.5;
}

.pay-option__check {
  display: inline-flex;
  flex: 0 0 22px;
  align-items: center;
  justify-content: center;
  width: 22px;
  height: 22px;
  border-radius: 50%;
  background: var(--wg-primary);
  color: #ffffff;
  font-size: 11px;
}

/* -------- 金额 -------- */
.checkout-totals {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.checkout-total-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  color: var(--wg-text);
  font-size: 12.5px;
  line-height: 1.5;
}

.checkout-total-row > .num {
  color: var(--wg-ink);
  font-size: 12.5px;
  font-weight: 600;
}

.checkout-total-row small {
  margin-left: 2px;
  color: var(--wg-faint);
  font-size: 9.5px;
}

.checkout-total-row--sum {
  margin-top: 2px;
  padding-top: 10px;
  border-top: 1px dashed var(--wg-line);
  color: var(--wg-ink);
  font-size: 13.5px;
  font-weight: 700;
}

.checkout-totals__hint {
  display: flex;
  align-items: flex-start;
  gap: 5px;
  margin-top: 3px;
  color: var(--wg-faint);
  font-size: 10px;
  line-height: 1.6;
}

.checkout-totals__hint .van-icon {
  flex: 0 0 auto;
  margin-top: 2px;
  font-size: 11px;
}

.checkout-safety {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
  margin-top: 14px;
  color: var(--wg-faint);
  font-size: 10px;
  line-height: 1.5;
  text-align: center;
}

/* -------- 吸底提交栏 -------- */
.checkout-bar {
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

.checkout-bar__total {
  display: flex;
  flex: 1;
  flex-direction: column;
  align-items: flex-start;
  gap: 2px;
  min-width: 0;
}

.checkout-bar__label {
  color: var(--wg-muted);
  font-size: 10.5px;
  line-height: 1.2;
}

.checkout-bar__label small {
  color: var(--wg-faint);
  font-size: 9px;
}

.checkout-bar__cta {
  flex: 0 0 auto;
  min-height: 50px;
  padding: 0 15px;
  border-radius: 16px;
  font-size: 13.5px;
}
</style>
