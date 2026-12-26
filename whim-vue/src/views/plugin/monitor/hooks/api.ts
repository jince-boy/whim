import { request, RequestMethod } from '@/api'
import type { PluginMetrics } from './types'

/** 采集当前进程的插件快照，管理页只保留最新一份。 */
export async function getPluginMonitor(signal: AbortSignal) {
  const result = await request<PluginMetrics[]>('/system/plugin/monitor', RequestMethod.GET, { signal })
  return { ...result, data: { sampledAt: Date.now(), plugins: result.data } }
}

export const resetPluginCircuit = (id: PluginMetrics['id']) =>
  request('/system/plugin/resetCircuit', RequestMethod.POST, { params: { id } })
