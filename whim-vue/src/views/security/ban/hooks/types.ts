export const banStatusLabels = { ACTIVE: '生效中', RELEASED: '已解封', EXPIRED: '已到期' } as const
export const scopeLabels = { LOGIN: '登录入口', CAPTCHA: '验证码接口' } as const
export interface SecurityBanCreate {
  address: string
  entryScope: keyof typeof scopeLabels
  durationMinutes: number
  reason: string
}
export interface SecurityBanRelease {
  id: string | number
  releaseReason: string
}
export interface SecurityBan extends Omit<SecurityBanCreate, 'durationMinutes'> {
  id: string | number
  eventId: string | number | null
  expiresAt: string
  releasedAt: string | null
  releasedBy: string | number | null
  releaseReason: string | null
  createTime: string
  createBy: string | number | null
  status: keyof typeof banStatusLabels
}
export interface SecurityBanFilters {
  eventId: string
  address: string
  status: keyof typeof banStatusLabels | null
}
