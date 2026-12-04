import { request, RequestMethod } from '@/api'
import type { TablePage, TablePageQuery } from '@/components/dataTable'
import type { SecurityEvent, SecurityEventFilters } from './types'
import type { SecurityPolicy } from '../../policy/hooks/types'

export const getEventRuleOptions = () =>
  request<Pick<SecurityPolicy, 'ruleCode' | 'ruleName'>[]>('/system/security/event/ruleOptions', RequestMethod.GET)

export const getEventPage = (params: SecurityEventFilters & TablePageQuery) =>
  request<TablePage<SecurityEvent>>('/system/security/event/page', RequestMethod.GET, { params })

export const clearSecurityEventHistory = () =>
  request<void>('/system/security/event/clean', RequestMethod.DELETE)
