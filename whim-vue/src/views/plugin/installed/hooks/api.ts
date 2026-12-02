import { request, RequestMethod } from '@/api'
import type { TablePage, TablePageQuery } from '@/components/dataTable'
import type { InstalledPlugin, MarketPlugin, PluginDetail, PluginMarket } from './types'

export const fetchPluginMarket = (signal: AbortSignal) =>
  request<PluginMarket>('/system/plugin/market', RequestMethod.GET, { signal, timeout: 40000 })

/** 从公开仓库匿名下载，浏览器校验清单摘要后才将 ZIP 交给宿主。 */
export async function downloadMarketPackage(plugin: MarketPlugin, signal: AbortSignal) {
  const digest = plugin.sha256.match(/../g)!.map(pair => parseInt(pair, 16))
  const response = await fetch(plugin.downloadUrl, {
    credentials: 'omit',
    referrerPolicy: 'no-referrer',
    integrity: 'sha256-' + btoa(String.fromCharCode(...digest)),
    signal: AbortSignal.any([signal, AbortSignal.timeout(60000)]),
  })
  if (!response.ok) throw new Error('插件包下载失败，请检查仓库中的 ZIP 文件')
  const archive = await response.blob()
  if (!archive.size || archive.size > 64 * 1024 * 1024) throw new Error('插件包大小须在 64 MiB 以内且不能为空')
  return new File([archive], plugin.pluginId + '-' + plugin.version + '.zip', { type: 'application/zip' })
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

export const uninstallPlugin = (id: InstalledPlugin['id']) =>
  request('/system/plugin/uninstall', RequestMethod.DELETE, { params: { id } })
