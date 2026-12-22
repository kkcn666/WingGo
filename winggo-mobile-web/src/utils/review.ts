/** 评价相关的展示常量（1–5 星文案、快捷标签预设）。 */

export const RATING_LABELS: Record<number, string> = {
  1: '非常不满意',
  2: '不太满意',
  3: '一般般',
  4: '比较满意',
  5: '非常满意',
}

export const RATING_STARS = [1, 2, 3, 4, 5]

/** 快捷标签预设（每个 ≤20 字；最多可选 5 个，与契约 E-07 一致）。 */
export const REVIEW_TAG_PRESETS: string[] = [
  '餐品美味',
  '分量很足',
  '包装精致',
  '温度刚好',
  '配送准时',
  '无人机很酷',
  '性价比高',
  '下次还点',
]

export const REVIEW_MAX_TAGS = 5
export const REVIEW_MAX_CONTENT = 500

export function ratingLabel(rating: number): string {
  return RATING_LABELS[rating] ?? ''
}
