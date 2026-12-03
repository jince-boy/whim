import { request, RequestMethod } from '@/api'
import type { TablePageQuery, TablePage } from '@/components/dataTable'
import type {
  SecurityBan,
  SecurityBanCreate,
  SecurityBanFilters,
  SecurityBanRelease,
} from './types'

export const getBanPage = (params: TablePageQuery & SecurityBanFilters) =>
  request<TablePage<SecurityBan>>('/system/security/ban/page', RequestMethod.GET, { params })
export const addBan = (data: SecurityBanCreate) =>
  request<void>('/system/security/ban/add', RequestMethod.POST, {
    data: { ...data, durationMinutes: data.permanent ? null : data.durationMinutes },
  })
export const releaseBan = (data: SecurityBanRelease) =>
  request<void>('/system/security/ban/release', RequestMethod.PUT, { data })

export const clearSecurityBanHistory = () =>
  request<void>('/system/security/ban/clean', RequestMethod.DELETE)
