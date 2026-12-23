import type { ApiResponse } from '@/api/contract'
import { createPluginFrame } from './frame'
import {
  decode,
  encode,
  loadTimeout,
  type PluginNotice,
  isOperation,
  maxPending,
  namePattern,
  requestLimit,
  requestTimeout,
  uploadTimeout,
  uploadLimit,
  type PluginAccess,
  type PluginContext,
  type PluginIdentity,
  type PluginRegistration,
} from './protocol'

export type { PluginAccess, PluginContext, PluginIdentity, PluginRegistration } from './protocol'

export interface PluginInvocation extends PluginIdentity {
  file?: File
  operation: string
  input: Record<string, unknown>
  signal: AbortSignal
}

export interface PluginPageOptions extends PluginIdentity {
  apiBase: string
  resourceBase: string
  title: string
  notify: (level: PluginNotice, content: string) => void
  confirm: (content: string, signal: AbortSignal) => Promise<boolean>
  registration: PluginRegistration
  access: PluginAccess
  invoke: (request: PluginInvocation) => Promise<ApiResponse>
  onReady?: () => void
  onError?: (error: Error) => void
}

/** 每个页面独占沙箱和消息端口。只使用宿主注册表和授权，服务端独立复核。 */
export function mountPluginPage(container: HTMLElement, options: PluginPageOptions) {
  const { pluginId, digest, page, registration, invoke } = options
  const identity = { pluginId, digest, page }
  if (
    !namePattern.test(pluginId) ||
    !namePattern.test(page) ||
    !/^[a-f0-9]{64}$/.test(digest) ||
    !Object.hasOwn(registration.pages, page)
  ) {
    throw new Error('插件标识、摘要或页面无效')
  }
  const entry = registration.pages[page]!
  if (
    !/^frontend\/(?:[a-zA-Z0-9_-]+\/)*[a-zA-Z0-9_-]+\.js$/.test(entry.entry) ||
    !Array.isArray(entry.operations) ||
    entry.operations.length > 128
  )
    throw new Error('该页面缺少模块入口，请安装适配前端 SDK 的新版本')

  const routes = new Map<string, string>()
  for (const name of entry.operations) {
    const spec = registration.operations[name]
    if (
      !namePattern.test(name) ||
      !Object.hasOwn(registration.operations, name) ||
      !spec ||
      !isOperation(spec)
    ) {
      throw new Error('插件操作登记无效')
    }
    const key = spec.method + ' ' + spec.path
    if (routes.has(key)) throw new Error('插件页面操作路由重复')
    routes.set(key, name)
  }

  /** 只复制约定字段，即使调用方传入更大的响应对象也不转发额外属性。 */
  function project(access: PluginAccess): PluginContext {
    const { dark, primaryColor, tableBordered } = access.theme
    if (!/^#[0-9a-f]{6}$/i.test(primaryColor)) throw new Error('插件主题颜色无效')
    const dictionaries = Object.fromEntries(
      Object.entries(access.dictionaries ?? {}).map(([key, items]) => [
        key,
        items.map(({ label, value, listClass }) => ({ label, value, listClass })),
      ]),
    )
    return {
      ...identity,
      operations: [...routes.values()].filter((name) => access.operations.includes(name)),
      language: access.language,
      publicBase: access.publicBase,
      theme: { dark, primaryColor, tableBordered },
      displayName: access.displayName,
      roleCode: access.roleCode?.map((code) => String(code)),
      menus: access.menus?.map(({ page, title }) => ({ page, title })),
      dictionaries,
    }
  }

  const pending = new Map<number, { controller: AbortController; operation: string }>()
  let context = project(options.access)
  let disposed = false
  let ready = false
  let confirmation: AbortController | undefined
  let lastNotice = 0
  const frame = createPluginFrame(container, options, entry.entry, context, receive, fail)
  const timer = window.setTimeout(() => fail('插件资源加载超时'), loadTimeout)

  function dispose() {
    if (disposed) return
    disposed = true
    clearTimeout(timer)
    confirmation?.abort()
    for (const { controller } of pending.values()) controller.abort()
    pending.clear()
    frame.dispose()
  }

  function fail(message: string) {
    if (disposed) return
    dispose()
    options.onError?.(new Error(message))
  }

  /** 不接受子窗口提供的 URL、身份、请求头或授权批次。 */
  async function dispatch(id: number, data: Record<string, unknown>) {
    if (pending.has(id)) return
    const { method, path, file } = data
    const operation = typeof method === 'string' && typeof path === 'string'
      ? routes.get(method + ' ' + path) : undefined
    const transport = operation && registration.operations[operation]?.transport
    const reject = (error: string) => frame.send({ type: 'result', id, error })
    if (!operation || !context.operations.includes(operation)) return reject('当前页面无权执行此操作')
    if (file !== undefined && (!(file instanceof File) || !file.size || file.size > uploadLimit ||
      (transport !== 'upload' && transport !== 'optionalUpload'))) return reject('该操作不允许上传此文件')
    if (!file && transport === 'upload') return reject('该操作需要上传文件')
    if (pending.size >= maxPending) return reject('插件并发请求过多')

    const controller = new AbortController()
    pending.set(id, { controller, operation })
    const timeout = AbortSignal.timeout(file ? uploadTimeout : requestTimeout)
    const signal = AbortSignal.any([controller.signal, timeout])
    try {
      const input = decode(data.input, requestLimit)
      const result = await invoke({ ...identity, operation, input, file, signal })
      signal.throwIfAborted()
      const response = decode(encode({ code: result.code, message: result.message, data: result.data }))
      frame.send({ type: 'result', id, result: response })
    } catch {
      reject(timeout.aborted ? '插件请求超时' : '插件操作执行失败')
    } finally {
      pending.delete(id)
    }
  }

  /** 消息只允许有限的宿主操作，界面文本不能携带 HTML 或渲染回调。 */
  function receive(data: Record<string, unknown>) {
    if (disposed || !data || typeof data !== 'object') return
    const { type, id, level, content } = data
    if (type === 'request' && typeof id === 'number' && Number.isSafeInteger(id) && id > 0) {
      void dispatch(id, data)
    } else if (type === 'cancel' && typeof id === 'number') {
      pending.get(id)?.controller.abort()
    } else if (type === 'ready' && !ready) {
      ready = true
      clearTimeout(timer)
      options.onReady?.()
      // Vue 移除加载占位后再计算实际可用高度。
      requestAnimationFrame(frame.layout)
    } else if (type === 'overlay' && typeof data.visible === 'boolean') {
      if (data.visible) confirmation?.abort()
      frame.setOverlay(data.visible)
    } else if (type === 'confirm' && typeof id === 'number' && Number.isSafeInteger(id) && id > 0) {
      // 只允许一层宿主确认，禁止插件叠加遮挡宿主操作或提供自定义按钮、标题和回调。
      if (!ready || confirmation || frame.hasOverlay || typeof content !== 'string' ||
        !content.trim() || content.length > 500) {
        frame.send({ type: 'result', id, result: false })
        return
      }
      confirmation = new AbortController()
      void options.confirm(content, confirmation.signal).then(
        result => frame.send({ type: 'result', id, result }),
        () => frame.send({ type: 'result', id, result: false }),
      ).finally(() => { confirmation = undefined })
    } else if (type === 'notice' && typeof content === 'string' && content.length <= 500 &&
      (level === 'info' || level === 'success' || level === 'warning' || level === 'error') &&
      Date.now() - lastNotice >= 500) {
      lastNotice = Date.now()
      options.notify(level, content)
    } else if (type === 'failed' || type === 'leave') {
      fail('插件页面已离开或加载失败，请重新打开')
    }
  }

  return {
    dispose,
    update(access: PluginAccess) {
      if (disposed) return
      try {
        context = project(access)
        for (const { controller, operation } of pending.values()) {
          if (!context.operations.includes(operation)) controller.abort()
        }
        frame.send({ type: 'context', context })
      } catch {
        fail('插件授权更新失败，请重新加载')
      }
    },
  }
}
