import type { TagProps } from 'naive-ui'

type RestrictionStatus = 'ACTIVE' | 'ENDED' | 'RELEASED' | 'INACTIVE' | 'NONE' | 'UNKNOWN'

export interface SecurityEvent {
  id: string | number
  // 事件保存命中时的编码，审计记录不受当前可编辑策略范围限制。
  ruleCode: string
  ruleName: string
  ipAddress: string
  username: string | null
  actionType: string
  windowSeconds: number | null
  triggerCount: number | null
  ratePerMinute: number | null
  challengeLength: number | null
  restrictionStatus: RestrictionStatus
  restrictionStartedAt: string | null
  durationSeconds: number | null
  releasedDurationSeconds: number | null
  restrictionExpiresAt: string | null
  releasedAt: string | null
  remainingSeconds: number | null
  reason: string
  hitCount: number | string
  firstTime: string
  lastTime: string
}

export interface EventDisposition {
  label: string
  duration: string
  supplement: string
}

export interface EventDetail {
  action: EventDisposition
  status: { label: string; listClass: TagProps['type']; remaining?: string }
  condition: string
  subject: string
}
export interface SecurityEventFilters {
  id: string
  ipAddress: string
  ruleCode: SecurityEvent['ruleCode'] | null
}
