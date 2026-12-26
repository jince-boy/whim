import { request, RequestMethod } from '@/api'
import type { PluginCommand, Workspace } from './types'

export function fetchWorkspace(pluginId: string, signal: AbortSignal) {
  return request<Workspace>('/system/plugin/workspace', RequestMethod.GET, {
    params: { pluginId },
    signal,
  })
}

/** 从服务端登记表取真实 HTTP 方法与路径，版本信息不混入业务参数。 */
export function invokeRoute({ command, operation, signal }: {
  command: PluginCommand
  operation: Workspace['registration']['operations'][string]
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

/** 文件和当前页面的授权信息随同一次请求提交。 */
export function uploadPluginFile({ command, signal, file }: { command: PluginCommand; signal: AbortSignal; file: File }) {
  const data = new FormData()
  data.append('command', new Blob([JSON.stringify(command)], { type: 'application/json' }))
  data.append('file', file)
  return request('/system/plugin/upload', RequestMethod.POST, { data, timeout: 120000, signal })
}
