import { RequestMethod, type ApiResponse } from '@/api/contract'

export interface PluginIdentity {
  pluginId: string
  digest: string
  page: string
}

export interface PluginOperation {
  transport?: 'upload' | 'optionalUpload'
  method: `${RequestMethod}`
  path: string
}

export interface PluginRegistration {
  operations: Record<string, PluginOperation>
  pages: Record<string, { entry: string; operations: string[]; title?: string }>
}

export interface PluginDictionaryItem {
  label: string
  value: string
  listClass: 'default' | 'primary' | 'success' | 'warning' | 'error' | 'info'
}

/** 仅传递对当前插件公开的字段，不接收整个用户或菜单对象。 */
export interface PluginAccess {
  publicBase?: string
  /** 宿主单文件上传上限（字节）。旧宿主未提供时由服务端裁定。 */
  uploadLimit?: number
  operations: string[]
  language: 'zh-CN' | 'en-US'
  theme: { dark: boolean; primaryColor: string; tableBordered: boolean }
  displayName?: string
  roleCode?: string[]
  menus?: { page: string; title: string }[]
  dictionaries?: Record<string, PluginDictionaryItem[]>
}

export type PluginContext = PluginIdentity & PluginAccess

export type PluginNotice = 'success' | 'info' | 'warning' | 'error'

/** 联调页面和自定义路由使用独立 Vue 应用，普通页面由宿主直接挂载。 */
export interface PluginBridge {
  render?: (component: import('vue').Component | null) => void
  context: PluginContext
  notify: (level: PluginNotice, content: string) => void
  confirm: (content: string) => Promise<boolean>
  request: (
    method: RequestMethod,
    path: string,
    input: object,
    file?: File,
    signal?: AbortSignal,
  ) => Promise<ApiResponse>
}

export interface PluginInstance {
  update(context: PluginContext): void
  dispose(): void
}

export const pluginBridgeVersion = 1
export type PluginMount = {
  (container: HTMLElement, bridge: PluginBridge): PluginInstance
  readonly bridgeVersion: number
}

/** 路由必须同时指向已授权的插件和具体页面。 */
export const pluginPagePath = /^\/plugins\/([a-z][A-Za-z0-9]{0,63})\/([a-z][A-Za-z0-9]{0,63})$/
export const namePattern = /^[a-z][a-zA-Z0-9]{0,63}$/
export const requestLimit = 64 * 1024
export const responseLimit = 1024 * 1024
export const loadTimeout = 15000
export const requestTimeout = 30000
export const uploadTimeout = 120000
export const maxPending = 16

export function isOperation(value: PluginOperation): boolean {
  return (
    Object.values(RequestMethod).includes(value.method as RequestMethod) &&
    /^(?:\/[a-z][a-zA-Z0-9]{0,63}){1,16}$/.test(value.path)
  )
}

export function encode(value: unknown, limit = responseLimit): string {
  const json = JSON.stringify(value)
  if (
    typeof json !== 'string' ||
    json.length > limit ||
    new TextEncoder().encode(json).length > limit
  ) {
    throw new Error('插件消息超出大小限制')
  }
  return json
}

export function decode(json: unknown, limit = responseLimit): Record<string, unknown> {
  if (
    typeof json !== 'string' ||
    json.length > limit ||
    new TextEncoder().encode(json).length > limit
  ) {
    throw new Error('插件消息格式或大小不符合要求')
  }
  const message = JSON.parse(json, (key, value) => {
    if (['__proto__', 'constructor', 'prototype'].includes(key)) throw new Error('不支持的消息字段')
    return value
  })
  if (!message || typeof message !== 'object' || Array.isArray(message))
    throw new Error('插件消息无效')
  return message
}
