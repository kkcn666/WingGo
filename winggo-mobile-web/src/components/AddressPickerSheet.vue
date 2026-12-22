<script setup lang="ts">
import { computed } from 'vue'
import type { AddressVO } from '@/types/api'
import BottomSheet from './BottomSheet.vue'

/** 结算页收货地址选择弹层：单选、默认标识、新增与前往管理。 */
const props = withDefaults(
  defineProps<{
    show: boolean
    addresses: AddressVO[]
    selectedId: number | null
    loading?: boolean
  }>(),
  { loading: false },
)

const emit = defineEmits<{
  'update:show': [value: boolean]
  select: [address: AddressVO]
  add: []
  manage: []
}>()

const visible = computed({
  get: () => props.show,
  set: (value: boolean) => emit('update:show', value),
})

function choose(address: AddressVO): void {
  emit('select', address)
  visible.value = false
}

function onAdd(): void {
  emit('add')
}

function onManage(): void {
  emit('manage')
}
</script>

<template>
  <BottomSheet v-model:show="visible" title="选择收货地址" subtitle="选择后将用于本次无人机配送">
    <div v-if="props.loading && props.addresses.length === 0" class="picker-skeleton" aria-hidden="true">
      <div class="sk picker-skeleton__item"></div>
      <div class="sk picker-skeleton__item"></div>
    </div>

    <div v-else-if="props.addresses.length === 0" class="picker-empty">
      <span class="picker-empty__icon"><van-icon name="location-o" /></span>
      <p class="picker-empty__title">还没有收货地址</p>
      <p class="picker-empty__desc">新增一个收货点，让无人机知道该把餐品送到哪里。</p>
      <button type="button" class="wg-btn wg-btn--primary wg-btn--sm" @click="onAdd">
        <van-icon name="plus" /> 新增收货地址
      </button>
    </div>

    <ul v-else class="picker-list">
      <li v-for="address in props.addresses" :key="address.id">
        <button
          type="button"
          class="picker-address"
          :class="{ 'is-selected': props.selectedId === address.id }"
          role="radio"
          :aria-checked="props.selectedId === address.id"
          @click="choose(address)"
        >
          <span class="picker-address__radio" aria-hidden="true"><i></i></span>
          <span class="picker-address__body">
            <span class="picker-address__line">
              <strong>{{ address.receiverName }}</strong>
              <span class="num">{{ address.phone }}</span>
              <span v-if="address.isDefault" class="picker-address__default">默认</span>
            </span>
            <span class="picker-address__detail">{{ address.addressDetail }}</span>
            <span class="picker-address__coord num">演示点位 X {{ address.x }} · Y {{ address.y }}</span>
          </span>
        </button>
      </li>
    </ul>

    <template #footer>
      <button type="button" class="wg-btn wg-btn--soft" @click="onAdd">
        <van-icon name="plus" /> 新增地址
      </button>
      <button type="button" class="wg-btn wg-btn--ghost" @click="onManage">
        <van-icon name="setting-o" /> 管理地址
      </button>
    </template>
  </BottomSheet>
</template>

<style scoped>
.picker-skeleton {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 4px 0 8px;
}

.picker-skeleton__item {
  height: 84px;
  border-radius: 16px;
}

.picker-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 22px 12px 18px;
  text-align: center;
}

.picker-empty__icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 56px;
  height: 56px;
  margin-bottom: 10px;
  border-radius: 19px;
  background: var(--wg-primary-mist);
  color: var(--wg-primary);
  font-size: 26px;
}

.picker-empty__title {
  color: var(--wg-ink);
  font-size: 15px;
  font-weight: 750;
}

.picker-empty__desc {
  margin: 4px 0 14px;
  color: var(--wg-muted);
  font-size: 12px;
  line-height: 1.6;
}

.picker-list {
  display: flex;
  flex-direction: column;
  gap: 9px;
  padding-bottom: 2px;
}

.picker-address {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  width: 100%;
  padding: 12px;
  border: 1.5px solid var(--wg-line);
  border-radius: 16px;
  background: #fbfcfc;
  text-align: left;
  transition:
    border-color 0.18s ease,
    background-color 0.18s ease;
}

.picker-address.is-selected {
  border-color: var(--wg-primary);
  background: var(--wg-primary-mist);
}

.picker-address__radio {
  display: inline-flex;
  flex: 0 0 20px;
  align-items: center;
  justify-content: center;
  width: 20px;
  height: 20px;
  margin-top: 1px;
  border: 1.8px solid rgba(16, 73, 67, 0.24);
  border-radius: 50%;
  background: #ffffff;
  transition: border-color 0.18s ease;
}

.picker-address__radio i {
  width: 10px;
  height: 10px;
  border-radius: 50%;
  background: transparent;
  transition: background-color 0.18s ease;
}

.picker-address.is-selected .picker-address__radio {
  border-color: var(--wg-primary);
}

.picker-address.is-selected .picker-address__radio i {
  background: var(--wg-primary);
}

.picker-address__body {
  display: flex;
  flex: 1;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
}

.picker-address__line {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 8px;
  color: var(--wg-ink);
  font-size: 13.5px;
  line-height: 1.4;
}

.picker-address__line strong {
  font-weight: 700;
}

.picker-address__line .num {
  color: var(--wg-text);
  font-size: 12px;
}

.picker-address__default {
  display: inline-flex;
  align-items: center;
  height: 19px;
  padding: 0 6px;
  border-radius: 999px;
  background: var(--wg-primary);
  color: #ffffff;
  font-size: 9.5px;
  font-weight: 700;
  line-height: 1;
}

.picker-address__detail {
  color: var(--wg-text);
  font-size: 12.5px;
  line-height: 1.55;
  overflow-wrap: anywhere;
}

.picker-address__coord {
  color: var(--wg-faint);
  font-size: 10px;
  line-height: 1.4;
}
</style>
