import { createApp, defineComponent, h, type App, type Component } from 'vue'
import { createPinia, disposePinia, type Pinia } from 'pinia'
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
  NMessageProvider,
  NModalProvider,
  NNotificationProvider,
  dateZhCN,
  useMessage,
  zhCN,
} from 'naive-ui'
import { RequestMethod, type ApiResponse } from '@/api/contract'
import { currentContext, currentMessage, useThemeStore } from './context'
import { type PluginBridge, type PluginMount, type PluginNotice } from './protocol'
import './style.css'

export interface PluginAppOptions {
  pluginId: string
  page: string
  root: Component
  routes?: RouteRecordRaw[]
  setup?: (app: App, pinia: Pinia, router: Router) => void
}

export interface PluginRequestOptions {
  file?: File
  params?: object
  data?: object
  signal?: AbortSignal
}

let active: PluginBridge | undefined

/** 每次调用都使用当前页面的网关和操作授权，禁止拼接后台 URL。 */
export async function request<T = unknown>(
  url: string,
  method: RequestMethod = RequestMethod.GET,
  config: PluginRequestOptions = {},
): Promise<ApiResponse<T>> {
  const { params, data, signal, file } = config
  if (!active) throw new Error('插件页面尚未挂载')
  if (method === RequestMethod.GET ? data !== undefined : params !== undefined) {
    throw new Error('GET 使用 params，其他请求使用 data')
  }
  return active.request(method, url, params ?? data ?? {}, file, signal) as Promise<ApiResponse<T>>
}

/** 只将纯文本通知交给宿主展示，禁止跨文档传递渲染函数。 */
export function notifyHost(level: PluginNotice, content: string) {
  if (!active) throw new Error('插件页面尚未挂载')
  active.notify(level, content)
}

/** 由宿主标明插件来源并显示纯文本确认框，业务提交仍由调用方执行。 */
export async function confirmWithHost(content: string): Promise<boolean> {
  if (!active) throw new Error('插件页面尚未挂载')
  return active.confirm(content)
}

/** 在沙箱文档中创建 Vue 应用，表单、焦点和校验始终由本页面管理。 */
export function definePluginApp(options: PluginAppOptions): PluginMount {
  return (container, bridge) => {
    const { context } = bridge
    if (context.pluginId !== options.pluginId || context.page !== options.page)
      throw new Error('插件入口与已授权的页面不匹配')
    if (active) throw new Error('插件已有活动页面，请关闭后重试')

    const pinia = createPinia()
    const history = createMemoryHistory()
    const router = createRouter({
      history,
      routes: [{ path: '/', component: options.root }, ...(options.routes ?? [])],
    })
    const pageView = defineComponent(() => {
      currentMessage.value = useMessage()
      return () => h(RouterView)
    })
    const theme = useThemeStore()
    const app = createApp(() => {
      const chinese = currentContext.value?.language === 'zh-CN'
      return h(
        NConfigProvider,
        {
          theme: theme.getTheme,
          themeOverrides: theme.getThemeOverrides,
          locale: chinese ? zhCN : null,
          dateLocale: chinese ? dateZhCN : null,
        },
        () =>
          h(NMessageProvider, null, () =>
            h(NNotificationProvider, null, () =>
              h(NDialogProvider, null, () => h(NModalProvider, null, () => h(pageView))),
            ),
          ),
      )
    })

    let mounted = false
    function dispose() {
      if (active !== bridge) return
      active = undefined
      try {
        if (mounted) app.unmount()
      } finally {
        history.destroy()
        disposePinia(pinia)
        currentContext.value = undefined
        currentMessage.value = undefined
      }
    }

    active = bridge
    currentContext.value = context
    try {
      app.use(pinia).use(router)
      options.setup?.(app, pinia, router)
      app.mount(container)
      mounted = true
    } catch (error) {
      dispose()
      throw error
    }
    return {
      dispose,
      update(next) {
        if (active !== bridge || next.digest !== context.digest ||
          next.page !== context.page || next.pluginId !== context.pluginId)
          throw new Error('插件页面授权已失效')
        currentContext.value = next
      },
    }
  }
}
