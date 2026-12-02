import { computed, ref, shallowRef, watch } from 'vue'
import { useRoute } from 'vue-router'
import { fetchWorkspace } from './api'
import type { Workspace } from './types'

export function useWorkspace() {
  const route = useRoute()
  const pluginId = computed(() => String(route.path.split('/').pop() || ''))
  const workspace = shallowRef<Workspace>()
  const error = ref('')
  watch(
    pluginId,
    async (id, _old, onCleanup) => {
      const controller = new AbortController()
      onCleanup(() => controller.abort())
      workspace.value = undefined
      error.value = ''
      try {
        const result = await fetchWorkspace(id, controller.signal)
        if (controller.signal.aborted) return
        if (result.code !== 200) throw new Error(result.message)
        if (result.data.page?.format !== 'whim.table.v1')
          throw new Error('此版本使用旧版页面。请在已安装插件中安装并启用提供原生页面的版本。')
        workspace.value = result.data
      } catch (cause) {
        if (!controller.signal.aborted)
          error.value = cause instanceof Error ? cause.message : '插件页面加载失败'
      }
    },
    { immediate: true },
  )
  return { pluginId, workspace, error }
}
