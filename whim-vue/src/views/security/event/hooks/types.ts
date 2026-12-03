import type { SecurityAction, SecurityRule } from '../../policy/hooks/types'

export const restrictionLabels = {
  ACTIVE: '风控中',
  ENDED: '已结束',
  RELEASED: '已提前解封',
  INACTIVE: '已失效',
  NONE: '仅记录',
  UNKNOWN: '状态未知',
} as const

export interface SecurityEvent {
  id: string | number
  ruleCode: SecurityRule
  ruleName: string
  ipAddress: string
  username: string | null
  actionType: SecurityAction
  restrictionStatus: keyof typeof restrictionLabels
  restrictionExpiresAt: string | null
  releasedAt: string | null
  remainingSeconds: number | null
  reason: string
  hitCount: number | string
  firstTime: string
  lastTime: string
}
export interface SecurityEventFilters {
  id: string
  ipAddress: string
  ruleCode: SecurityRule | null
}
