import { downloadFile, request, RequestMethod } from '@/api'
import type { JavaWorkspace, PluginCommand, Workspace } from './types'

export function fetchWorkspace(pluginId: string, signal: AbortSignal) {
  return request<Workspace | JavaWorkspace>('/system/plugin/workspace', RequestMethod.GET, {
    params: { pluginId },
    signal,
  })
}

/** 普通请求和携带单个附件的请求共用操作参数和取消信号。 */
export function invoke<T = unknown>(command: PluginCommand, signal: AbortSignal, file?: File) {
  if (file) {
    const data = new FormData()
    data.append('command', new Blob([JSON.stringify(command)], { type: 'application/json' }))
    data.append('file', file)
    return request<T>('/system/plugin/upload', RequestMethod.POST, { data, timeout: 120000, signal })
  }
  return request<T>('/system/plugin/invoke', RequestMethod.POST, { data: command, timeout: 30000, signal })
}

/** 只访问宿主下载入口，响应文件名由受控的附件索引确定。 */
export function downloadAttachment(command: PluginCommand, signal: AbortSignal) {
  return downloadFile('/system/plugin/download', null, { data: command, method: RequestMethod.POST, signal, timeout: 120000 })
}
