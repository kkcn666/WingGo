import { describe, expect, it } from 'vitest'
import type { TimelineItemVO } from '@/types/api'
import {
  ACTIVE_ORDER_STATUSES,
  CANCELABLE_ORDER_STATUSES,
  buildOrderSteps,
  getEtaCopy,
  getPhaseCopy,
  isActionAllowed,
  isActiveOrderStatus,
  isTerminalOrderStatus,
  operatorRoleLabel,
  orderStatusLabel,
  orderStatusTone,
  payStatusLabel,
  timelineEventLabel,
} from '@/utils/orderStatus'

function tl(status: string, event: string, time: string, extra: Partial<TimelineItemVO> = {}): TimelineItemVO {
  return {
    status,
    statusLabel: orderStatusLabel(status),
    event,
    time,
    remark: null,
    operatorRole: 'CUSTOMER',
    ...extra,
  }
}

const baseTimeline: TimelineItemVO[] = [
  tl('WAIT_ACCEPT', 'ORDER_CREATED', '2026-12-20 18:00:00'),
  tl('ACCEPTED', 'ORDER_ACCEPTED', '2026-12-20 18:01:00', { operatorRole: 'MERCHANT' }),
  tl('READY', 'ORDER_READY', '2026-12-20 18:05:00', { operatorRole: 'MERCHANT' }),
  tl('ASSIGNED', 'ORDER_DISPATCHED', '2026-12-20 18:06:00', { operatorRole: 'ADMIN' }),
  tl('DELIVERING', 'DELIVERY_STARTED', '2026-12-20 18:08:00', { operatorRole: 'ADMIN' }),
]

describe('订单状态判断与标签', () => {
  it('进行中 / 终态口径与契约一致', () => {
    expect(ACTIVE_ORDER_STATUSES).toEqual([
      'WAIT_ACCEPT',
      'ACCEPTED',
      'READY',
      'ASSIGNED',
      'DELIVERING',
      'DELIVERED',
    ])
    for (const status of ACTIVE_ORDER_STATUSES) expect(isActiveOrderStatus(status)).toBe(true)
    expect(isActiveOrderStatus('COMPLETED')).toBe(false)
    expect(isActiveOrderStatus('CANCELLED')).toBe(false)
    expect(isActiveOrderStatus('EXCEPTION')).toBe(false)
    expect(isActiveOrderStatus(null)).toBe(false)

    // 终态仅 COMPLETED / CANCELLED；EXCEPTION 仍可能恢复或关闭，不作为终态停止轮询
    expect(isTerminalOrderStatus('COMPLETED')).toBe(true)
    expect(isTerminalOrderStatus('CANCELLED')).toBe(true)
    expect(isTerminalOrderStatus('EXCEPTION')).toBe(false)
    expect(isTerminalOrderStatus('DELIVERED')).toBe(false)
    expect(isTerminalOrderStatus(undefined)).toBe(false)
  })

  it('可取消状态兜底集合仅到 ASSIGNED（实际以 availableActions.cancel 为准）', () => {
    expect(CANCELABLE_ORDER_STATUSES).toEqual(['WAIT_ACCEPT', 'ACCEPTED', 'READY', 'ASSIGNED'])
    expect(CANCELABLE_ORDER_STATUSES).not.toContain('DELIVERING')
    expect(CANCELABLE_ORDER_STATUSES).not.toContain('DELIVERED')
  })

  it('中文标签与色调映射', () => {
    expect(orderStatusLabel('WAIT_ACCEPT')).toBe('待接单')
    expect(orderStatusLabel('READY')).toBe('已出餐')
    expect(orderStatusLabel('DELIVERED')).toBe('已送达')
    expect(orderStatusLabel('EXCEPTION')).toBe('异常')
    expect(orderStatusLabel('UNKNOWN', '未知')).toBe('未知')
    expect(orderStatusTone('DELIVERING')).toBe('progress')
    expect(orderStatusTone('COMPLETED')).toBe('done')
    expect(orderStatusTone('CANCELLED')).toBe('muted')
    expect(orderStatusTone('EXCEPTION')).toBe('danger')
    expect(orderStatusTone('WHATEVER')).toBe('muted')
  })

  it('时间线事件、操作角色与支付状态标签', () => {
    expect(timelineEventLabel('ORDER_CREATED')).toBe('提交订单')
    expect(timelineEventLabel('DELIVERY_STARTED')).toBe('无人机起飞配送')
    expect(timelineEventLabel('UNKNOWN_EVENT', '已送达')).toBe('已送达')
    expect(timelineEventLabel(null, null)).toBe('状态更新')
    expect(operatorRoleLabel('MERCHANT')).toBe('商家')
    expect(operatorRoleLabel('ADMIN')).toBe('平台')
    expect(operatorRoleLabel('SYSTEM')).toBe('系统')
    expect(payStatusLabel('SIMULATED_PAID')).toBe('模拟支付成功')
    expect(payStatusLabel(null)).toBe('—')
  })
})

describe('buildOrderSteps：依据 timeline + 当前状态高亮 7 步', () => {
  it('7 个步骤固定为 下单→接单→出餐→派单→配送→送达→完成', () => {
    const steps = buildOrderSteps('DELIVERING', baseTimeline)
    expect(steps.map((step) => step.label)).toEqual(['下单', '接单', '出餐', '派单', '配送', '送达', '完成'])
    expect(steps.map((step) => step.state)).toEqual(['done', 'done', 'done', 'done', 'current', 'todo', 'todo'])
    expect(steps[4].time).toBe('2026-12-20 18:08:00')
    expect(steps[0].time).toBe('2026-12-20 18:00:00')
    expect(steps[5].time).toBeNull()
  })

  it('COMPLETED 时全部步骤已到达（最后一步为 current）', () => {
    const completed = [
      ...baseTimeline,
      tl('DELIVERED', 'ORDER_DELIVERED', '2026-12-20 18:15:00', { operatorRole: 'ADMIN' }),
      tl('COMPLETED', 'ORDER_CONFIRMED', '2026-12-20 18:16:00'),
    ]
    const steps = buildOrderSteps('COMPLETED', completed)
    expect(steps.map((step) => step.state)).toEqual(['done', 'done', 'done', 'done', 'done', 'done', 'current'])
    expect(steps[5].time).toBe('2026-12-20 18:15:00')
    expect(steps[6].time).toBe('2026-12-20 18:16:00')
  })

  it('CANCELLED（出餐前取消）只高亮到已到达的最后一步', () => {
    const steps = buildOrderSteps('CANCELLED', [
      tl('WAIT_ACCEPT', 'ORDER_CREATED', '2026-12-20 18:00:00'),
      tl('CANCELLED', 'ORDER_CANCELLED', '2026-12-20 18:00:30'),
    ])
    expect(steps.map((step) => step.state)).toEqual(['current', 'todo', 'todo', 'todo', 'todo', 'todo', 'todo'])
  })

  it('CANCELLED（已派单未起飞取消）高亮到「派单」', () => {
    const steps = buildOrderSteps('CANCELLED', [
      tl('WAIT_ACCEPT', 'ORDER_CREATED', '2026-12-20 18:00:00'),
      tl('ACCEPTED', 'ORDER_ACCEPTED', '2026-12-20 18:01:00'),
      tl('READY', 'ORDER_READY', '2026-12-20 18:05:00'),
      tl('ASSIGNED', 'ORDER_DISPATCHED', '2026-12-20 18:06:00'),
      tl('CANCELLED', 'ORDER_CANCELLED', '2026-12-20 18:07:00'),
    ])
    expect(steps.map((step) => step.state)).toEqual(['done', 'done', 'done', 'current', 'todo', 'todo', 'todo'])
  })

  it('EXCEPTION 按 timeline 中已出现的正常状态高亮', () => {
    const steps = buildOrderSteps('EXCEPTION', [
      ...baseTimeline.slice(0, 4),
      tl('EXCEPTION', 'ORDER_EXCEPTION', '2026-12-20 18:07:00', { operatorRole: 'ADMIN' }),
    ])
    expect(steps.map((step) => step.state)).toEqual(['done', 'done', 'done', 'current', 'todo', 'todo', 'todo'])
  })

  it('timeline 为空时回退当前订单状态', () => {
    const steps = buildOrderSteps('READY', [])
    expect(steps.map((step) => step.state)).toEqual(['done', 'done', 'current', 'todo', 'todo', 'todo', 'todo'])
    const empty = buildOrderSteps(null, null)
    expect(empty[0].state).toBe('current')
    expect(empty.slice(1).every((step) => step.state === 'todo')).toBe(true)
  })
})

describe('getPhaseCopy / getEtaCopy：展示文案（不推动状态）', () => {
  it('取消 / 异常 / 已完成优先按订单状态给出文案', () => {
    expect(getPhaseCopy('DELIVERING', 'CANCELLED')).toMatchObject({ title: '订单已取消', tone: 'muted' })
    expect(getPhaseCopy('RETURNING', 'EXCEPTION')).toMatchObject({ title: '订单异常处理中', tone: 'danger' })
    expect(getPhaseCopy('RETURNING', 'COMPLETED')).toMatchObject({ title: '订单已完成', tone: 'done' })
    expect(getPhaseCopy('CHARGING', 'COMPLETED').subtitle).toContain('充电')
  })

  it('进行中的各阶段文案', () => {
    expect(getPhaseCopy('WAIT_ACCEPT', 'WAIT_ACCEPT').title).toBe('等待商家接单')
    expect(getPhaseCopy('ACCEPTED', 'ACCEPTED').title).toBe('商家备餐中')
    expect(getPhaseCopy('READY', 'READY').title).toBe('等待无人机派单')
    expect(getPhaseCopy('LOADING', 'ASSIGNED').title).toBe('无人机装载中')
    expect(getPhaseCopy('DELIVERING', 'DELIVERING').title).toBe('无人机配送中')
    expect(getPhaseCopy('LANDING', 'DELIVERING').title).toBe('无人机降落中')
    // 订单 DELIVERED、任务 RETURNING：标题跟随 phase，方便用户知道无人机正在返航
    expect(getPhaseCopy('RETURNING', 'DELIVERED').title).toBe('无人机返航中')
    expect(getPhaseCopy('CHARGING', 'DELIVERED').title).toBe('无人机充电中')
  })

  it('预计时间文案：去程 / 返航 / 充电 / 终态', () => {
    expect(getEtaCopy('DELIVERING', 'DELIVERING', 7, '2026-12-20 19:05:00')).toBe('预计 19:05 送达 · 约 7 分钟')
    expect(getEtaCopy('LOADING', 'ASSIGNED', 12, '2026-12-20 19:12:00')).toContain('送达')
    expect(getEtaCopy('LANDING', 'DELIVERING', 2, '2026-12-20 19:05:00')).toBe('预计 19:05 送达 · 约 2 分钟')
    expect(getEtaCopy('RETURNING', 'DELIVERED', 4, '2026-12-20 19:09:00')).toBe('预计 19:09 返回机巢 · 约 4 分钟')
    expect(getEtaCopy('CHARGING', 'DELIVERED', 3, '2026-12-20 19:12:00')).toContain('充电完成')
    expect(getEtaCopy('DELIVERING', 'DELIVERING', null, null)).toBe('')
    expect(getEtaCopy('DELIVERING', 'CANCELLED', 5, '2026-12-20 19:05:00')).toBe('')
    expect(getEtaCopy('COMPLETED', 'COMPLETED', 0, '2026-12-20 19:05:00')).toBe('')
  })
})

describe('isActionAllowed：依据 availableActions，字段缺失才回退', () => {
  it('显式布尔值优先（false 不会被 fallback 覆盖）', () => {
    expect(isActionAllowed({ cancel: false }, 'cancel', true)).toBe(false)
    expect(isActionAllowed({ cancel: true }, 'cancel', false)).toBe(true)
    expect(isActionAllowed({ confirmReceipt: false }, 'confirmReceipt', true)).toBe(false)
    expect(isActionAllowed({ confirmReceipt: true }, 'confirmReceipt', false)).toBe(true)
  })

  it('字段缺失 / null 时使用回退值', () => {
    expect(isActionAllowed(null, 'cancel', true)).toBe(true)
    expect(isActionAllowed({}, 'cancel', false)).toBe(false)
    expect(isActionAllowed({ cancel: 'yes' }, 'cancel', true)).toBe(true)
  })
})
