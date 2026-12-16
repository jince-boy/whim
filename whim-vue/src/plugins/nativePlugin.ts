import * as vue from 'vue'
import * as naiveUi from 'naive-ui'
import * as vueRouter from 'vue-router'
import { request, RequestMethod } from '@/api'
import { DataTable, TableAction, useDataTable } from '@/components/dataTable'

const runtime = Object.freeze({
  vue,
  naiveUi,
  vueRouter,
  sdk: Object.freeze({ DataTable, TableAction, useDataTable, request, RequestMethod }),
})

/** 仅执行已通过宿主信任校验的受限单文件格式，不接收外部入口 URL。 */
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
    const module = (await import(/* @vite-ignore */ url)) as { default?: unknown }
    const page = module.default
    if (!page || (typeof page !== 'object' && typeof page !== 'function')) {
      throw new Error('原生插件入口必须默认导出 Vue 页面组件')
    }
    return page as vue.Component
  } finally {
    URL.revokeObjectURL(url)
  }
}
