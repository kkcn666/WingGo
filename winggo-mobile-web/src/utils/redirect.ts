/** 仅允许站内安全路径作为登录后的 redirect，防止开放重定向。 */
export function safeRedirect(raw: unknown): string {
  const value = Array.isArray(raw) ? raw[0] : raw
  if (typeof value !== 'string') return ''
  const target = value.trim()
  if (!target.startsWith('/') || target.startsWith('//') || target.startsWith('/\\')) return ''
  if (target.startsWith('/login') || target.startsWith('/register')) return ''
  return target
}

/** 读取路由 query 中的单个字符串值。 */
export function queryString(raw: unknown): string {
  const value = Array.isArray(raw) ? raw[0] : raw
  return typeof value === 'string' ? value : ''
}
