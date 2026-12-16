import { inject, onScopeDispose, provide, type InjectionKey } from 'vue'
import { getPublicUrl, invoke } from '@/views/plugin/workspace/hooks/api'
import { useUserStore } from '@/stores/modules/user'
import type { InvocationOptions, PluginContext } from '../../packages/plugin-sdk'
import type { Workspace } from '@/views/plugin/workspace/hooks/types'

const pluginContext: InjectionKey<PluginContext> = Symbol('WhimPluginContext')

/** 每个工作区独立提供上下文，插件切换版本或关闭时取消尚未完成的请求。 */
export function providePluginContext(pluginId: string, workspace: () => Workspace) {
  const user = useUserStore()
  const revision = workspace().revision
  const lifetime = new AbortController()
  onScopeDispose(() => lifetime.abort())

  const context: PluginContext = {
    pluginId,
    version: workspace().version ?? '',
    revision: revision ?? '',
    hasOperation: operation => workspace().operations.includes(operation),
    hasCapability: capability => workspace().grants.includes(capability),
    hasPermission: permission => user.hasPermission(permission),
    getPublicUrl(endpoint, operation, params) {
      if (!context.hasCapability('plugin.public')) throw new Error('未授权公开分发')
      return getPublicUrl(pluginId, endpoint, operation, params)
    },
    async invoke<T>(operation: string, input: object = {}, options?: InvocationOptions) {
      if (lifetime.signal.aborted || revision !== workspace().revision) {
        throw new Error('插件页面已失效，请重新打开')
      }
      // 客户端提前反馈无权操作，实际授权以宿主每次服务端检查为准。
      if (!context.hasOperation(operation)) throw new Error('没有当前插件操作权限')
      const signal = options?.signal ? AbortSignal.any([lifetime.signal, options.signal]) : lifetime.signal
      if (options?.file && !context.hasCapability('plugin.files')) throw new Error('未授权上传附件')
      return invoke<T>(pluginId, operation, input, options?.file, signal)
    },
  }
  provide(pluginContext, Object.freeze(context))
}

/** 从当前页面的组件树获取插件上下文，禁止回退到其他标签的身份。 */
export function usePlugin(): PluginContext {
  const context = inject(pluginContext)
  if (!context) throw new Error('请在原生插件页面的 setup 中调用 usePlugin')
  return context
}
