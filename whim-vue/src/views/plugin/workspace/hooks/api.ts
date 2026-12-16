import { request, RequestMethod } from '@/api'
import type { Workspace } from './types'

export function fetchWorkspace(pluginId: string, signal: AbortSignal) {
  return request<Workspace>('/system/plugin/workspace', RequestMethod.GET, {
    params: { pluginId },
    signal,
  })
}

/** 普通请求和携带单个附件的请求共用操作参数和取消信号。 */
export function invoke<T>(pluginId: string, operation: string, input: object, file?: File, signal?: AbortSignal) {
  const command = { pluginId, operation, input }
  if (file) {
    const data = new FormData()
    data.append('command', new Blob([JSON.stringify(command)], { type: 'application/json' }))
    data.append('file', file)
    return request<T>('/system/plugin/upload', RequestMethod.POST, { data, timeout: 120000, signal })
  }
  return request<T>('/system/plugin/invoke', RequestMethod.POST, { data: command, timeout: 30000, signal })
}

/** 使用当前部署的 API 前缀生成公开地址，插件身份不能被自定义参数覆盖。 */
export function getPublicUrl(pluginId: string, endpoint: 'query' | 'download', operation: string,
  params: Record<string, unknown> = {}) {
  const base = new URL((import.meta.env.VITE_API_BASE_URL || '/').replace(/\/?$/, '/'), location.origin)
  const url = new URL('pluginPublic/' + endpoint, base)
  for (const [key, value] of Object.entries(params)) url.searchParams.set(key, String(value))
  url.searchParams.set('pluginId', pluginId)
  url.searchParams.set('operation', operation)
  return url.href
}
