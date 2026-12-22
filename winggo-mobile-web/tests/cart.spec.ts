import { beforeEach, describe, expect, it } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import {
  CART_MAX_QUANTITY,
  CART_STORAGE_KEY,
  loadPersistedCart,
  sanitizeCartItems,
  useCartStore,
} from '@/stores/cart'
import type { CartDish } from '@/stores/cart'

function dish(overrides: Partial<CartDish> = {}): CartDish {
  return {
    id: 1,
    merchantId: 1,
    merchantName: '云栈轻食·东区店',
    name: '香煎鸡胸能量碗',
    description: '嫩煎鸡胸、糙米、时蔬与溏心蛋',
    categoryName: '能量碗',
    imageUrl: '/images/dish-01.svg',
    price: 26.8,
    weightGrams: 650,
    ...overrides,
  }
}

function freshCart() {
  setActivePinia(createPinia())
  return useCartStore()
}

beforeEach(() => {
  localStorage.clear()
  sessionStorage.clear()
  setActivePinia(createPinia())
})

describe('购物车 Store：加购与单商家规则', () => {
  it('加购同一菜品会合并数量，并默认选中', () => {
    const cart = freshCart()
    const first = cart.addItem(dish(), 2)
    expect(first).toEqual({ ok: true, quantity: 2 })
    expect(cart.items).toHaveLength(1)
    expect(cart.items[0].selected).toBe(true)

    const second = cart.addItem(dish(), 3)
    expect(second).toEqual({ ok: true, quantity: 5 })
    expect(cart.items).toHaveLength(1)
    expect(cart.items[0].quantity).toBe(5)
    expect(cart.totalCount).toBe(5)
    expect(cart.merchantId).toBe(1)
    expect(cart.merchantName).toBe('云栈轻食·东区店')
  })

  it('加购其它商家时返回 conflict，不清空原购物车', () => {
    const cart = freshCart()
    cart.addItem(dish(), 1)
    const other = dish({ id: 10, merchantId: 2, merchantName: '巷口热卤·西区店', name: '招牌卤鸡腿', price: 15 })
    const result = cart.addItem(other, 1)
    expect(result.ok).toBe(false)
    expect(result.reason).toBe('conflict')
    expect(cart.items).toHaveLength(1)
    expect(cart.items[0].dishId).toBe(1)
    expect(cart.merchantId).toBe(1)
  })

  it('确认切换商家（replace=true）后清空原购物车并添加新商家菜品', () => {
    const cart = freshCart()
    cart.addItem(dish(), 2)
    const other = dish({ id: 10, merchantId: 2, merchantName: '巷口热卤·西区店', name: '招牌卤鸡腿', price: 15 })
    const result = cart.addItem(other, 3, { replace: true })
    expect(result).toEqual({ ok: true, quantity: 3 })
    expect(cart.items).toHaveLength(1)
    expect(cart.items[0].dishId).toBe(10)
    expect(cart.merchantId).toBe(2)
    expect(cart.merchantName).toBe('巷口热卤·西区店')
    expect(cart.totalCount).toBe(3)
    // 同一商家继续加购不会触发 conflict
    expect(cart.addItem(dish({ id: 11, merchantId: 2, merchantName: '巷口热卤·西区店', name: '卤豆干', price: 6 })).ok).toBe(true)
    expect(cart.items).toHaveLength(2)
  })

  it('单菜品数量封顶 99：新增加购夹取到 99，已满时返回 max', () => {
    const cart = freshCart()
    expect(cart.addItem(dish(), 150)).toEqual({ ok: true, quantity: CART_MAX_QUANTITY })
    expect(cart.items[0].quantity).toBe(99)

    const capped = cart.addItem(dish(), 1)
    expect(capped).toEqual({ ok: false, reason: 'max', quantity: 99 })
    expect(cart.items[0].quantity).toBe(99)

    cart.clear()
    cart.addItem(dish(), 90)
    expect(cart.addItem(dish(), 20)).toEqual({ ok: true, quantity: 99 })
  })
})

describe('购物车 Store：数量 / 选择 / 金额计算', () => {
  it('金额按整数分累加，避免 0.1 + 0.2 浮点误差', () => {
    const cart = freshCart()
    cart.addItem(dish({ id: 1, name: 'A', price: 0.1, weightGrams: 100 }), 1)
    cart.addItem(dish({ id: 2, name: 'B', price: 0.2, weightGrams: 100 }), 1)
    expect(cart.selectedAmount).toBe(0.3)
    expect(cart.selectedCount).toBe(2)
    expect(cart.totalCount).toBe(2)
  })

  it('取消勾选后只统计选中商品，全选 / 半选状态正确', () => {
    const cart = freshCart()
    cart.addItem(dish({ id: 1, price: 26.8, weightGrams: 650 }), 2)
    cart.addItem(dish({ id: 3, price: 22.5, weightGrams: 520 }), 1)
    expect(cart.allSelected).toBe(true)
    expect(cart.someSelected).toBe(true)
    expect(cart.selectedAmount).toBe(76.1)

    cart.toggleItem(1)
    expect(cart.allSelected).toBe(false)
    expect(cart.someSelected).toBe(true)
    expect(cart.selectedItems.map((item) => item.dishId)).toEqual([3])
    expect(cart.selectedCount).toBe(1)
    expect(cart.selectedAmount).toBe(22.5)

    cart.setAllSelected(true)
    expect(cart.allSelected).toBe(true)
    cart.toggleAll()
    expect(cart.allSelected).toBe(false)
    expect(cart.selectedCount).toBe(0)
    expect(cart.selectedAmount).toBe(0)

    cart.toggleAll()
    expect(cart.selectedCount).toBe(3)
    expect(cart.selectedAmount).toBe(76.1)
  })

  it('setQuantity 会夹取到 1–99，未知菜品返回 0 且不改动', () => {
    const cart = freshCart()
    cart.addItem(dish(), 1)
    expect(cart.setQuantity(1, 0)).toBe(1)
    expect(cart.setQuantity(1, -5)).toBe(1)
    expect(cart.setQuantity(1, 120)).toBe(99)
    expect(cart.items[0].quantity).toBe(99)
    expect(cart.setQuantity(999, 3)).toBe(0)
    expect(cart.items).toHaveLength(1)
  })

  it('removeItem / removeItems 只移除指定菜品，未结算商品保留', () => {
    const cart = freshCart()
    cart.addItem(dish({ id: 1, price: 26.8 }), 1)
    cart.addItem(dish({ id: 3, price: 22.5 }), 1)
    cart.addItem(dish({ id: 4, price: 19.8 }), 1)
    cart.toggleItem(4, false)

    cart.removeItems([1, 3])
    expect(cart.items.map((item) => item.dishId)).toEqual([4])
    expect(cart.items[0].selected).toBe(false)
    expect(cart.totalCount).toBe(1)

    cart.removeItem(4)
    expect(cart.isEmpty).toBe(true)
    expect(cart.merchantId).toBeNull()
  })

  it('重复加购会刷新菜品快照（价格 / 名称 / 图片）', () => {
    const cart = freshCart()
    cart.addItem(dish({ price: 26.8 }), 1)
    cart.addItem(dish({ price: 28, name: '香煎鸡胸能量碗（升级）', imageUrl: '/images/dish-02.svg' }), 1)
    expect(cart.items[0].price).toBe(28)
    expect(cart.items[0].name).toBe('香煎鸡胸能量碗（升级）')
    expect(cart.items[0].imageUrl).toBe('/images/dish-02.svg')
    expect(cart.items[0].quantity).toBe(2)
    expect(cart.selectedAmount).toBe(56)
  })
})

describe('购物车持久化（localStorage）与数据清洗', () => {
  it('每次变更都会写入 localStorage，新 Store 可恢复（含勾选状态与数量）', () => {
    const cart = freshCart()
    cart.addItem(dish({ id: 1, price: 26.8 }), 2)
    cart.addItem(dish({ id: 3, price: 22.5 }), 1)
    cart.toggleItem(3, false)

    const raw = localStorage.getItem(CART_STORAGE_KEY)
    expect(raw).toBeTruthy()
    const parsed = JSON.parse(raw as string) as { version: number; items: Array<{ dishId: number; quantity: number }> }
    expect(parsed.version).toBe(1)
    expect(parsed.items).toHaveLength(2)

    const restored = freshCart()
    expect(restored.items).toHaveLength(2)
    expect(restored.items[0].quantity).toBe(2)
    expect(restored.items[1].selected).toBe(false)
    expect(restored.selectedAmount).toBe(53.6)
    expect(restored.totalCount).toBe(3)
  })

  it('损坏的 JSON / 非法结构返回空购物车而不抛错', () => {
    localStorage.setItem(CART_STORAGE_KEY, '{not-json')
    expect(loadPersistedCart()).toEqual([])
    localStorage.setItem(CART_STORAGE_KEY, JSON.stringify({ version: 1, items: 'oops' }))
    expect(loadPersistedCart()).toEqual([])
    const cart = freshCart()
    expect(cart.isEmpty).toBe(true)
  })

  it('清洗持久化数据：丢弃非法项、裁剪数量、合并重复、单商家只保留第一个商家', () => {
    const cleaned = sanitizeCartItems([
      { dishId: 1, merchantId: 1, merchantName: '甲', name: 'A', price: 10, weightGrams: 100, quantity: 500, selected: true },
      { dishId: 1, merchantId: 1, merchantName: '甲', name: 'A', price: 10, weightGrams: 100, quantity: 2, selected: true },
      { dishId: 2, merchantId: 2, merchantName: '乙', name: 'B', price: 8, weightGrams: 100, quantity: 1, selected: true },
      { dishId: 'bad', merchantId: 1, name: 'C', price: 8, quantity: 1 },
      { dishId: 3, merchantId: 1, merchantName: '甲', name: 'C', price: -1, quantity: 1 },
      { dishId: 4, merchantId: 1, merchantName: '甲', name: 'D', price: 5, quantity: 0 },
      { dishId: 5, merchantId: 1, merchantName: '甲', name: 'E', price: 5, weightGrams: 100, quantity: 3 },
    ])
    expect(cleaned.map((item) => item.dishId)).toEqual([1, 5])
    expect(cleaned[0].quantity).toBe(99)
    expect(cleaned[0].merchantId).toBe(1)
    expect(cleaned[1].quantity).toBe(3)
    expect(cleaned[1].selected).toBe(true) // 缺省 selected 视为选中
  })

  it('clear 之后刷新不再恢复旧数据', () => {
    const cart = freshCart()
    cart.addItem(dish(), 2)
    cart.clear()
    expect(JSON.parse(localStorage.getItem(CART_STORAGE_KEY) as string).items).toEqual([])
    const restored = freshCart()
    expect(restored.isEmpty).toBe(true)
  })
})
