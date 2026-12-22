/** 金额 / 时间 / 重量 / 手机号等展示格式化工具（纯函数，可单测）。 */

export function toNumber(value: unknown, fallback = 0): number {
  if (typeof value === 'number') return Number.isFinite(value) ? value : fallback
  if (typeof value === 'string' && value.trim() !== '') {
    const parsed = Number(value)
    return Number.isFinite(parsed) ? parsed : fallback
  }
  return fallback
}

/** 转为整数分，避免浮点累加误差。 */
export function toCents(value: unknown): number {
  return Math.round(toNumber(value) * 100)
}

/** 两位小数 + 千分位数字，例如 1234.5 -> 1,234.50 */
export function formatNumber(value: unknown): string {
  const num = toNumber(value)
  const negative = num < 0
  const fixed = Math.abs(num).toFixed(2)
  const [intPart, decPart] = fixed.split('.')
  const intFormatted = intPart.replace(/\B(?=(\d{3})+(?!\d))/g, ',')
  return `${negative ? '-' : ''}${intFormatted}.${decPart}`
}

/** 人民币展示，例如 ¥26.80；金额一律以后端返回为准。 */
export function formatMoney(value: unknown, withSymbol = true): string {
  return `${withSymbol ? '¥' : ''}${formatNumber(value)}`
}

/** 650 -> 650g；1800 -> 1.8kg */
export function formatWeight(grams: unknown): string {
  const g = Math.max(0, toNumber(grams))
  if (g >= 1000) {
    const kg = (g / 1000).toFixed(2).replace(/\.?0+$/, '')
    return `${kg}kg`
  }
  return `${Math.round(g)}g`
}

export interface ParsedTime {
  year: string
  month: string
  day: string
  hour: string
  minute: string
  second: string
}

/** 解析后端 `yyyy-MM-dd HH:mm:ss` / `yyyy-MM-dd` 字符串（不做时区转换，上海本地时间）。 */
export function parseDateTime(input?: string | null): ParsedTime | null {
  if (!input) return null
  const matched = /^(\d{4})-(\d{2})-(\d{2})(?:[ T](\d{2}):(\d{2})(?::(\d{2}))?)?/.exec(String(input).trim())
  if (!matched) return null
  return {
    year: matched[1],
    month: matched[2],
    day: matched[3],
    hour: matched[4] ?? '',
    minute: matched[5] ?? '',
    second: matched[6] ?? '00',
  }
}

/** 2026-12-20 19:00 */
export function formatDateTime(input?: string | null, fallback = '—'): string {
  const p = parseDateTime(input)
  if (!p) return fallback
  if (!p.hour) return `${p.year}-${p.month}-${p.day}`
  return `${p.year}-${p.month}-${p.day} ${p.hour}:${p.minute}`
}

/** 12-20 19:00 */
export function formatShortDateTime(input?: string | null, fallback = '—'): string {
  const p = parseDateTime(input)
  if (!p) return fallback
  if (!p.hour) return `${p.month}-${p.day}`
  return `${p.month}-${p.day} ${p.hour}:${p.minute}`
}

/** 19:00（可选带秒，用于「最近同步」）。 */
export function formatClock(input?: string | null, withSeconds = false, fallback = '—'): string {
  const p = parseDateTime(input)
  if (!p || !p.hour) return fallback
  return withSeconds ? `${p.hour}:${p.minute}:${p.second}` : `${p.hour}:${p.minute}`
}

/** 12-20 */
export function formatMonthDay(input?: string | null, fallback = '—'): string {
  const p = parseDateTime(input)
  return p ? `${p.month}-${p.day}` : fallback
}

/** 手机号脱敏：优先使用后端 maskedPhone，本函数只做兜底。 */
export function maskPhone(phone?: string | null): string {
  if (!phone) return '—'
  const digits = String(phone).replace(/\D/g, '')
  if (digits.length < 7) return String(phone)
  return `${digits.slice(0, 3)}****${digits.slice(-4)}`
}

/** 128 -> 128；12800 -> 1.3万 */
export function formatSales(count: unknown): string {
  const n = Math.max(0, Math.round(toNumber(count)))
  if (n >= 10000) return `${(n / 10000).toFixed(1).replace(/\.0$/, '')}万`
  return String(n)
}

/** 商家评分：4.8 / 暂无评分 */
export function formatRating(value: unknown): string {
  const n = toNumber(value)
  return n > 0 ? n.toFixed(1) : '暂无'
}

export function clamp(value: number, min: number, max: number): number {
  return Math.min(max, Math.max(min, value))
}

/** 四舍五入保留两位（用于坐标）。 */
export function round2(value: unknown): number {
  const n = toNumber(value)
  return Math.round((n + Number.EPSILON) * 100) / 100
}

export function displayText(value?: string | null, fallback = '—'): string {
  const text = value?.trim()
  return text ? text : fallback
}

/** 头像占位字符：取昵称/用户名首字符。 */
export function initialOf(name?: string | null): string {
  const text = (name ?? '').trim()
  return text ? text.slice(0, 1).toUpperCase() : '翼'
}

/** 角色中文兜底。 */
export function roleLabel(role?: string | null): string {
  switch (role) {
    case 'CUSTOMER':
      return '消费者'
    case 'MERCHANT':
      return '商家'
    case 'ADMIN':
      return '平台管理员'
    default:
      return '用户'
  }
}
