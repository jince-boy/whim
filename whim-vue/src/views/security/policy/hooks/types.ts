export const ruleDefinitions = {
  MULTI_FAILURE: {
    unit: '个不同账号验证失败',
    thresholdLabel: '验证失败的不同账号数',
    target: '来源 IP',
    actions: ['LOG', 'LIMIT', 'BLOCK'],
  },
  ACCOUNT_FAILURE: {
    unit: '次凭据错误',
    thresholdLabel: '凭据错误次数',
    target: '账号',
    actions: ['LOG', 'LIMIT', 'COOLDOWN'],
  },
  LOGIN_RATE: {
    unit: '次登录请求',
    thresholdLabel: '登录请求次数',
    target: '来源 IP',
    actions: ['LOG', 'LIMIT', 'REJECT', 'BLOCK'],
  },
  CAPTCHA_RATE: {
    unit: '次验证码请求',
    thresholdLabel: '验证码请求次数',
    target: '来源 IP',
    actions: ['LOG', 'LIMIT', 'REJECT', 'BLOCK'],
  },
  CAPTCHA_BURST_RATE: {
    unit: '次验证码刷新',
    thresholdLabel: '短时刷新次数',
    target: '来源 IP',
    actions: ['LOG', 'REJECT', 'LIMIT'],
  },
  CAPTCHA_FAILURE: {
    unit: '次连续答错验证码',
    thresholdLabel: '连续答错次数',
    target: '来源 IP',
    actions: ['LOG', 'COOLDOWN', 'LIMIT'],
  },
  LOGIN_NAME_RATE: {
    unit: '次登录请求',
    thresholdLabel: '登录请求次数',
    target: '登录名',
    actions: ['LOG', 'REJECT', 'LIMIT'],
  },
  TWO_FACTOR_RATE: {
    unit: '次验证器相关操作',
    thresholdLabel: '验证、绑定及找回次数',
    target: '账号',
    actions: ['LOG', 'REJECT', 'LIMIT'],
  },
} as const
export type SecurityRule = keyof typeof ruleDefinitions
type SecurityAction = (typeof ruleDefinitions)[SecurityRule]['actions'][number]
export interface SecurityPolicyUpdate {
  id: string | number
  revision: number
  enabled: boolean
  windowMinutes: number
  burstSeconds: number
  maxDurationMinutes: number
  resetMinutes: number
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
