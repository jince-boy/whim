import { downloadFile, request, RequestMethod } from '@/api'
import type { JavaWorkspace, PluginCommand, Workspace } from './types'

export function fetchWorkspace(pluginId: string, signal: AbortSignal) {
  return request<Workspace | JavaWorkspace>('/system/plugin/workspace', RequestMethod.GET, {
    params: { pluginId },
    signal,
  })
}

/** 从服务端登记表取真实 HTTP 方法与路径，版本信息不混入业务参数。 */
export function invokeRoute({ command, operation, signal }: {
  command: PluginCommand
  operation: JavaWorkspace['registration']['operations'][string]
  signal: AbortSignal
}) {
  const method = operation.method as RequestMethod
  return request('/system/pluginApi/' + command.pluginId + operation.path, method, {
    ...(method === RequestMethod.GET ? { params: command.input } : { data: command.input }),
    headers: {
      'X-Plugin-Revision': command.revision,
      'X-Plugin-Activation': command.activation,
      'X-Plugin-Page': command.page,
    },
    timeout: 30000,
    signal,
  })
}

/** 声明式操作和带附件的请求保留原有传输方式。 */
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
