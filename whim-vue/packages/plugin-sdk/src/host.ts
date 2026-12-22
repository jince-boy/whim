import type { ApiResponse } from '@/api/contract'
import {
  decode,
  encode,
  handshakeTimeout,
  isOperation,
  isOrigin,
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

export interface PluginFrameOptions extends PluginIdentity {
  title: string
  /** 由宿主为当前已安装摘要分配的独立站点，根目录对应包内 frontend/。 */
  origin: string
  registration: PluginRegistration
  access: PluginAccess
  invoke: (request: PluginInvocation) => Promise<ApiResponse>
  onError?: (error: Error) => void
}

/** 根据已校验的安装信息创建受限页面。插件只提供参数，宿主决定操作与目标实例。 */
export function mountPluginFrame(container: HTMLElement, options: PluginFrameOptions) {
  const { pluginId, digest, page, origin, registration, invoke } = options
  const identity = { pluginId, digest, page }
  if (
    !isOrigin(origin) ||
    !namePattern.test(pluginId) ||
    !namePattern.test(page) ||
    !/^[a-f0-9]{64}$/.test(digest) ||
    !Object.hasOwn(registration.pages, page)
  ) {
    throw new Error('插件站点、摘要或页面无效')
  }
  const entry = registration.pages[page]!
  if (
    !/^frontend\/(?:[a-zA-Z0-9_-]+\/)*[a-zA-Z0-9_-]+\.html$/.test(entry.entry) ||
    !Array.isArray(entry.operations) ||
    entry.operations.length > 128
  )
    throw new Error('插件页面登记无效')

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

  const session = crypto.randomUUID()
  const url = new URL(entry.entry.slice('frontend/'.length), origin)
  url.hash = new URLSearchParams({ ...identity, host: location.origin, session }).toString()
  const frame = document.createElement('iframe')
  frame.title = options.title
  frame.referrerPolicy = 'no-referrer'
  frame.sandbox.add('allow-scripts', 'allow-same-origin')
  frame.setAttribute(
    'allow',
    "camera 'none'; microphone 'none'; geolocation 'none'; payment 'none'",
  )
  frame.style.cssText = 'display:block;width:100%;height:100%;border:0'
  frame.src = url.href

  let context = project(options.access)
  let snapshot = encode({ type: 'context', context })
  const pending = new Map<number, { operation: string; controller: AbortController }>()
  let port: MessagePort | undefined
  let disposed = false
  let loaded = false
  let ready = false
  let lastId = 0
  const timer = window.setTimeout(() => fail('插件页面连接超时'), handshakeTimeout)

  function dispose() {
    if (disposed) return
    disposed = true
    clearTimeout(timer)
    window.removeEventListener('message', accept)
    window.removeEventListener('pagehide', dispose)
    frame.onload = null
    for (const request of pending.values()) request.controller.abort()
    pending.clear()
    port?.close()
    frame.remove()
  }

  function fail(message: string) {
    dispose()
    options.onError?.(new Error(message))
  }

  function reject(id: number, message: string) {
    port?.postMessage(encode({ type: 'error', id, message }))
  }

  async function dispatch(event: MessageEvent) {
    if (disposed) return
    try {
      const file = event.data?.file
      const message = decode(file instanceof File ? event.data.payload : event.data, requestLimit)
      const { type, id, method, path, input } = message
      if (typeof id !== 'number' || !Number.isSafeInteger(id) || id <= 0) throw new Error()
      if (type === 'cancel') {
        pending.get(id)?.controller.abort()
        pending.delete(id)
        return
      }
      if (
        type !== 'request' ||
        id <= lastId ||
        typeof method !== 'string' ||
        typeof path !== 'string' ||
        !input ||
        typeof input !== 'object' ||
        Array.isArray(input)
      )
        throw new Error()
      lastId = id
      const operation = routes.get(method + ' ' + path)
      if (!operation || !context.operations.includes(operation))
        return reject(id, '当前页面无权执行此操作')
      const transport = registration.operations[operation]?.transport
      if (file && (!(file instanceof File) || !file.size || file.size > uploadLimit ||
        (transport !== 'upload' && transport !== 'optionalUpload')))
        return reject(id, '该操作不允许上传此文件')
      if (!file && transport === 'upload') return reject(id, '请上传文件')
      if (pending.size >= maxPending) return reject(id, '插件并发请求过多')

      const controller = new AbortController()
      pending.set(id, { operation, controller })
      const timeout = window.setTimeout(() => {
        controller.abort()
        pending.delete(id)
        reject(id, '插件请求超时')
      }, file ? uploadTimeout : requestTimeout)
      controller.signal.addEventListener('abort', () => clearTimeout(timeout), { once: true })
      try {
        const response = await invoke({
          ...identity,
          operation,
          input: input as Record<string, unknown>,
          file,
          signal: controller.signal,
        })
        if (!controller.signal.aborted && !disposed) {
          const { code, message, data } = response
          port?.postMessage(encode({ type: 'response', id, result: { code, message, data } }))
        }
      } catch {
        // 宿主内部错误可能包含地址和认证信息，不向第三方转发。
        if (!controller.signal.aborted && !disposed) reject(id, '插件操作执行失败')
      } finally {
        clearTimeout(timeout)
        pending.delete(id)
      }
    } catch {
      fail('插件请求格式无效，连接已关闭')
    }
  }

  // 同时等待首个文档加载完成和正确窗口的握手，后续导航不得继承通道。
  function connect() {
    if (disposed || port || !loaded || !ready || !frame.contentWindow) return
    clearTimeout(timer)
    window.removeEventListener('message', accept)
    const channel = new MessageChannel()
    port = channel.port1
    port.onmessage = dispatch
    port.onmessageerror = () => fail('插件通信失败')
    frame.contentWindow.postMessage({ type: 'whim:connect', session, ...identity }, origin, [
      channel.port2,
    ])
    port.postMessage(snapshot)
  }

  function accept(event: MessageEvent) {
    if (event.source !== frame.contentWindow || event.origin !== origin) return
    const data = event.data
    if (
      data?.type !== 'whim:ready' ||
      data.session !== session ||
      data.pluginId !== pluginId ||
      data.digest !== digest ||
      data.page !== page
    )
      return
    ready = true
    connect()
  }

  frame.onload = () => {
    if (loaded) return fail('插件页面已导航，请重新打开')
    loaded = true
    connect()
  }
  window.addEventListener('message', accept)
  window.addEventListener('pagehide', dispose, { once: true })
  container.append(frame)
  return {
    dispose,
    update(access: PluginAccess) {
      if (disposed) throw new Error('插件页面已关闭')
      try {
        const next = project(access)
        snapshot = encode({ type: 'context', context: next })
        context = next
      } catch (error) {
        // 新授权无法下发时关闭旧页面，避免沿用过期授权。
        dispose()
        throw error
      }
      for (const [id, request] of pending) {
        if (context.operations.includes(request.operation)) continue
        request.controller.abort()
        pending.delete(id)
        reject(id, '插件操作权限已收回')
      }
      port?.postMessage(snapshot)
    },
  }
}
