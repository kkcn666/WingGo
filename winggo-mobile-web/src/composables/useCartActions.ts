import { showConfirmDialog, showSuccessToast, showToast } from 'vant'
import { CART_MAX_QUANTITY, useCartStore } from '@/stores/cart'
import type { CartDish } from '@/stores/cart'

/**
 * 统一加购入口（首页快捷加购 / 菜品详情共用）：
 * - 单商家规则：若购物车已有其它商家的餐品，先弹 Dialog 确认「清空并添加」；
 * - 达到单品上限 99 时给出提示；
 * - 成功后 Toast 并更新角标（角标来自 cart.totalCount）。
 * @returns 是否成功加入购物车
 */
export async function addDishToCart(dish: CartDish, quantity = 1): Promise<boolean> {
  const cart = useCartStore()
  let result = cart.addItem(dish, quantity)

  if (!result.ok && result.reason === 'conflict') {
    try {
      await showConfirmDialog({
        title: '切换商家？',
        message: `购物车中已有「${cart.merchantName}」的餐品。\n一次只能结算一个商家，切换后将清空原购物车并添加「${dish.name}」。`,
        confirmButtonText: '清空并添加',
        cancelButtonText: '再想想',
        confirmButtonColor: '#0E8C82',
      })
    } catch {
      return false
    }
    result = cart.addItem(dish, quantity, { replace: true })
  }

  if (result.ok) {
    showSuccessToast('已加入购物车')
    return true
  }
  if (result.reason === 'max') {
    showToast(`单个菜品最多添加 ${CART_MAX_QUANTITY} 份`)
  }
  return false
}
