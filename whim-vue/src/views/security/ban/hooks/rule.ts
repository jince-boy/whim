import type { FormRules } from 'naive-ui'
export const banRules: FormRules = {
  address: { required: true, whitespace: true, message: '请填写 IP 地址或 CIDR 网段' },
  reason: { required: true, whitespace: true, message: '请填写封禁原因' },
  durationMinutes: {
    required: true,
    type: 'integer',
    min: 1,
    max: 43200,
    message: '请输入 1 至 43200 分钟',
  },
}
export const releaseRules: FormRules = {
  releaseReason: { required: true, whitespace: true, message: '请填写解封原因' },
}
