/**
 * 图片地址解析：
 * 后端 seed 返回 `/images/dish-01.svg` 这类根路径；生产构建部署在 `/m/` 下，
 * 因此统一加 `import.meta.env.BASE_URL` 前缀，确保命中前端 public/images 下的本地占位图。
 * 外网地址一律不主动改写（当前数据源均为本地静态资源）。
 */
export function resolveImageUrl(url?: string | null): string {
  if (!url) return ''
  const trimmed = String(url).trim()
  if (!trimmed) return ''
  if (/^(https?:)?\/\//i.test(trimmed) || /^(data|blob):/i.test(trimmed)) return trimmed

  if (trimmed.startsWith('/api/v1/dish-images/')) return trimmed
  const base = import.meta.env.BASE_URL || '/'
  const normalizedBase = base.endsWith('/') ? base.slice(0, -1) : base
  if (trimmed.startsWith('/')) return `${normalizedBase}${trimmed}`
  return `${normalizedBase}/${trimmed}`
}
