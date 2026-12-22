import { createApp, defineComponent, h, type App, type Component } from 'vue'
import { createPinia, type Pinia } from 'pinia'
import {
  createMemoryHistory,
  createRouter,
  RouterView,
  type RouteRecordRaw,
  type Router,
} from 'vue-router'
import {
  NConfigProvider,
  NDialogProvider,
  NGlobalStyle,
  NMessageProvider,
  NModalProvider,
  NNotificationProvider,
  dateZhCN,
  useMessage,
  zhCN,
} from 'naive-ui'
import { RequestMethod, type ApiResponse } from '@/api/contract'
import { currentContext, currentMessage, useThemeStore } from './context'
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
  type PluginContext,
  type PluginIdentity,
} from './protocol'
import './style.css'

export interface PluginAppOptions {
  pluginId: string
  page: string
  root: Component
  routes?: RouteRecordRaw[]
  target?: string | HTMLElement
  setup?: (app: App, pinia: Pinia, router: Router) => void
}

export interface PluginRequestOptions {
  file?: File
  params?: object
  data?: object
  signal?: AbortSignal
}

let port: MessagePort | undefined
let connecting = false
let nextId = 0
const pending = new Map<number, (error?: Error, result?: ApiResponse) => void>()

/** 方法和路径只标识已登记的操作。不允许拼接 URL、转发请求头或覆盖认证。 */
export async function request<T = unknown>(
  url: string,
  method: RequestMethod = RequestMethod.GET,
  config: PluginRequestOptions = {},
): Promise<ApiResponse<T>> {
  const channel = port
  if (!channel || !currentContext.value) throw new Error('插件页面尚未连接')
  if (!isOperation({ method, path: url })) throw new Error('插件请求路径或方法无效')
  if (pending.size >= maxPending) throw new Error('插件并发请求过多')
  const { params, data, signal, file } = config
  if (file && (!(file instanceof File) || !file.size || file.size > uploadLimit))
    throw new Error('请选择非空且不超过 20 MiB 的文件')
  if (signal?.aborted) throw new DOMException('请求已取消', 'AbortError')
  if (method === RequestMethod.GET ? data !== undefined : params !== undefined) {
    throw new Error('GET 使用 params，其他请求使用 data')
  }
  const input = params ?? data ?? {}
  if (Object.prototype.toString.call(input) !== '[object Object]')
    throw new Error('插件请求需要业务参数对象')
  const id = ++nextId
  const payload = encode({ type: 'request', id, method, path: url, input }, requestLimit)
  return new Promise<ApiResponse<T>>((resolve, reject) => {
    const cancel = () => {
      channel.postMessage(encode({ type: 'cancel', id }))
      finish(new DOMException('请求已取消', 'AbortError'))
    }
    function finish(error?: Error, result?: ApiResponse) {
      pending.delete(id)
      clearTimeout(timer)
      signal?.removeEventListener('abort', cancel)
      if (error) reject(error)
      else resolve(result as ApiResponse<T>)
    }
    const timer = window.setTimeout(() => {
      channel.postMessage(encode({ type: 'cancel', id }))
      finish(new Error('插件请求超时'))
    }, file ? uploadTimeout : requestTimeout)
    pending.set(id, finish)
    signal?.addEventListener('abort', cancel, { once: true })
    channel.postMessage(file ? { payload, file } : payload)
  })
}

function connect(identity: PluginIdentity, host: string, session: string, dispose: () => void) {
  return new Promise<void>((resolve, reject) => {
    const timer = window.setTimeout(() => fail('连接宿主超时'), handshakeTimeout)
    function fail(message: string) {
      clearTimeout(timer)
      window.removeEventListener('message', accept)
      dispose()
      reject(new Error(message))
    }

    function accept(event: MessageEvent) {
      if (event.source !== window.parent || event.origin !== host) return
      const value = event.data
      if (
        value?.type !== 'whim:connect' ||
        value.session !== session ||
        value.page !== identity.page ||
        value.digest !== identity.digest ||
        value.pluginId !== identity.pluginId ||
        event.ports.length !== 1
      )
        return
      window.removeEventListener('message', accept)
      port = event.ports[0]!
      port.onmessageerror = () => fail('插件通信失败')
      port.onmessage = (event) => {
        try {
          const { type, id, context, result, message } = decode(event.data)
          if (type === 'context') {
            const next = context as PluginContext
            if (
              next.pluginId !== identity.pluginId ||
              next.digest !== identity.digest ||
              next.page !== identity.page ||
              !Array.isArray(next.operations) ||
              !next.theme
            )
              throw new Error()
            currentContext.value = next
            document.documentElement.lang = next.language
            document.documentElement.style.setProperty('--primary-color', next.theme.primaryColor)
            clearTimeout(timer)
            resolve()
            return
          }
          if (typeof id !== 'number' || !Number.isSafeInteger(id)) throw new Error()
          const finish = pending.get(id)
          if (!finish) return
          if (type === 'error' && typeof message === 'string') return finish(new Error(message))
          if (type !== 'response' || typeof (result as ApiResponse)?.code !== 'number')
            throw new Error()
          finish(undefined, result as ApiResponse)
        } catch {
          fail('宿主响应格式无效')
        }
      }
    }

    window.addEventListener('message', accept)
    window.parent.postMessage({ type: 'whim:ready', ...identity, session }, host)
  })
}

/** 完成握手后才创建应用，路由使用内存历史，避免覆盖页面通道的初始化信息。 */
export async function mountPluginApp(options: PluginAppOptions) {
  if (connecting || port) throw new Error('当前页面已经连接')
  const hash = new URLSearchParams(location.hash.slice(1))
  const host = hash.get('host') ?? ''
  const session = hash.get('session') ?? ''
  const digest = hash.get('digest') ?? ''
  const { pluginId, page, root } = options
  if (
    window.parent === window ||
    !isOrigin(host) ||
    !/^[a-f0-9-]{36}$/.test(session) ||
    !/^[a-f0-9]{64}$/.test(digest) ||
    !namePattern.test(pluginId) ||
    !namePattern.test(page) ||
    hash.get('pluginId') !== pluginId ||
    hash.get('page') !== page
  ) {
    throw new Error('请从 Whim 打开已授权的插件页面')
  }
  connecting = true
  let app: App | undefined
  function dispose() {
    window.removeEventListener('pagehide', dispose)
    for (const finish of pending.values()) finish(new Error('插件页面已关闭'))
    port?.close()
    port = undefined
    connecting = false
    app?.unmount()
    app = undefined
    currentContext.value = undefined
    currentMessage.value = undefined
  }

  try {
    await connect({ pluginId, digest, page }, host, session, dispose)
    window.addEventListener('pagehide', dispose, { once: true })
    const pinia = createPinia()
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [{ path: '/', component: root }, ...(options.routes ?? [])],
    })
    const pageView = defineComponent(() => {
      currentMessage.value = useMessage()
      return () => h(RouterView)
    })
    const theme = useThemeStore()
    const application = createApp(() => {
      const chinese = currentContext.value?.language === 'zh-CN'
      return h(
        NConfigProvider,
        {
          theme: theme.getTheme,
          themeOverrides: theme.getThemeOverrides,
          locale: chinese ? zhCN : null,
          dateLocale: chinese ? dateZhCN : null,
        },
        {
          default: () => [
            h(NGlobalStyle),
            h(NMessageProvider, null, () =>
              h(NNotificationProvider, null, () =>
                h(NDialogProvider, null, () => h(NModalProvider, null, () => h(pageView))),
              ),
            ),
          ],
        },
      )
    })
    application.use(pinia).use(router)
    options.setup?.(application, pinia, router)
    await router.isReady()
    if (!port) throw new Error('插件连接已关闭')
    app = application
    app.mount(options.target ?? '#app')
    return { app, pinia, router, dispose }
  } catch (error) {
    dispose()
    throw error
  }
}
