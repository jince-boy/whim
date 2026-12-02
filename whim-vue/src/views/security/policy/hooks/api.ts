import { request, RequestMethod } from '@/api'
import type { SecurityPolicy, SecurityPolicyUpdate } from './types'

export const getPolicies = () =>
  request<SecurityPolicy[]>('/system/security/policy/list', RequestMethod.GET)
export const updatePolicy = (data: SecurityPolicyUpdate) =>
  request<void>('/system/security/policy/update', RequestMethod.PUT, { data })
