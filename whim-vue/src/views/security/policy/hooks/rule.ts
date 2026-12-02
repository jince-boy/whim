import type { FormRules } from 'naive-ui'
export const policyRules: FormRules = {
  windowMinutes: {
    required: true,
    type: 'integer',
    min: 1,
    max: 1440,
    message: '请输入 1 至 1440 分钟',
  },
  triggerCount: {
    required: true,
    type: 'integer',
    min: 1,
    max: 99999,
    message: '请输入 1 至 99999 的阈值',
  },
  durationMinutes: {
    required: true,
    type: 'integer',
    min: 1,
    max: 1440,
    message: '请输入 1 至 1440 分钟',
  },
  ratePerMinute: {
    required: true,
    type: 'integer',
    min: 1,
    max: 99999,
    message: '请输入 1 至 99999 的配额',
  },
}
