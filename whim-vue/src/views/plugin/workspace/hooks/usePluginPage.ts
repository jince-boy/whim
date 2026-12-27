import { computed, onErrorCaptured, onScopeDispose, ref, shallowRef, useTemplateRef, watch, type Component } from 'vue'
import { darkTheme, useDialog } from 'naive-ui'
import { useDictStore } from '@/stores/modules/dict'
import { useUserStore } from '@/stores/modules/user'
import { useAuthStore } from '@/stores/modules/auth'
import { useThemeStore } from '@/stores/modules/theme'
import { message } from '@/plugins'
import type { ApiResponse } from '@/api'
import { mountPluginPage, type PluginAccess } from '../../../../../packages/plugin-sdk/src/host'
import { fetchWorkspace, invokeRoute, uploadPluginFile } from './api'
import type { Workspace } from './types'

/** 只在宿主侧调用带登录态的业务网关，插件页面接收当前授权的操作名。 */
export function usePluginPage(props: { pluginId: string; pageKey: string; workspace: Workspace }) {
  const theme = useThemeStore()
  const auth = useAuthStore()
  const user = useUserStore()
  const dict = useDictStore()
  const nativePage = shallowRef<Component | null>(null)
  const dialog = useDialog()
  const container = useTemplateRef<HTMLElement>('container')
  const error = ref('')
  const loading = ref(true)
  const uploadLimit = ref(props.workspace.uploadLimit)
  const controller = new AbortController()
  let mountedPage: ReturnType<typeof mountPluginPage> | undefined
  let timer: number | undefined
  let checking = false

  function close(reason: string) {
    loading.value = false
    error.value = reason
    mountedPage?.dispose()
    mountedPage = undefined
    controller.abort()
    clearTimeout(timer)
  }

  const access = computed<PluginAccess>(() => ({
    operations: Object.keys(props.workspace.registration.operations),
    uploadLimit: uploadLimit.value,
    publicBase: new URL((import.meta.env.VITE_API_BASE_URL || '').replace(/\/$/, '') + '/pluginPublic/', location.origin).href,
    language: 'zh-CN',
    displayName: user.user?.name || user.user?.username,
    roleCode: user.roleCode,
    dictionaries: Object.fromEntries(dict.dictionaries),
    theme: {
      dark: theme.getTheme === darkTheme,
      primaryColor: theme.config.primaryColor,
      tableBordered: theme.config.tableBordered,
    },
    menus: Object.entries(props.workspace.registration.pages).map(([page, item]) => ({ page, title: item.title || page })),
  }))

  // 网关对每次操作即时验权；空闲页面也要主动撤下过期文档，不重试任何业务写入。
  async function checkRelease() {
    if (controller.signal.aborted || checking) return
    checking = true
    clearTimeout(timer)
    try {
      const { data, code } = await fetchWorkspace(props.pluginId, controller.signal)
      if (controller.signal.aborted) return
      if (code !== 200 || data.activation !== props.workspace.activation ||
        data.resourceBase !== props.workspace.resourceBase || data.revision !== props.workspace.revision ||
        JSON.stringify(data.registration) !== JSON.stringify(props.workspace.registration)) {
        close('插件版本或授权已变更，请重新打开页面')
        return
      }
      uploadLimit.value = data.uploadLimit
      timer = window.setTimeout(checkRelease, 15000)
    } catch {
      if (!controller.signal.aborted) close('当前插件已停用或连接不可用，请重新打开页面')
    } finally {
      checking = false
    }
  }

  /** 同一登录用户只显示当前版本的插件纯文本，授权变化由服务端重新裁定。 */
  function handleEvent(event: Event) {
    if (!(event instanceof CustomEvent) || typeof event.detail !== 'string') return
    try {
      const data = JSON.parse(event.detail)
      if (data?.digest !== props.workspace.revision) return
      if (event.type === 'plugin.changed') void checkRelease()
      else if (typeof data.message === 'string') message.info(`${props.workspace.name} · ${data.message}`)
    } catch {
      // 非法事件不参与权限判断。
    }
  }

  window.addEventListener('plugin.changed', handleEvent, { signal: controller.signal })
  window.addEventListener('plugin.message', handleEvent, { signal: controller.signal })

  watch(container, element => {
    mountedPage?.dispose()
    mountedPage = undefined
    if (!element || controller.signal.aborted) return
    loading.value = true
    const workspace = props.workspace
    // 已运行的宿主仍负责安装、授权及版本核验。联调管理端仅替换本次验包的同摘要前端。
    const localPage = location.origin === 'http://localhost:5173' &&
      workspace.revision === import.meta.env.VITE_WHIM_DEV_DIGEST &&
      workspace.resourceBase === '/pluginPublic/assets/' + workspace.revision + '/'
    try {
      mountedPage = mountPluginPage(element, {
        pluginId: props.pluginId,
        page: props.pageKey,
        onReady: () => { loading.value = false },
        digest: workspace.revision,
        apiBase: import.meta.env.VITE_API_BASE_URL,
        resourceBase: localPage ? 'http://127.0.0.1:5174/' : workspace.resourceBase,
        render: component => { nativePage.value = component },
        notify: (level, content) => message[level](workspace.name + ' · ' + content),
        confirm: (content, signal) => new Promise<boolean>((resolve) => {
          // 使用宿主固定标题和按钮，所有取消路径（包括切换版本）均返回未确认。
          const prompt = dialog.warning({
            title: '插件确认 · ' + workspace.name,
            content,
            positiveText: '确定',
            negativeText: '取消',
            onPositiveClick: () => { resolve(true) },
            onAfterLeave: () => {
              signal.removeEventListener('abort', cancel)
              resolve(false)
            },
          })
          function cancel() {
            prompt.destroy()
            resolve(false)
          }
          signal.addEventListener('abort', cancel, { once: true })
        }),
        registration: workspace.registration,
        access: access.value,
        onError: cause => close(cause.message),
        async invoke({ pluginId, digest, page, operation, input, signal, file }) {
          const command = { pluginId, revision: digest, activation: workspace.activation, page, operation, input }
          const result = file
            ? await uploadPluginFile({ command, signal, file })
            : await invokeRoute({ command, operation: workspace.registration.operations[operation]!, signal })
          if (result.code !== 200) throw new Error(result.message)
          const payload = result.data
          // 插件控制器既可返回项目 Result，也可返回普通业务值。
          if (payload && typeof payload === 'object' && 'code' in payload && typeof payload.code === 'number' &&
            'message' in payload && typeof payload.message === 'string') return payload as ApiResponse
          return result
        },
      })
    } catch (cause) {
      close(cause instanceof Error ? cause.message : '无法加载插件页面')
    }
  }, { flush: 'post' })

  watch(access, value => mountedPage?.update(value))
  watch(() => auth.getToken, () => close('登录会话已变更，请重新打开页面'), { flush: 'sync' })
  timer = window.setTimeout(checkRelease, 15000)
  // 插件渲染失败时撤下当前工作区，后台导航仍可使用。
  onErrorCaptured(() => {
    close('插件页面运行异常，请重新加载或联系插件作者')
    return false
  })
  onScopeDispose(() => close(''))
  return { error, loading, nativePage }
}
