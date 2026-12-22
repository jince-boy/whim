import type { ApiResponse } from '@/api/contract'
import {
  decode,
  encode,
  loadTimeout,
  type PluginBridge,
  type PluginMount,
  type PluginInstance,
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

export interface PluginPageOptions extends PluginIdentity {
  /** 由宿主为当前已安装摘要分配的资源地址，根目录对应包内 frontend/。 */
  origin: string
  registration: PluginRegistration
  access: PluginAccess
  invoke: (request: PluginInvocation) => Promise<ApiResponse>
  onReady?: () => void
  onError?: (error: Error) => void
}

/** 根据已确认的归档加载原生页面。宿主按注册表路由 SDK 请求，服务端独立验权。 */
export function mountPluginPage(container: HTMLElement, options: PluginPageOptions) {
  const { pluginId, digest, page, origin, registration, invoke } = options
  const identity = { pluginId, digest, page }
  if (
    !isOrigin(origin, digest) ||
    !namePattern.test(pluginId) ||
    !namePattern.test(page) ||
    !/^[a-f0-9]{64}$/.test(digest) ||
    !Object.hasOwn(registration.pages, page)
  ) {
    throw new Error('插件站点、摘要或页面无效')
  }
  const entry = registration.pages[page]!
  if (
    !/^frontend\/(?:[a-zA-Z0-9_-]+\/)*[a-zA-Z0-9_-]+\.js$/.test(entry.entry) ||
    !Array.isArray(entry.operations) ||
    entry.operations.length > 128
  )
    throw new Error('该页面缺少原生模块入口，请安装适配原生 SDK 的新版本')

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

  const root = document.createElement('div')
  root.className = 'whim-plugin-root'
  root.dataset.pluginId = pluginId
  container.append(root)
  const pending = new Map<AbortController, string>()
  let context = project(options.access)
  let instance: PluginInstance | undefined
  let stylesheet: HTMLLinkElement | undefined
  let disposed = false
  const timer = window.setTimeout(() => fail('插件资源加载超时'), loadTimeout)

  function dispose() {
    if (disposed) return
    disposed = true
    clearTimeout(timer)
    for (const controller of pending.keys()) controller.abort()
    pending.clear()
    try {
      instance?.dispose?.()
    } finally {
      instance = undefined
      if (stylesheet) {
        stylesheet.onload = null
        stylesheet.onerror = null
        stylesheet.remove()
      }
      root.remove()
    }
  }

  function fail(message: string) {
    if (disposed) return
    dispose()
    options.onError?.(new Error(message))
  }

  // 本地 Vite 在导入入口时注入样式。发布包只使用当前摘要来源下的固定样式表。
  const development = origin === 'http://127.0.0.1:5174'
  const moduleUrl = new URL(development ? '/src/main.ts' : entry.entry.slice('frontend/'.length), origin)
  const styles = new Promise<void>((resolve, reject) => {
    if (development) return resolve()
    stylesheet = document.createElement('link')
    stylesheet.rel = 'stylesheet'
    stylesheet.crossOrigin = 'anonymous'
    stylesheet.referrerPolicy = 'no-referrer'
    stylesheet.href = new URL('/style.css', origin).href
    stylesheet.onload = () => resolve()
    stylesheet.onerror = () => reject(new Error('插件样式加载失败'))
    document.head.append(stylesheet)
  })

  const request: PluginBridge['request'] = async (method, path, input, file, signal) => {
    if (disposed || signal?.aborted) throw new DOMException('请求已取消', 'AbortError')
    const operation = routes.get(method + ' ' + path)
    if (!operation || !context.operations.includes(operation))
      throw new Error('当前页面无权执行此操作')
    const transport = registration.operations[operation]?.transport
    if (file && (!(file instanceof File) || !file.size || file.size > uploadLimit ||
      (transport !== 'upload' && transport !== 'optionalUpload')))
      throw new Error('该操作不允许上传此文件')
    if (!file && transport === 'upload') throw new Error('该操作必须上传文件')
    if (pending.size >= maxPending) throw new Error('插件并发请求过多')
    // 只把符合原有 JSON 大小及字段约束的普通业务参数交给后台。
    const data = decode(encode(input, requestLimit), requestLimit)
    const controller = new AbortController()
    pending.set(controller, operation)
    const timeout = AbortSignal.timeout(file ? uploadTimeout : requestTimeout)
    const combined = AbortSignal.any(signal ? [controller.signal, timeout, signal] : [controller.signal, timeout])
    try {
      const result = await invoke({ ...identity, operation, input: data, file, signal: combined })
      combined.throwIfAborted()
      return decode(encode({ code: result.code, message: result.message, data: result.data })) as unknown as ApiResponse
    } catch {
      if (timeout.aborted) throw new Error('插件请求超时')
      combined.throwIfAborted()
      throw new Error('插件操作执行失败')
    } finally {
      pending.delete(controller)
    }
  }

  async function mount() {
    try {
      const [module] = await Promise.all([
        import(/* @vite-ignore */ moduleUrl.href) as Promise<{ default: PluginMount }>,
        styles,
      ])
      // 动态导入完成前可能已切换页面或撤权，过期模块不可再创建应用。
      if (disposed) return
      if (typeof module.default !== 'function') return fail('插件未导出原生页面入口')
      instance = module.default(root, {
        context: structuredClone(context),
        request,
      })
      if (!instance || typeof instance.dispose !== 'function' || typeof instance.update !== 'function')
        return fail('插件未提供有效的页面生命周期')
      clearTimeout(timer)
      options.onReady?.()
    } catch {
      fail('插件页面加载失败，请检查模块版本和静态资源配置')
    }
  }

  void mount()
  return {
    dispose,
    update(access: PluginAccess) {
      if (disposed) return
      try {
        context = project(access)
        for (const [controller, operation] of pending) {
          if (!context.operations.includes(operation)) controller.abort()
        }
        instance?.update(structuredClone(context))
      } catch {
        fail('插件授权更新失败，请重新加载')
      }
    },
  }
}
