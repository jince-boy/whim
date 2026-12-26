import { request, RequestMethod } from '@/api'
import type { TablePage, TablePageQuery } from '@/components/dataTable'
import type { InstalledPlugin, MarketPlugin, PluginActivation, PluginDetail, PluginMarket, PluginPreview, PluginHistory, PluginSettings } from './types'

export const fetchPluginMarket = (signal: AbortSignal) =>
  request<PluginMarket>('/system/plugin/market', RequestMethod.GET, { signal, timeout: 40000 })

/** 只提交用户看到的版本，下载、校验和官方身份判定全部由后端完成。 */
export function installMarketPlugin({ pluginId, version, sha256 }: MarketPlugin, signal: AbortSignal) {
  return request<string>('/system/plugin/installMarket', RequestMethod.POST, {
    data: { pluginId, version, sha256 }, signal, timeout: 120000,
  })
}

export const fetchPluginPage = (params: TablePageQuery) =>
  request<TablePage<InstalledPlugin>>('/system/plugin/page', RequestMethod.GET, { params })

export const fetchPluginDetail = (id: InstalledPlugin['id'], signal: AbortSignal) =>
  request<PluginDetail>('/system/plugin/detail', RequestMethod.GET, { params: { id }, signal, timeout: 45000 })

export function previewPlugin(file: File, signal: AbortSignal) {
  const data = new FormData()
  data.append('file', file)
  return request<PluginPreview>('/system/plugin/preview', RequestMethod.POST, { data, signal, timeout: 120000 })
}

export const fetchPluginHistory = (pluginId: string, signal: AbortSignal) =>
  request<PluginHistory>('/system/plugin/history', RequestMethod.GET, { params: { pluginId }, signal })

export function installPlugin({ file, sha256, acceptRisk, signal }: { file: File; sha256: string; acceptRisk: boolean; signal: AbortSignal }) {
  const data = new FormData()
  data.append('file', file)
  data.append('sha256', sha256)
  data.append('acceptRisk', String(acceptRisk))
  return request<string>('/system/plugin/install', RequestMethod.POST, { data, signal, timeout: 120000 })
}

export const configurePlugin = (data: PluginActivation) =>
  request('/system/plugin/configure', RequestMethod.POST, { data, timeout: 150000 })

export const uninstallPlugin = (params: { id: InstalledPlugin['id']; keepData: boolean }) =>
  request<boolean>('/system/plugin/uninstall', RequestMethod.DELETE, { params, timeout: 60000 })

export const getPluginSettings = (id: InstalledPlugin['id'], signal: AbortSignal) =>
  request<PluginSettings>('/system/plugin/settings', RequestMethod.GET, { params: { id }, signal })

export const updatePluginSettings = (data: { id: InstalledPlugin['id']; values: PluginSettings }) =>
  request('/system/plugin/settings', RequestMethod.POST, { data })
