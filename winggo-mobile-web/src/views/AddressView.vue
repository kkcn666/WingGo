<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { showConfirmDialog, showFailToast, showSuccessToast } from 'vant'
import { addressApi } from '@/api/addresses'
import { getErrorMessage } from '@/api/http'
import AddressFormPopup from '@/components/AddressFormPopup.vue'
import EmptyState from '@/components/EmptyState.vue'
import PageHeader from '@/components/PageHeader.vue'
import type { AddressVO } from '@/types/api'
import { initialOf } from '@/utils/format'

const MAX_ADDRESSES = 20

const addresses = ref<AddressVO[]>([])
const loading = ref(true)
const error = ref('')
const formOpen = ref(false)
const editing = ref<AddressVO | null>(null)
const busyKey = ref('')

let loadSeq = 0

const maxReached = computed(() => addresses.value.length >= MAX_ADDRESSES)

async function loadAddresses(options: { silent?: boolean } = {}): Promise<void> {
  const seq = ++loadSeq
  if (!options.silent) {
    loading.value = true
    error.value = ''
  }
  try {
    const list = await addressApi.list()
    if (seq !== loadSeq) return
    addresses.value = Array.isArray(list) ? list : []
    error.value = ''
  } catch (err) {
    if (seq !== loadSeq) return
    if (options.silent && addresses.value.length > 0) {
      showFailToast(getErrorMessage(err, '地址刷新失败'))
    } else {
      error.value = getErrorMessage(err, '收货地址加载失败，请检查网络后重试')
    }
  } finally {
    if (seq === loadSeq) loading.value = false
  }
}

function openAdd(): void {
  if (maxReached.value) return
  editing.value = null
  formOpen.value = true
}

function openEdit(address: AddressVO): void {
  if (busyKey.value) return
  editing.value = address
  formOpen.value = true
}

async function onSaved(): Promise<void> {
  await loadAddresses({ silent: true })
}

async function setDefault(address: AddressVO): Promise<void> {
  if (address.isDefault || busyKey.value) return
  busyKey.value = `${address.id}:default`
  try {
    await addressApi.setDefault(address.id)
    // 本地同步默认标记并按「默认优先、id 倒序」重排
    addresses.value = addresses.value
      .map((item) => ({ ...item, isDefault: item.id === address.id }))
      .sort((a, b) => Number(b.isDefault) - Number(a.isDefault) || b.id - a.id)
    showSuccessToast('已设为默认地址')
  } catch (err) {
    showFailToast(getErrorMessage(err, '设置默认地址失败'))
  } finally {
    busyKey.value = ''
  }
}

async function removeAddress(address: AddressVO): Promise<void> {
  if (busyKey.value) return
  try {
    await showConfirmDialog({
      title: '删除收货地址？',
      message: `确定删除「${address.receiverName}」的收货地址吗？\n${address.addressDetail}\n删除后不可恢复。`,
      confirmButtonText: '删除',
      cancelButtonText: '取消',
      confirmButtonColor: '#E25745',
    })
  } catch {
    return
  }
  busyKey.value = `${address.id}:delete`
  try {
    await addressApi.remove(address.id)
    // 乐观更新：删除默认地址后，后端会把剩余第一条设为默认
    const removedDefault = address.isDefault
    addresses.value = addresses.value.filter((item) => item.id !== address.id)
    if (removedDefault && addresses.value.length > 0) {
      addresses.value = addresses.value.map((item, index) => ({ ...item, isDefault: index === 0 }))
    }
    showSuccessToast('收货地址已删除')
    await loadAddresses({ silent: true })
  } catch (err) {
    showFailToast(getErrorMessage(err, '删除收货地址失败'))
  } finally {
    busyKey.value = ''
  }
}

onMounted(() => {
  void loadAddresses()
})
</script>

<template>
  <div class="address-page page" :class="{ 'page--bar': !loading && !error && addresses.length > 0 }">
    <PageHeader title="收货地址" eyebrow="ADDRESS BOOK" back fallback="/profile">
      <template #subtitle>
        <p class="page-head__sub">仅本人可见 · 最多保存 {{ MAX_ADDRESSES }} 个地址 · 默认地址结算时优先选中</p>
      </template>
    </PageHeader>

    <!-- 加载骨架 -->
    <div v-if="loading" class="address-skeleton page-x" aria-hidden="true">
      <div class="sk address-skeleton__card"></div>
      <div class="sk address-skeleton__card"></div>
    </div>

    <!-- 加载失败 -->
    <EmptyState
      v-else-if="error"
      class="page-x"
      tone="error"
      icon="warning-o"
      title="收货地址加载失败"
      :description="error"
    >
      <button type="button" class="wg-btn wg-btn--primary" @click="loadAddresses()">
        <van-icon name="replay" /> 重新加载
      </button>
    </EmptyState>

    <!-- 空态 -->
    <EmptyState
      v-else-if="addresses.length === 0"
      class="page-x address-empty"
      icon="location-o"
      title="还没有收货地址"
      description="新增一个校园收货点，结算时就能直接选用。点位坐标为教学演示数据，用于模拟无人机航线。"
    >
      <button type="button" class="wg-btn wg-btn--primary wg-btn--lg" @click="openAdd">
        <van-icon name="plus" /> 新增收货地址
      </button>
    </EmptyState>

    <template v-else>
      <ul class="address-list page-x" aria-label="我的收货地址">
        <li v-for="address in addresses" :key="address.id" class="address-card wg-card" :class="{ 'is-default': address.isDefault }">
          <div class="address-card__head">
            <div class="address-card__who">
              <span class="address-card__avatar" aria-hidden="true">{{ initialOf(address.receiverName) }}</span>
              <strong>{{ address.receiverName }}</strong>
              <span class="address-card__phone num">{{ address.phone }}</span>
            </div>
            <span v-if="address.isDefault" class="address-card__default">
              <van-icon name="passed" /> 默认地址
            </span>
          </div>

          <p class="address-card__detail">{{ address.addressDetail }}</p>

          <p class="address-card__coord">
            <van-icon name="location-o" />
            <span class="num">演示点位 X {{ address.x }} · Y {{ address.y }}</span>
            <span class="address-card__coord-note">用于模拟无人机航线</span>
          </p>

          <div class="address-card__actions">
            <button
              v-if="!address.isDefault"
              type="button"
              class="address-action"
              :disabled="Boolean(busyKey)"
              @click="setDefault(address)"
            >
              <van-loading v-if="busyKey === `${address.id}:default`" size="13" color="currentColor" />
              <van-icon v-else name="passed" />
              <span>设为默认</span>
            </button>
            <span v-else class="address-card__spacer" aria-hidden="true"></span>

            <button type="button" class="address-action" :disabled="Boolean(busyKey)" @click="openEdit(address)">
              <van-icon name="edit" /> <span>编辑</span>
            </button>
            <button
              type="button"
              class="address-action address-action--danger"
              :disabled="Boolean(busyKey)"
              @click="removeAddress(address)"
            >
              <van-loading v-if="busyKey === `${address.id}:delete`" size="13" color="currentColor" />
              <van-icon v-else name="delete-o" />
              <span>删除</span>
            </button>
          </div>
        </li>
      </ul>

      <p class="address-tip page-x">
        <van-icon name="info-o" />
        <span>地址坐标 0–1000 为教学演示数据，不涉及真实定位；默认地址会在结算页优先选中。</span>
      </p>
    </template>

    <!-- 吸底新增 -->
    <div v-if="!loading && !error && addresses.length > 0" class="address-bar">
      <button
        type="button"
        class="wg-btn wg-btn--primary wg-btn--lg wg-btn--block"
        :disabled="maxReached"
        @click="openAdd"
      >
        <van-icon :name="maxReached ? 'warning-o' : 'plus'" />
        {{ maxReached ? '地址已达上限（20/20）' : '新增收货地址' }}
      </button>
      <p v-if="maxReached" class="address-bar__hint">删除不再使用的地址后即可继续新增</p>
    </div>

    <AddressFormPopup v-model:show="formOpen" :address="editing" @saved="onSaved" />
  </div>
</template>

<style scoped>
.address-page {
  background:
    radial-gradient(90% 26% at 50% 0%, rgba(14, 140, 130, 0.07), transparent 70%),
    var(--wg-bg);
}

.address-empty {
  padding-top: 42px;
}

.address-skeleton {
  display: flex;
  flex-direction: column;
  gap: 11px;
  padding-top: 6px;
}

.address-skeleton__card {
  height: 152px;
  border-radius: 22px;
}

.address-list {
  display: flex;
  flex-direction: column;
  gap: 11px;
  padding-top: 6px;
}

.address-card {
  padding: 13px 13px 8px;
  border-radius: 22px;
  transition:
    border-color 0.2s ease,
    box-shadow 0.2s ease;
}

.address-card.is-default {
  border-color: rgba(14, 140, 130, 0.32);
  background: linear-gradient(160deg, #f6fcfa 0%, #ffffff 44%);
}

.address-card__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.address-card__who {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
  color: var(--wg-ink);
  font-size: 13.5px;
  line-height: 1.4;
}

.address-card__avatar {
  display: inline-flex;
  flex: 0 0 28px;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border-radius: 10px;
  background: linear-gradient(140deg, #ffb27f 0%, #ef6422 100%);
  color: #ffffff;
  font-size: 12px;
  font-weight: 800;
}

.address-card__who strong {
  font-weight: 750;
}

.address-card__phone {
  color: var(--wg-muted);
  font-size: 12px;
  font-weight: 500;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.address-card__default {
  display: inline-flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 3px;
  height: 23px;
  padding: 0 7px;
  border-radius: 999px;
  background: var(--wg-primary);
  color: #ffffff;
  font-size: 9.5px;
  font-weight: 700;
  line-height: 1;
}

.address-card__default .van-icon {
  font-size: 10px;
}

.address-card__detail {
  margin-top: 8px;
  color: var(--wg-text);
  font-size: 13.5px;
  font-weight: 550;
  line-height: 1.55;
  overflow-wrap: anywhere;
}

.address-card__coord {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 6px;
  margin-top: 6px;
  color: var(--wg-muted);
  font-size: 10px;
  line-height: 1.5;
}

.address-card__coord .van-icon {
  color: var(--wg-primary);
  font-size: 12px;
}

.address-card__coord-note {
  color: var(--wg-faint);
  font-size: 9.5px;
}

.address-card__actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 2px;
  margin-top: 7px;
  padding-top: 6px;
  border-top: 1px dashed var(--wg-line);
}

.address-card__spacer {
  flex: 1;
}

.address-action {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
  min-height: 44px;
  padding: 0 11px;
  border-radius: 12px;
  color: var(--wg-text);
  font-size: 12px;
  font-weight: 600;
  line-height: 1.2;
}

.address-action .van-icon {
  font-size: 14px;
  color: var(--wg-muted);
}

.address-action:active:not(:disabled) {
  background: var(--wg-primary-mist);
}

.address-action--danger {
  color: var(--wg-danger);
}

.address-action--danger .van-icon {
  color: var(--wg-danger);
}

.address-action:disabled {
  opacity: 0.45;
}

.address-tip {
  display: flex;
  align-items: flex-start;
  gap: 5px;
  margin-top: 14px;
  color: var(--wg-faint);
  font-size: 10.5px;
  line-height: 1.6;
}

.address-tip .van-icon {
  flex: 0 0 auto;
  margin-top: 2px;
  font-size: 12px;
}

.address-bar {
  position: fixed;
  bottom: 0;
  left: 50%;
  z-index: 80;
  width: 100%;
  max-width: var(--wg-app-max);
  padding: 10px 16px calc(10px + env(safe-area-inset-bottom));
  border-top: 1px solid rgba(16, 73, 67, 0.08);
  background: rgba(255, 255, 255, 0.96);
  box-shadow: 0 -14px 30px -24px rgba(5, 54, 50, 0.4);
  -webkit-backdrop-filter: blur(16px);
  backdrop-filter: blur(16px);
  transform: translateX(-50%);
}

.address-bar__hint {
  margin-top: 5px;
  color: var(--wg-muted);
  font-size: 10.5px;
  line-height: 1.4;
  text-align: center;
}
</style>
