import type { ApiResponse } from './http.js'

export type PluginCapability = 'organization.read' | 'employee.summary.read' | 'plugin.storage' | 'plugin.files' | 'plugin.public'

export interface InvocationOptions {
  signal?: AbortSignal
  file?: File
}

/** 授权来自当前工作区。后端会在每次操作时重新检查身份和授权。 */
export interface PluginContext {
  readonly pluginId: string
  readonly version: string
  readonly revision: string
  hasOperation(operation: string): boolean
  hasCapability(capability: PluginCapability): boolean
  hasPermission(permission: string): boolean
  getPublicUrl(endpoint: 'query' | 'download', operation: string, params?: Record<string, string | number>): string
  invoke<T = unknown>(operation: string, input?: object, options?: InvocationOptions): Promise<ApiResponse<T>>
}

/** 操作表以清单中的操作码为键，分别声明输入和输出类型。 */
type OperationMap<T> = { [K in keyof T]: { input: object | void; output: unknown } }

export type TypedPluginContext<T extends OperationMap<T>> = Omit<PluginContext, 'invoke' | 'hasOperation'> & {
  hasOperation(operation: keyof T & string): boolean
  invoke<K extends keyof T & string>(
    operation: K,
    ...args: T[K]['input'] extends void
      ? [input?: undefined, options?: InvocationOptions]
      : [input: T[K]['input'], options?: InvocationOptions]
  ): Promise<ApiResponse<T[K]['output']>>
}

/** 在插件页面 setup 中获取上下文，事件处理器可复用此对象。 */
export function usePlugin(): PluginContext
export function usePlugin<T extends OperationMap<T>>(): TypedPluginContext<T>
