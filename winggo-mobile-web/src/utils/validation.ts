/** 表单校验（与契约 A-02 / B-02 / D-01 的字段规则保持一致，前端只做提前拦截）。 */

export const USERNAME_PATTERN = /^[A-Za-z0-9_]{3,30}$/
export const PHONE_PATTERN = /^1[3-9]\d{9}$/

export interface PasswordChecks {
  length: boolean
  letter: boolean
  digit: boolean
}

export function passwordChecks(password: string): PasswordChecks {
  return {
    length: password.length >= 8 && password.length <= 32,
    letter: /[A-Za-z]/.test(password),
    digit: /\d/.test(password),
  }
}

export function validateUsername(username: string): string | null {
  const value = username.trim()
  if (!value) return '请输入用户名'
  if (!USERNAME_PATTERN.test(value)) return '用户名需为 3–30 位字母、数字或下划线'
  return null
}

export function validatePhone(phone: string, label = '手机号'): string | null {
  const value = phone.trim()
  if (!value) return `请输入${label}`
  if (!PHONE_PATTERN.test(value)) return `请输入正确的 11 位${label}`
  return null
}

export function validatePassword(password: string): string | null {
  if (!password) return '请输入密码'
  const checks = passwordChecks(password)
  if (!checks.length) return '密码长度需为 8–32 位'
  if (!checks.letter || !checks.digit) return '密码需同时包含字母和数字'
  return null
}

export function validateReceiverName(name: string): string | null {
  const value = name.trim()
  if (!value) return '请输入收货人姓名'
  if (value.length > 50) return '收货人姓名不能超过 50 个字'
  return null
}

export function validateAddressDetail(detail: string): string | null {
  const value = detail.trim()
  if (!value) return '请输入详细地址（楼栋 / 门牌号）'
  if (value.length > 255) return '详细地址不能超过 255 个字'
  return null
}

export function isValidCoordinate(value: unknown): value is number {
  return typeof value === 'number' && Number.isFinite(value) && value >= 0 && value <= 1000
}
