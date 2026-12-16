import { computed, onActivated, onDeactivated, ref, shallowRef, watch } from 'vue'
import type { Component } from 'vue'
import { useRoute } from 'vue-router'
import { fetchWorkspace } from './api'
import type { Workspace } from './types'

/** 拉取当前插件页面；重新打开缓存标签时核对已启用的安装版本。 */
export function useWorkspace() {
  const route = useRoute()
  const pluginId = computed(() => /^\/plugins\/([^/]+)$/.exec(route.path)?.[1] ?? '')
  const active = ref(true)
  const workspace = shallowRef<Workspace>()
  const nativePage = shallowRef<Component>()
  const error = ref('')
  let retainedKey = ''

  onActivated(() => { active.value = true })
  onDeactivated(() => { active.value = false })
  watch(
    [pluginId, active],
    async ([id, visible], _previous, onCleanup) => {
      if (!id || !visible) return
      const controller = new AbortController()
      const { signal } = controller
      onCleanup(() => controller.abort())
      if (!retainedKey.startsWith(`${id}:`)) {
        workspace.value = undefined
        nativePage.value = undefined
      }
      error.value = ''
      try {
        const result = await fetchWorkspace(id, signal)
        if (signal.aborted) return
        if (result.code !== 200) throw new Error(result.message)
        const page = result.data
        const key = `${id}:${page.revision ?? page.version ?? ''}`
        if (page.pageFormat === 'whim.native.v1' && typeof page.nativeSource === 'string' && page.revision) {
          if (!nativePage.value || retainedKey !== key) {
            const { loadNativePluginPage } = await import('@/plugins/nativePlugin')
            if (signal.aborted) return
            const component = await loadNativePluginPage(page.nativeSource)
            if (signal.aborted) return
            nativePage.value = component
          }
        } else if (page.page?.format === 'whim.table.v1') {
          nativePage.value = undefined
        } else {
          throw new Error('此版本没有当前宿主支持的页面入口。')
        }
        retainedKey = key
        workspace.value = page
      } catch (cause) {
        if (signal.aborted) return
        retainedKey = ''
        workspace.value = undefined
        nativePage.value = undefined
        error.value = cause instanceof Error ? cause.message : '插件页面加载失败'
      }
    },
    { immediate: true },
  )
  return { pluginId, workspace, nativePage, error }
}
