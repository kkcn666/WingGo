import { beforeEach, describe, expect, it } from 'vitest'
import type { RoutePoint } from '@/types/api'
import {
  formatClock,
  formatDateTime,
  formatMoney,
  formatMonthDay,
  formatNumber,
  formatRating,
  formatSales,
  formatShortDateTime,
  formatWeight,
  initialOf,
  maskPhone,
  roleLabel,
  round2,
  toCents,
} from '@/utils/format'
import { resolveImageUrl } from '@/utils/image'
import { queryString, safeRedirect } from '@/utils/redirect'
import {
  CHECKOUT_REQUEST_KEY,
  REQUEST_ID_MAX_LENGTH,
  clearCheckoutRequest,
  ensureCheckoutRequestId,
  generateRequestId,
  readCheckoutRequest,
} from '@/utils/requestId'
import {
  buildSmoothPath,
  clampToMap,
  getHeadingDegrees,
  getRouteMarkers,
} from '@/utils/route'
import {
  passwordChecks,
  validateAddressDetail,
  validatePassword,
  validatePhone,
  validateReceiverName,
  validateUsername,
  isValidCoordinate,
} from '@/utils/validation'

describe('金额 / 重量 / 时间格式化', () => {
  it('金额保留两位小数并带千分位', () => {
    expect(formatMoney(26.8)).toBe('¥26.80')
    expect(formatMoney(0)).toBe('¥0.00')
    expect(formatMoney(38)).toBe('¥38.00')
    expect(formatMoney(1234.5)).toBe('¥1,234.50')
    expect(formatMoney('38.00', false)).toBe('38.00')
    expect(formatMoney(undefined)).toBe('¥0.00')
    expect(formatMoney(null)).toBe('¥0.00')
    expect(formatNumber(-1234.567)).toBe('-1,234.57')
    expect(formatNumber(12.345)).toBe('12.35')
  })

  it('整数分换算避免浮点误差', () => {
    expect(toCents(0.1) + toCents(0.2)).toBe(30)
    expect(toCents(26.8)).toBe(2680)
    expect(toCents('19.8')).toBe(1980)
    expect(round2(123.456)).toBe(123.46)
  })

  it('重量展示 g / kg', () => {
    expect(formatWeight(650)).toBe('650g')
    expect(formatWeight(1800)).toBe('1.8kg')
    expect(formatWeight(1000)).toBe('1kg')
    expect(formatWeight(1250)).toBe('1.25kg')
    expect(formatWeight(0)).toBe('0g')
    expect(formatWeight(undefined)).toBe('0g')
  })

  it('销量 / 评分 / 手机号脱敏 / 角色 / 头像首字', () => {
    expect(formatSales(128)).toBe('128')
    expect(formatSales(12800)).toBe('1.3万')
    expect(formatSales(10000)).toBe('1万')
    expect(formatRating(4.8)).toBe('4.8')
    expect(formatRating(0)).toBe('暂无')
    expect(maskPhone('13800000001')).toBe('138****0001')
    expect(maskPhone(null)).toBe('—')
    expect(roleLabel('CUSTOMER')).toBe('消费者')
    expect(roleLabel('ADMIN')).toBe('平台管理员')
    expect(initialOf('林小满')).toBe('林')
    expect(initialOf('')).toBe('翼')
  })

  it('后端时间字符串按原样拆分格式化（不做时区换算）', () => {
    expect(formatDateTime('2026-12-20 19:05:09')).toBe('2026-12-20 19:05')
    expect(formatDateTime('2026-12-20')).toBe('2026-12-20')
    expect(formatDateTime(null)).toBe('—')
    expect(formatShortDateTime('2026-12-20 19:05:09')).toBe('12-20 19:05')
    expect(formatShortDateTime('')).toBe('—')
    expect(formatClock('2026-12-20 19:05:09')).toBe('19:05')
    expect(formatClock('2026-12-20 19:05:09', true)).toBe('19:05:09')
    expect(formatClock(null)).toBe('—')
    expect(formatMonthDay('2026-12-20 19:05:09')).toBe('12-20')
    expect(formatDateTime('bad-input')).toBe('—')
  })
})

describe('表单校验（与契约规则一致）', () => {
  it('用户名 / 手机号 / 密码', () => {
    expect(validateUsername('customer_1')).toBeNull()
    expect(validateUsername('ab')).toContain('3–30')
    expect(validateUsername('bad name')).toContain('3–30')
    expect(validateUsername('')).toContain('请输入')
    expect(validatePhone('13800000001')).toBeNull()
    expect(validatePhone('12345')).toContain('11 位')
    expect(validatePhone('')).toContain('请输入')
    expect(validatePassword('WingGo@2026')).toBeNull()
    expect(validatePassword('short1')).toContain('8–32')
    expect(validatePassword('alllettersonly')).toContain('字母和数字')
    expect(validatePassword('12345678')).toContain('字母和数字')
    expect(validatePassword('')).toContain('请输入')
    expect(passwordChecks('abc12345')).toEqual({ length: true, letter: true, digit: true })
    expect(passwordChecks('abc')).toEqual({ length: false, letter: true, digit: false })
  })

  it('收货人 / 地址 / 坐标', () => {
    expect(validateReceiverName('林小满')).toBeNull()
    expect(validateReceiverName('   ')).toContain('请输入')
    expect(validateReceiverName('a'.repeat(51))).toContain('50')
    expect(validateAddressDetail('东区 1 号宿舍楼 305')).toBeNull()
    expect(validateAddressDetail('')).toContain('请输入')
    expect(isValidCoordinate(0)).toBe(true)
    expect(isValidCoordinate(1000)).toBe(true)
    expect(isValidCoordinate(1000.01)).toBe(false)
    expect(isValidCoordinate(-1)).toBe(false)
    expect(isValidCoordinate(Number.NaN)).toBe(false)
  })
})

describe('requestId 幂等（sessionStorage）', () => {
  beforeEach(() => {
    sessionStorage.clear()
  })

  it('生成 ≤64 字符且互不相同的请求号', () => {
    const first = generateRequestId()
    const second = generateRequestId()
    expect(first.startsWith('wg-')).toBe(true)
    expect(first.length).toBeLessThanOrEqual(REQUEST_ID_MAX_LENGTH)
    expect(second.length).toBeLessThanOrEqual(REQUEST_ID_MAX_LENGTH)
    expect(first).not.toBe(second)
  })

  it('同一结算意图复用 requestId，意图变化则生成新的', () => {
    const signatureA = JSON.stringify({ items: [{ dishId: 1, quantity: 2 }], addressId: 3, remark: '' })
    const signatureB = JSON.stringify({ items: [{ dishId: 1, quantity: 3 }], addressId: 3, remark: '' })

    const first = ensureCheckoutRequestId(signatureA)
    expect(ensureCheckoutRequestId(signatureA)).toBe(first)
    expect(readCheckoutRequest()).toEqual({ signature: signatureA, id: first })

    const second = ensureCheckoutRequestId(signatureA + ' ') // 仅签名文本变化
    expect(second).not.toBe(first)
    expect(readCheckoutRequest()?.signature).toBe(signatureA + ' ')

    const third = ensureCheckoutRequestId(signatureB)
    expect(third).not.toBe(second)
    expect(sessionStorage.getItem(CHECKOUT_REQUEST_KEY)).toContain(third)

    clearCheckoutRequest()
    expect(readCheckoutRequest()).toBeNull()
  })

  it('损坏的缓存记录按不存在处理并重新生成', () => {
    sessionStorage.setItem(CHECKOUT_REQUEST_KEY, '{bad json')
    expect(readCheckoutRequest()).toBeNull()
    const id = ensureCheckoutRequestId('sig')
    expect(id.startsWith('wg-')).toBe(true)
    sessionStorage.setItem(CHECKOUT_REQUEST_KEY, JSON.stringify({ signature: 'sig', id: 'x'.repeat(80) }))
    expect(readCheckoutRequest()).toBeNull()
  })
})

describe('模拟航线工具（SVG 路径 / 标记 / 朝向）', () => {
  function routeOf(): RoutePoint[] {
    const points: RoutePoint[] = []
    for (let i = 0; i < 5; i += 1) points.push({ x: 100 + i * 50, y: 100 + i * 25, kind: i === 0 ? 'NEST' : 'WAYPOINT' })
    for (let i = 1; i <= 6; i += 1) points.push({ x: 300 + i * 40, y: 200 + i * 30, kind: i === 6 ? 'DELIVERY' : 'WAYPOINT' })
    for (let i = 1; i <= 5; i += 1) points.push({ x: 540 - i * 35, y: 380 - i * 40, kind: 'WAYPOINT' })
    points[4].kind = 'PICKUP'
    return points
  }

  it('从 16 点航线中识别机巢 / 取餐点 / 收货点', () => {
    const route = routeOf()
    expect(route).toHaveLength(16)
    const markers = getRouteMarkers(route)
    expect(markers.nest).toEqual({ x: 100, y: 100 })
    expect(markers.pickup).toEqual({ x: 300, y: 200 })
    expect(markers.delivery).toEqual({ x: 540, y: 380 })
    expect(getRouteMarkers([])).toEqual({ nest: null, pickup: null, delivery: null })
  })

  it('kind 缺失时按契约固定下标回退（0 / 4 / 10）', () => {
    const plain = Array.from({ length: 16 }, (_, index) => ({ x: index * 10, y: index * 5, kind: 'WAYPOINT' }))
    const markers = getRouteMarkers(plain)
    expect(markers.nest).toEqual({ x: 0, y: 0 })
    expect(markers.pickup).toEqual({ x: 40, y: 20 })
    expect(markers.delivery).toEqual({ x: 100, y: 50 })
  })

  it('平滑路径经过所有点（起点 M，后续为 C 段）', () => {
    const path = buildSmoothPath([
      { x: 0, y: 0 },
      { x: 100, y: 50 },
      { x: 200, y: 0 },
    ])
    expect(path.startsWith('M 0 0')).toBe(true)
    expect(path.match(/C/g)).toHaveLength(2)
    expect(path.endsWith('200 0')).toBe(true)
    expect(buildSmoothPath([])).toBe('')
    expect(buildSmoothPath([{ x: 12, y: 34 }])).toBe('M 12 34')
  })

  it('无人机朝向：向上 0°、向右 90°、向下 180°', () => {
    expect(getHeadingDegrees([{ x: 0, y: 100 }, { x: 0, y: 0 }])).toBeCloseTo(0)
    expect(getHeadingDegrees([{ x: 0, y: 0 }, { x: 100, y: 0 }])).toBeCloseTo(90)
    expect(getHeadingDegrees([{ x: 0, y: 0 }, { x: 0, y: 100 }])).toBeCloseTo(180)
    expect(getHeadingDegrees([{ x: 5, y: 5 }])).toBe(0)
  })

  it('地图坐标夹取', () => {
    expect(clampToMap(-10)).toBe(0)
    expect(clampToMap(1200)).toBe(1000)
    expect(clampToMap(500)).toBe(500)
    expect(clampToMap(2, 40, 960)).toBe(40)
  })
})

describe('本地图片解析与安全 redirect', () => {
  it('根路径图片按 BASE_URL 解析，外网/数据地址保持原样', () => {
    // 测试环境 BASE_URL 为 '/'：本地占位图仍在 /images 下
    expect(resolveImageUrl('/images/dish-01.svg')).toBe('/images/dish-01.svg')
    expect(resolveImageUrl('images/dish-02.svg')).toBe('/images/dish-02.svg')
    expect(resolveImageUrl('')).toBe('')
    expect(resolveImageUrl(null)).toBe('')
    expect(resolveImageUrl('https://example.com/a.png')).toBe('https://example.com/a.png')
    expect(resolveImageUrl('data:image/png;base64,AAA')).toBe('data:image/png;base64,AAA')
  })

  it('仅接受站内安全路径作为登录后 redirect', () => {
    expect(safeRedirect('/orders/5?tab=active')).toBe('/orders/5?tab=active')
    expect(safeRedirect(['/cart', '/home'])).toBe('/cart')
    expect(safeRedirect('//evil.example.com')).toBe('')
    expect(safeRedirect('https://evil.example.com')).toBe('')
    expect(safeRedirect('/\\evil')).toBe('')
    expect(safeRedirect('/login?redirect=/home')).toBe('')
    expect(safeRedirect('/register')).toBe('')
    expect(safeRedirect(null)).toBe('')
    expect(queryString(['abc', 'def'])).toBe('abc')
    expect(queryString(undefined)).toBe('')
  })
})
