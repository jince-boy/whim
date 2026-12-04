import type { SecurityAction, SecurityRule } from '../../policy/hooks/types'

export type RestrictionStatus = 'ACTIVE' | 'ENDED' | 'RELEASED' | 'INACTIVE' | 'NONE' | 'UNKNOWN'

export interface SecurityEvent {
  id: string | number
  ruleCode: SecurityRule
  ruleName: string
  ipAddress: string
  username: string | null
  actionType: SecurityAction
  restrictionStatus: RestrictionStatus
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
