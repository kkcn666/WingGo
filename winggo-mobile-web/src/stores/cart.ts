import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { toCents } from '@/utils/format'

/** 购物车 localStorage 键（带版本号，便于将来结构迁移）。 */
export const CART_STORAGE_KEY = 'winggo_mobile_cart_v1'
export const CART_MAX_QUANTITY = 99

/** 加入购物车所需的最小菜品字段（DishVO 结构可直接传入）。 */
export interface CartDish {
  id: number
  merchantId: number
  merchantName: string
  name: string
  description?: string
  categoryName?: string
  imageUrl?: string | null
  price: number
  weightGrams: number
}

export interface CartItem {
  dishId: number
  merchantId: number
  merchantName: string
  name: string
  description: string
  categoryName: string
  imageUrl: string | null
  price: number
  weightGrams: number
  quantity: number
  selected: boolean
}

export interface AddCartResult {
  ok: boolean
  /** conflict：购物车已有其它商家的餐品；max：已达单品上限 99。 */
  reason?: 'conflict' | 'max'
  quantity: number
}

export interface CartPersistedShape {
  version: number
  items: CartItem[]
}

function snapshotOf(dish: CartDish): Omit<CartItem, 'quantity' | 'selected'> {
  return {
    dishId: Number(dish.id),
    merchantId: Number(dish.merchantId),
    merchantName: dish.merchantName || '商家',
    name: dish.name,
    description: dish.description ?? '',
    categoryName: dish.categoryName ?? '',
    imageUrl: dish.imageUrl ?? null,
    price: Number(dish.price),
    weightGrams: Number(dish.weightGrams) || 0,
  }
}

/** 校验并清洗持久化数据，保证单商家、数量 1–99、无重复菜品。 */
export function sanitizeCartItems(raw: unknown): CartItem[] {
  if (!Array.isArray(raw)) return []
  const result: CartItem[] = []
  for (const entry of raw) {
    if (!entry || typeof entry !== 'object') continue
    const candidate = entry as Record<string, unknown>
    const dishId = Number(candidate.dishId)
    const merchantId = Number(candidate.merchantId)
    const price = Number(candidate.price)
    const weightGrams = Number(candidate.weightGrams)
    const quantityRaw = Math.floor(Number(candidate.quantity))
    if (!Number.isInteger(dishId) || dishId <= 0) continue
    if (!Number.isInteger(merchantId) || merchantId <= 0) continue
    if (!Number.isFinite(price) || price < 0) continue
    if (!Number.isFinite(quantityRaw) || quantityRaw < 1) continue
    if (result.length > 0 && result[0].merchantId !== merchantId) continue // 单商家规则：丢弃其它商家残留
    const quantity = Math.min(CART_MAX_QUANTITY, quantityRaw)
    const existing = result.find((item) => item.dishId === dishId)
    if (existing) {
      existing.quantity = Math.min(CART_MAX_QUANTITY, existing.quantity + quantity)
      continue
    }
    result.push({
      dishId,
      merchantId,
      merchantName: typeof candidate.merchantName === 'string' && candidate.merchantName ? candidate.merchantName : '商家',
      name: typeof candidate.name === 'string' && candidate.name ? candidate.name : `菜品 #${dishId}`,
      description: typeof candidate.description === 'string' ? candidate.description : '',
      categoryName: typeof candidate.categoryName === 'string' ? candidate.categoryName : '',
      imageUrl: typeof candidate.imageUrl === 'string' ? candidate.imageUrl : null,
      price,
      weightGrams: Number.isFinite(weightGrams) && weightGrams >= 0 ? weightGrams : 0,
      quantity,
      selected: candidate.selected !== false,
    })
  }
  return result
}

export function loadPersistedCart(): CartItem[] {
  try {
    if (typeof localStorage === 'undefined') return []
    const raw = localStorage.getItem(CART_STORAGE_KEY)
    if (!raw) return []
    const parsed = JSON.parse(raw) as Partial<CartPersistedShape> | unknown[]
    const items = Array.isArray(parsed) ? parsed : (parsed as Partial<CartPersistedShape>)?.items
    return sanitizeCartItems(items)
  } catch {
    return []
  }
}

/**
 * 购物车（Pinia + localStorage）。
 * 规则：一次只结算一个商家；切换商家由调用方确认后传 replace=true；
 * 每个菜品最多 99 份；仅有 selected=true 的商品会进入结算。
 */
export const useCartStore = defineStore('cart', () => {
  const items = ref<CartItem[]>(loadPersistedCart())

  const merchantId = computed<number | null>(() => items.value[0]?.merchantId ?? null)
  const merchantName = computed<string>(() => items.value[0]?.merchantName ?? '')
  const isEmpty = computed(() => items.value.length === 0)
  const totalCount = computed(() => items.value.reduce((sum, item) => sum + item.quantity, 0))

  const selectedItems = computed(() => items.value.filter((item) => item.selected))
  const selectedCount = computed(() => selectedItems.value.reduce((sum, item) => sum + item.quantity, 0))
  /** 用整数分累加后转元，避免 0.1 + 0.2 浮点误差。 */
  const selectedAmount = computed(
    () => selectedItems.value.reduce((sum, item) => sum + toCents(item.price) * item.quantity, 0) / 100,
  )
  const allSelected = computed(() => items.value.length > 0 && items.value.every((item) => item.selected))
  const someSelected = computed(() => items.value.some((item) => item.selected))

  function persist(): void {
    try {
      if (typeof localStorage === 'undefined') return
      const payload: CartPersistedShape = { version: 1, items: items.value }
      localStorage.setItem(CART_STORAGE_KEY, JSON.stringify(payload))
    } catch {
      /* 存储不可用时退化为内存购物车 */
    }
  }

  function quantityOf(dishId: number): number {
    return items.value.find((item) => item.dishId === dishId)?.quantity ?? 0
  }

  /**
   * 加购。若购物车属于其它商家：默认返回 conflict，由 UI 弹确认；确认后传 replace=true 清空再加。
   */
  function addItem(dish: CartDish, quantity = 1, options: { replace?: boolean } = {}): AddCartResult {
    const qty = Math.max(1, Math.min(CART_MAX_QUANTITY, Math.floor(Number(quantity) || 1)))
    const currentMerchantId = items.value[0]?.merchantId ?? null

    if (items.value.length > 0 && currentMerchantId !== Number(dish.merchantId)) {
      if (!options.replace) {
        return { ok: false, reason: 'conflict', quantity: quantityOf(Number(dish.id)) }
      }
      items.value = []
    }

    const current = items.value.find((item) => item.dishId === Number(dish.id))
    if (current) {
      const next = Math.min(CART_MAX_QUANTITY, current.quantity + qty)
      if (next === current.quantity) return { ok: false, reason: 'max', quantity: current.quantity }
      // 用最新菜品快照刷新名称/价格/图片等（加入时以最新公开菜单为准；最终金额仍由服务端重算）
      Object.assign(current, snapshotOf(dish), { quantity: next, selected: true })
      persist()
      return { ok: true, quantity: next }
    }

    items.value.push({ ...snapshotOf(dish), quantity: qty, selected: true })
    persist()
    return { ok: true, quantity: qty }
  }

  /** 设置数量并夹取到 1–99，返回实际值。 */
  function setQuantity(dishId: number, quantity: number): number {
    const item = items.value.find((entry) => entry.dishId === dishId)
    if (!item) return 0
    const next = Math.min(CART_MAX_QUANTITY, Math.max(1, Math.floor(Number(quantity) || 1)))
    if (next !== item.quantity) {
      item.quantity = next
      persist()
    }
    return next
  }

  function removeItem(dishId: number): void {
    const next = items.value.filter((item) => item.dishId !== dishId)
    if (next.length === items.value.length) return
    items.value = next
    persist()
  }

  /** 订单创建成功后，仅移除已结算（选中并提交）的商品，未选中的商品保留。 */
  function removeItems(dishIds: number[]): void {
    const removing = new Set(dishIds)
    const next = items.value.filter((item) => !removing.has(item.dishId))
    if (next.length === items.value.length) return
    items.value = next
    persist()
  }

  function toggleItem(dishId: number, selected?: boolean): void {
    const item = items.value.find((entry) => entry.dishId === dishId)
    if (!item) return
    const next = selected ?? !item.selected
    if (next === item.selected) return
    item.selected = next
    persist()
  }

  function setAllSelected(selected: boolean): void {
    if (items.value.length === 0) return
    for (const item of items.value) item.selected = selected
    persist()
  }

  function toggleAll(): void {
    setAllSelected(!allSelected.value)
  }

  function clear(): void {
    if (items.value.length === 0) return
    items.value = []
    persist()
  }

  return {
    items,
    merchantId,
    merchantName,
    isEmpty,
    totalCount,
    selectedItems,
    selectedCount,
    selectedAmount,
    allSelected,
    someSelected,
    quantityOf,
    addItem,
    setQuantity,
    removeItem,
    removeItems,
    toggleItem,
    setAllSelected,
    toggleAll,
    clear,
  }
})
