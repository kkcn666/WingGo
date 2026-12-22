import type { Position, RoutePoint } from '@/types/api'

export interface RouteMarkers {
  nest: Position | null
  pickup: Position | null
  delivery: Position | null
}

export interface Coord {
  x: number
  y: number
}

/**
 * 从后端返回的 16 点完整航线中定位三类关键点：
 * 优先按 kind（NEST / PICKUP / DELIVERY），缺失时按契约固定下标回退（0 / 4 / 10）。
 */
export function getRouteMarkers(route: RoutePoint[]): RouteMarkers {
  if (!route.length) return { nest: null, pickup: null, delivery: null }
  // 统一返回纯 {x, y}，不带 kind / seq 等额外字段
  const asPosition = (point: RoutePoint | undefined | null): Position | null =>
    point ? { x: point.x, y: point.y } : null
  const findByKind = (kind: string): RoutePoint | undefined => route.find((point) => point.kind === kind)
  return {
    nest: asPosition(findByKind('NEST') ?? route[0]),
    pickup: asPosition(findByKind('PICKUP') ?? route[4]),
    delivery: asPosition(findByKind('DELIVERY') ?? route[10] ?? route[route.length - 1]),
  }
}

/**
 * 将折线转为穿过所有点的平滑三次贝塞尔路径（Catmull-Rom 转 Bezier），
 * 让模拟航线更有「飞行轨迹」的顺滑感；图形始终严格经过后端轨迹点。
 */
export function buildSmoothPath(points: Coord[]): string {
  if (!points.length) return ''
  const round = (value: number): number => Math.round(value * 10) / 10
  if (points.length === 1) return `M ${round(points[0].x)} ${round(points[0].y)}`

  let d = `M ${round(points[0].x)} ${round(points[0].y)}`
  for (let i = 0; i < points.length - 1; i += 1) {
    const p0 = points[i - 1] ?? points[i]
    const p1 = points[i]
    const p2 = points[i + 1]
    const p3 = points[i + 2] ?? p2
    const c1x = p1.x + (p2.x - p0.x) / 6
    const c1y = p1.y + (p2.y - p0.y) / 6
    const c2x = p2.x - (p3.x - p1.x) / 6
    const c2y = p2.y - (p3.y - p1.y) / 6
    d += ` C ${round(c1x)} ${round(c1y)}, ${round(c2x)} ${round(c2y)}, ${round(p2.x)} ${round(p2.y)}`
  }
  return d
}

/** 依据最后一段航迹方向计算无人机图标朝向（图标默认朝上，返回角度制）。 */
export function getHeadingDegrees(points: Coord[]): number {
  if (points.length < 2) return 0
  const from = points[points.length - 2]
  const to = points[points.length - 1]
  const dx = to.x - from.x
  const dy = to.y - from.y
  if (dx === 0 && dy === 0) return 0
  return (Math.atan2(dy, dx) * 180) / Math.PI + 90
}

export function clampToMap(value: number, min = 0, max = 1000): number {
  return Math.min(max, Math.max(min, value))
}
