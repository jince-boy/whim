import type { SecurityAction, SecurityRule } from '../../policy/hooks/types'
export interface SecurityEvent {
  id: string | number
  ruleCode: SecurityRule
  ruleName: string
  ipAddress: string
  username: string | null
  actionType: SecurityAction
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
