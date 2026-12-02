export const actionLabels = {
  LOG: '记录并放行',
  LIMIT: '请求限流',
  REJECT: '拒绝超额请求',
  BLOCK: '全站限时封禁来源 IP',
  COOLDOWN: '账号冷却',
} as const
export type SecurityAction = keyof typeof actionLabels
export const ruleDefinitions = {
  MULTI_FAILURE: {
    label: '多账号登录失败',
    unit: '个不同账号验证失败',
    thresholdLabel: '验证失败的不同账号数',
    target: '来源 IP',
    actions: ['LOG', 'LIMIT', 'BLOCK'],
  },
  ACCOUNT_FAILURE: {
    label: '单账号验证失败',
    unit: '次凭据错误',
    thresholdLabel: '凭据错误次数',
    target: '账号',
    actions: ['LOG', 'LIMIT', 'COOLDOWN'],
  },
  LOGIN_RATE: {
    label: '登录请求频繁',
    unit: '次登录请求',
    thresholdLabel: '登录请求次数',
    target: '来源 IP',
    actions: ['LOG', 'LIMIT', 'REJECT', 'BLOCK'],
  },
  CAPTCHA_RATE: {
    label: '验证码请求频繁',
    unit: '次验证码请求',
    thresholdLabel: '验证码请求次数',
    target: '来源 IP',
    actions: ['LOG', 'LIMIT', 'REJECT', 'BLOCK'],
  },
} as const
export type SecurityRule = keyof typeof ruleDefinitions
export interface SecurityPolicyUpdate {
  id: string | number
  revision: number
  enabled: boolean
  windowMinutes: number
  triggerCount: number
  actionType: SecurityAction
  durationMinutes: number
  ratePerMinute: number
  notifyAdmin: boolean
}
export interface SecurityPolicy extends SecurityPolicyUpdate {
  ruleCode: SecurityRule
  ruleName: string
}
export function usesDuration(action: SecurityAction) {
  return action === 'LIMIT' || action === 'COOLDOWN' || action === 'BLOCK'
}
export function describeAction(row: SecurityPolicy) {
  const quota = row.actionType === 'LIMIT' ? ` · ${row.ratePerMinute} 次/分钟` : ''
  const duration = usesDuration(row.actionType) ? ` · ${row.durationMinutes} 分钟` : ''
  return actionLabels[row.actionType] + quota + duration
}
