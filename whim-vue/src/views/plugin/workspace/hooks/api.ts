import { request, RequestMethod } from '@/api'
import type { PluginRow, Workspace } from './types'

export function fetchWorkspace(pluginId: string, signal: AbortSignal) {
  return request<Workspace>('/system/plugin/workspace', RequestMethod.GET, {
    params: { pluginId },
    signal,
  })
}

export function invoke<T>(pluginId: string, operation: string, input: PluginRow, file?: File) {
  const command = { pluginId, operation, input }
  if (file) {
    const data = new FormData()
    data.append('command', new Blob([JSON.stringify(command)], { type: 'application/json' }))
    data.append('file', file)
    return request<T>('/system/plugin/upload', RequestMethod.POST, { data, timeout: 120000 })
  }
  return request<T>('/system/plugin/invoke', RequestMethod.POST, { data: command })
}
