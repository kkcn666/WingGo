/**
 * 结算幂等 requestId 管理：
 * - 同一份「结算意图」（商品+数量、地址、备注）复用同一 requestId；
 *   网络超时 / 重复点击重试时，后端按契约返回已创建订单，不会重复建单。
 * - 修改任一结算要素后自动生成新的 requestId。
 * - 使用 sessionStorage 保存，刷新页面后同一份结算意图仍幂等。
 */

export const CHECKOUT_REQUEST_KEY = 'winggo_checkout_request_v1'
export const REQUEST_ID_MAX_LENGTH = 64

export interface CheckoutRequestRecord {
  signature: string
  id: string
}

/** 生成 ≤64 字符的请求幂等号。优先使用 crypto.randomUUID（安全上下文）。 */
export function generateRequestId(): string {
  try {
    if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
      return `wg-${crypto.randomUUID()}`
    }
  } catch {
    /* 忽略，降级 */
  }
  const random = Math.random().toString(36).slice(2, 12)
  return `wg-${Date.now().toString(36)}-${random}`
}

function storage(): Storage | null {
  try {
    return typeof sessionStorage === 'undefined' ? null : sessionStorage
  } catch {
    return null
  }
}

export function readCheckoutRequest(): CheckoutRequestRecord | null {
  const store = storage()
  if (!store) return null
  try {
    const raw = store.getItem(CHECKOUT_REQUEST_KEY)
    if (!raw) return null
    const parsed = JSON.parse(raw) as Partial<CheckoutRequestRecord>
    if (
      parsed &&
      typeof parsed.signature === 'string' &&
      typeof parsed.id === 'string' &&
      parsed.id.length > 0 &&
      parsed.id.length <= REQUEST_ID_MAX_LENGTH
    ) {
      return { signature: parsed.signature, id: parsed.id }
    }
  } catch {
    /* 损坏数据忽略 */
  }
  return null
}

export function writeCheckoutRequest(signature: string, id: string): void {
  const store = storage()
  if (!store) return
  try {
    store.setItem(CHECKOUT_REQUEST_KEY, JSON.stringify({ signature, id } satisfies CheckoutRequestRecord))
  } catch {
    /* ignore */
  }
}

export function clearCheckoutRequest(): void {
  const store = storage()
  if (!store) return
  try {
    store.removeItem(CHECKOUT_REQUEST_KEY)
  } catch {
    /* ignore */
  }
}

/**
 * 针对当前结算意图取得 requestId：意图一致则复用，否则新建并落盘。
 * @param signature 结算意图签名（商品+数量+地址+备注）
 */
export function ensureCheckoutRequestId(signature: string): string {
  const existing = readCheckoutRequest()
  if (existing && existing.signature === signature) return existing.id
  const id = generateRequestId()
  writeCheckoutRequest(signature, id)
  return id
}
