import { request, RequestMethod } from '@/api'
import type { TablePage, TablePageQuery } from '@/components/dataTable'
import type { InstalledPlugin, MarketPlugin, PluginActivation, PluginDetail, PluginMarket } from './types'

/** 在统一错误提示弹出前处理宿主和远程市场的展示文案，保留包格式要求与具体失败原因。 */
function parseReviver(key: string, value: unknown) {
  if (key === 'activationIssues' && Array.isArray(value)) {
    return value.map((issue: string) => issue.replace(/^旧版安装包/, '安装包'))
  }
  if (typeof value !== 'string') return value
  if (key === 'description') {
    return value.replace(/(?:需要|支持|要求)\s*(?:平台\s*)?API\s*v?\d+(?:\.\d+)*[。.]?/gi, '').trim()
  }
  if (key !== 'message') return value
  const message = value.replace(/^API\s*v?\d+\s*(?=插件包)/i, '')
  return /API\s*(?:v?\d|版本|Versions)|manifestVersion/i.test(message)
    ? '插件包格式不受支持，请检查插件清单'
    : message
}

export const fetchPluginMarket = (signal: AbortSignal) =>
  request<PluginMarket>('/system/plugin/market', RequestMethod.GET, { signal, timeout: 40000, parseReviver })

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
  request<PluginDetail>('/system/plugin/detail', RequestMethod.GET, { params: { id }, signal, timeout: 45000, parseReviver })

export function installPlugin(file: File) {
  const data = new FormData()
  data.append('file', file)
  return request<string>('/system/plugin/install', RequestMethod.POST, { data, timeout: 120000, parseReviver })
}

export const configurePlugin = (data: PluginActivation) =>
  request('/system/plugin/configure', RequestMethod.POST, { data, timeout: 150000, parseReviver })

export const uninstallPlugin = (params: { id: InstalledPlugin['id']; keepData: boolean }) =>
  request<boolean>('/system/plugin/uninstall', RequestMethod.DELETE, { params, timeout: 60000 })
