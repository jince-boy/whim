import type { ApiResponse } from '@/api/contract'
import * as vue from 'vue'
import * as router from 'vue-router'
import * as pinia from 'pinia'
import * as naive from 'naive-ui'
import * as axios from 'axios'
import { pluginBridgeVersion, type PluginBridge, type PluginInstance, type PluginMount } from './protocol'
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
  render?: (component: vue.Component | null) => void
  notify: (level: PluginNotice, content: string) => void
  confirm: (content: string, signal: AbortSignal) => Promise<boolean>
  registration: PluginRegistration
  access: PluginAccess
  invoke: (request: PluginInvocation) => Promise<ApiResponse>
  onReady?: () => void
  onError?: (error: Error) => void
}

/** 按已启用版本挂载原生 Vue 模块，页面共享后台组件和依赖，服务端逐次验权。 */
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
      uploadLimit: access.uploadLimit,
      theme: { dark, primaryColor, tableBordered },
      displayName: access.displayName,
      roleCode: access.roleCode?.map((code) => String(code)),
      menus: access.menus?.map(({ page, title }) => ({ page, title })),
      dictionaries,
    }
  }

  const { resourceBase, apiBase } = options
  const development = location.origin === 'http://localhost:5173' && resourceBase === 'http://127.0.0.1:5174/'
  if (!development && (resourceBase !== '/pluginPublic/assets/' + digest + '/' ||
    !/^\/[a-zA-Z0-9_-]+(?:\/[a-zA-Z0-9_-]+)*$/.test(apiBase))) {
    throw new Error('插件资源目录与安装版本不匹配')
  }
  const base = development ? resourceBase : location.origin + apiBase + resourceBase
  const pending = new Map<AbortController, string>()
  const lifetime = new AbortController()
  const root = document.createElement('div')
  root.className = 'whim-plugin-root'
  root.dataset.pluginId = pluginId
  let instance: PluginInstance | undefined
  let stylesheet: HTMLLinkElement | undefined
  let context = project(options.access)
  let confirming = false
  const timer = window.setTimeout(() => fail('插件资源加载超时'), loadTimeout)

  function dispose() {
    if (lifetime.signal.aborted) return
    clearTimeout(timer)
    lifetime.abort()
    pending.clear()
    try {
      instance?.dispose()
    } finally {
      instance = undefined
      stylesheet?.remove()
      root.remove()
      options.render?.(null)
    }
  }

  function fail(reason: string) {
    if (lifetime.signal.aborted) return
    try {
      dispose()
    } finally {
      options.onError?.(new Error(reason))
    }
  }

  /** 只接受注册表中的业务操作，请求身份和授权批次由宿主绑定。 */
  const request: PluginBridge['request'] = async (method, path, input, file, signal) => {
    lifetime.signal.throwIfAborted()
    signal?.throwIfAborted()
    const operation = routes.get(method + ' ' + path)
    if (!operation || !context.operations.includes(operation)) throw new Error('当前页面无权执行此操作')
    const transport = registration.operations[operation]?.transport
    if (file && (!(file instanceof File) || !file.size ||
      (transport !== 'upload' && transport !== 'optionalUpload'))) throw new Error('该操作不允许上传此文件')
    if (file && context.uploadLimit !== undefined && file.size > context.uploadLimit)
      throw new Error('附件大小超过宿主上传上限')
    if (!file && transport === 'upload') throw new Error('该操作需要上传文件')
    if (pending.size >= maxPending) throw new Error('插件并发请求过多')
    const data = decode(encode(input, requestLimit), requestLimit)
    const controller = new AbortController()
    const timeout = AbortSignal.timeout(file ? uploadTimeout : requestTimeout)
    const combined = AbortSignal.any([lifetime.signal, controller.signal, timeout, ...(signal ? [signal] : [])])
    pending.set(controller, operation)
    try {
      const result = await invoke({ ...identity, operation, input: data, file, signal: combined })
      combined.throwIfAborted()
      return { code: result.code, message: result.message, data: result.data }
    } finally {
      pending.delete(controller)
    }
  }

  async function mount() {
    // 构建工具将公共依赖引用绑定到同一个版本化对象，避免重复的 Vue 和 Naive UI 注入上下文。
    const key = Symbol.for('whim.dependencies.v1')
    if (!Object.hasOwn(globalThis, key)) {
      Object.defineProperty(globalThis, key, {
        value: Object.freeze({ vue, 'vue-router': router, pinia, 'naive-ui': naive, axios }),
      })
    }
    const styles = new Promise<void>((resolve, reject) => {
      if (development) return resolve()
      stylesheet = document.createElement('link')
      stylesheet.rel = 'stylesheet'
      stylesheet.href = base + 'style.css'
      stylesheet.onload = () => resolve()
      stylesheet.onerror = () => reject(new Error('插件样式加载失败'))
      document.head.append(stylesheet)
    })
    const url = base + (development ? 'src/main.ts' : entry.entry.slice('frontend/'.length))
    const [module] = await Promise.all([import(/* @vite-ignore */ url) as Promise<{ default: PluginMount }>, styles])
    if (lifetime.signal.aborted) return
    if (module.default.bridgeVersion !== pluginBridgeVersion) {
      fail('插件页面与当前管理端版本不兼容')
      return
    }
    container.append(root)
    instance = module.default(root, {
      context, request,
      render: development ? undefined : options.render,
      notify: (level, content) => {
        if (!lifetime.signal.aborted) options.notify(level, content)
      },
      confirm: async content => {
        if (confirming || lifetime.signal.aborted || !content.trim()) return false
        confirming = true
        try {
          return await options.confirm(content, lifetime.signal)
        } finally {
          confirming = false
        }
      },
    })
    if (typeof instance?.update !== 'function' || typeof instance.dispose !== 'function') {
      throw new Error('插件页面生命周期无效')
    }
    clearTimeout(timer)
    options.onReady?.()
  }

  void mount().catch(() => fail('插件页面加载失败，请检查插件版本和静态资源'))
  return {
    dispose,
    update(access: PluginAccess) {
      if (lifetime.signal.aborted) return
      try {
        context = project(access)
        for (const [controller, operation] of pending) {
          if (!context.operations.includes(operation)) controller.abort()
        }
        instance?.update(context)
      } catch {
        fail('插件授权更新失败，请重新加载')
      }
    },
  }
}
