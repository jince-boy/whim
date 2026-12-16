import * as vue from 'vue'
import * as naiveUi from 'naive-ui'
import * as vueRouter from 'vue-router'
import { request, RequestMethod } from '@/api'
import { DataTable, TableAction, useDataTable } from '@/components/dataTable'
import { SearchForm, useSearchForm } from '@/components/searchForm'
import { useFormDialog } from '@/components/formDialog'
import { AppIcon, createIcon } from '@/components/appIcon'
import { message } from '@/plugins'
import { formatFileSize } from '@/views/system/file/utils'
import { providePluginContext, usePlugin } from './pluginContext'
import type { Workspace } from '@/views/plugin/workspace/hooks/types'

const runtime = Object.freeze({
  vue,
  naiveUi,
  vueRouter,
  sdk: Object.freeze({
    DataTable, TableAction, useDataTable, SearchForm, useSearchForm, useFormDialog,
    AppIcon, createIcon, message, formatFileSize, request, RequestMethod, usePlugin,
  }),
})

/** 仅加载宿主已授权启用的单文件页面，不接收外部入口 URL。 */
export async function loadNativePluginPage(source: string): Promise<vue.Component> {
  if (!source || new Blob([source]).size > 256 * 1024) {
    throw new Error('原生插件入口为空或超过 256 KiB')
  }
  const scope = globalThis as typeof globalThis & { __WHIM_NATIVE_V1__?: typeof runtime }
  if (!scope.__WHIM_NATIVE_V1__) {
    Object.defineProperty(scope, '__WHIM_NATIVE_V1__', { value: runtime })
  }
  const url = URL.createObjectURL(new Blob([source], { type: 'text/javascript' }))
  try {
    const module = (await import(/* @vite-ignore */ url)) as { default?: unknown; styles?: unknown }
    const page = module.default
    if (!page || (typeof page !== 'object' && typeof page !== 'function')) {
      throw new Error('原生插件入口必须默认导出 Vue 页面组件')
    }
    const styles = typeof module.styles === 'string' ? module.styles : ''
    return vue.defineComponent({
      name: 'NativePluginHost',
      props: {
        pluginId: { type: String, required: true },
        workspace: { type: Object as vue.PropType<Workspace>, required: true },
      },
      setup(props) {
        providePluginContext(props.pluginId, () => props.workspace)
        if (styles) {
          const style = document.createElement('style')
          style.textContent = styles
          style.dataset.whimPlugin = props.pluginId
          const attach = () => {
            if (!style.isConnected) document.head.append(style)
          }
          vue.onMounted(attach)
          vue.onActivated(attach)
          vue.onDeactivated(() => style.remove())
          vue.onScopeDispose(() => style.remove())
        }
        return () => vue.h(page as vue.Component)
      },
    })
  } finally {
    URL.revokeObjectURL(url)
  }
}
