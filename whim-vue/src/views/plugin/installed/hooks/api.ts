import { request, RequestMethod } from '@/api'
import type { TablePage, TablePageQuery } from '@/components/dataTable'

export interface InstalledPlugin {
  id: string | number
  pluginId: string
  name: string
  version: string
  packageSize: number
  sha256: string
  createTime: string
  enabled: boolean
  grantedCapabilityCount: number
}

export interface PluginDetail {
  grants: string[]
  installation: InstalledPlugin
  manifest: {
    runtime?: string
    supportedApiVersions: number[]
    backendEntry?: string
    frontendEntry?: string
    migrationDirectory?: string
    operations: Record<string, { title: string; showInMenu?: boolean }>
    capabilities: Record<string, { required: boolean; reason: string }>
  }
}

export const fetchPluginPage = (params: TablePageQuery) =>
  request<TablePage<InstalledPlugin>>('/system/plugin/page', RequestMethod.GET, { params })

export const fetchPluginDetail = (id: InstalledPlugin['id'], signal: AbortSignal) =>
  request<PluginDetail>('/system/plugin/detail', RequestMethod.GET, { params: { id }, signal })

export function installPlugin(file: File) {
  const data = new FormData()
  data.append('file', file)
  return request<string>('/system/plugin/install', RequestMethod.POST, { data, timeout: 120000 })
}

export const configurePlugin = (data: { id: InstalledPlugin['id']; enabled: boolean; grants: string[] }) =>
  request('/system/plugin/configure', RequestMethod.POST, { data })
