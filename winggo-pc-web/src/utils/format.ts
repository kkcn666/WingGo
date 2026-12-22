/**
 * 展示格式化工具：金额、重量、时间、等待时长。
 * 契约时间格式为 Asia/Shanghai 的 `yyyy-MM-dd HH:mm:ss`；所有解析均按 +08:00 处理，避免浏览器时区差异。
 */

export type DateTimeStyle = 'full' | 'minute' | 'short' | 'date' | 'time' | 'clock' | 'monthDay'

const SHANGHAI_TIME_ZONE = 'Asia/Shanghai'

interface DateParts {
  year: string
  month: string
  day: string
  hour: string
  minute: string
  second: string
}

const partsFormatter = new Intl.DateTimeFormat('en-GB', {
  timeZone: SHANGHAI_TIME_ZONE,
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
  second: '2-digit',
  hourCycle: 'h23',
})

const weekdayFormatter = new Intl.DateTimeFormat('zh-CN', {
  timeZone: SHANGHAI_TIME_ZONE,
  weekday: 'short',
})

function shanghaiParts(date: Date): DateParts {
  const map: Record<string, string> = {}
  for (const part of partsFormatter.formatToParts(date)) {
    if (part.type !== 'literal') map[part.type] = part.value
  }
  const hour = map.hour === '24' ? '00' : map.hour
  return {
    year: map.year,
    month: map.month,
    day: map.day,
    hour,
    minute: map.minute,
    second: map.second,
  }
}

/**
 * 解析后端时间：
 * - `yyyy-MM-dd HH:mm:ss` / `yyyy-MM-dd HH:mm` / `yyyy-MM-dd` 视为上海时间 (+08:00)
 * - 其他字符串按 ISO / 本地可解析格式兜底
 */
export function parseServerTime(value?: string | number | Date | null): Date | null {
  if (value === null || value === undefined || value === '') return null
  if (value instanceof Date) return Number.isNaN(value.getTime()) ? null : value
  if (typeof value === 'number') {
    const date = new Date(value)
    return Number.isNaN(date.getTime()) ? null : date
  }
  const text = String(value).trim()
  if (!text) return null
  const plain = text.match(/^(\d{4})-(\d{2})-(\d{2})(?:[ T](\d{2}):(\d{2})(?::(\d{2}))?)?$/)
  if (plain) {
    const iso = `${plain[1]}-${plain[2]}-${plain[3]}T${plain[4] ?? '00'}:${plain[5] ?? '00'}:${plain[6] ?? '00'}+08:00`
    const date = new Date(iso)
    return Number.isNaN(date.getTime()) ? null : date
  }
  const date = new Date(text)
  return Number.isNaN(date.getTime()) ? null : date
}

/** 将时间格式化为上海时区展示文本；无值或非法值返回 fallback */
export function formatDateTime(value?: string | number | Date | null, style: DateTimeStyle = 'minute', fallback = '—'): string {
  if (value === null || value === undefined || value === '') return fallback
  const date = parseServerTime(value)
  if (!date) return fallback
  const p = shanghaiParts(date)
  switch (style) {
    case 'full':
      return `${p.year}-${p.month}-${p.day} ${p.hour}:${p.minute}:${p.second}`
    case 'short':
      return `${p.month}-${p.day} ${p.hour}:${p.minute}`
    case 'date':
      return `${p.year}-${p.month}-${p.day}`
    case 'time':
      return `${p.hour}:${p.minute}:${p.second}`
    case 'clock':
      return `${p.hour}:${p.minute}`
    case 'monthDay':
      return `${p.month}-${p.day}`
    case 'minute':
    default:
      return `${p.year}-${p.month}-${p.day} ${p.hour}:${p.minute}`
  }
}

/** 取时间的 HH:mm 部分，用于“更新于 20:05:31”之类短标签 */
export function formatHms(value?: string | number | Date | null, fallback = '—'): string {
  return formatDateTime(value, 'time', fallback)
}

/** 顶部栏时钟：上海时区的日期、星期与时间 */
export function formatTopbarClock(date: Date): { dateText: string; timeText: string; weekday: string } {
  const p = shanghaiParts(date)
  return {
    dateText: `${Number(p.month)}月${Number(p.day)}日`,
    timeText: `${p.hour}:${p.minute}`,
    weekday: weekdayFormatter.format(date),
  }
}

/** 数字转有限数值，缺失/非法回退 fallback（避免 NaN 进入界面与图表） */
export function toFiniteNumber(value: unknown, fallback = 0): number {
  if (typeof value === 'number') return Number.isFinite(value) ? value : fallback
  if (typeof value === 'string' && value.trim() !== '') {
    const parsed = Number(value)
    return Number.isFinite(parsed) ? parsed : fallback
  }
  return fallback
}

export function formatNumber(value: unknown, digits = 0, fallback = '—'): string {
  if (value === null || value === undefined || value === '') return fallback
  const num = toFiniteNumber(value, Number.NaN)
  if (Number.isNaN(num)) return fallback
  return new Intl.NumberFormat('zh-CN', {
    minimumFractionDigits: digits,
    maximumFractionDigits: digits,
  }).format(num)
}

/** 金额格式化：¥ + 千分位 + 2 位小数 */
export function formatMoney(value: unknown, fallback = '—'): string {
  if (value === null || value === undefined || value === '') return fallback
  const num = toFiniteNumber(value, Number.NaN)
  if (Number.isNaN(num)) return fallback
  return `¥${formatNumber(num, 2)}`
}

/** 重量格式化：<1000g 用 g，否则用 kg */
export function formatWeight(grams: unknown, fallback = '—'): string {
  if (grams === null || grams === undefined || grams === '') return fallback
  const num = toFiniteNumber(grams, Number.NaN)
  if (Number.isNaN(num)) return fallback
  if (num < 1000) return `${formatNumber(num, 0)} g`
  return `${formatNumber(num / 1000, num % 1000 === 0 ? 0 : 2)} kg`
}

/** 菜品重量固定以 g 展示（如 350 g） */
export function formatGrams(grams: unknown, fallback = '—'): string {
  if (grams === null || grams === undefined || grams === '') return fallback
  const num = toFiniteNumber(grams, Number.NaN)
  if (Number.isNaN(num)) return fallback
  return `${formatNumber(num, 0)} g`
}

export function formatPercent(value: unknown, digits = 1, fallback = '—'): string {
  if (value === null || value === undefined || value === '') return fallback
  const num = toFiniteNumber(value, Number.NaN)
  if (Number.isNaN(num)) return fallback
  return `${formatNumber(num, digits)}%`
}

/** 评分：保留 1 位小数，无评价时返回 0.0 */
export function formatRating(value: unknown): string {
  return formatNumber(toFiniteNumber(value, 0), 1, '0.0')
}

/** 距某时间点过去的分钟数（向下取整，最小 0）；无效时间返回 null */
export function minutesSince(value?: string | number | Date | null, end: number | Date = Date.now()): number | null {
  const start = parseServerTime(value)
  if (!start) return null
  const endMs = end instanceof Date ? end.getTime() : end
  return Math.max(0, Math.floor((endMs - start.getTime()) / 60000))
}

/** 将分钟差转成等待时长中文：刚刚 / x 分钟 / x 小时 y 分 / x 天 y 小时 */
export function formatWaitMinutes(minutes: number | null | undefined): string {
  if (minutes === null || minutes === undefined || !Number.isFinite(minutes)) return '—'
  const m = Math.max(0, Math.floor(minutes))
  if (m < 1) return '刚刚'
  if (m < 60) return `${m} 分钟`
  const hours = Math.floor(m / 60)
  const restMinutes = m % 60
  if (hours < 24) return restMinutes > 0 ? `${hours} 小时 ${restMinutes} 分` : `${hours} 小时`
  const days = Math.floor(hours / 24)
  const restHours = hours % 24
  return restHours > 0 ? `${days} 天 ${restHours} 小时` : `${days} 天`
}

/** 基于某个开始时间（如 readyAt）的等待时长文本 */
export function formatWaitingSince(value?: string | number | Date | null, end: number | Date = Date.now()): string {
  return formatWaitMinutes(minutesSince(value, end))
}

/** 平均配送时长：保留 1 位小数 + 分钟单位 */
export function formatMinutes(value: unknown, digits = 1): string {
  return `${formatNumber(toFiniteNumber(value, 0), digits, '0.0')} 分钟`
}

/** 安全截断长文本 */
export function ellipsis(text: string | null | undefined, max = 28): string {
  if (!text) return ''
  const chars = Array.from(text)
  return chars.length > max ? `${chars.slice(0, max).join('')}…` : text
}

/** 取昵称首字（头像占位） */
export function initialOf(name?: string | null): string {
  const text = (name || '').trim()
  if (!text) return '翼'
  return Array.from(text)[0].toUpperCase()
}

/** 将坐标限制在 0–1000 并保留两位小数 */
export function clampCoord(value: number): number {
  if (!Number.isFinite(value)) return 0
  return Math.min(1000, Math.max(0, Math.round(value * 100) / 100))
}
