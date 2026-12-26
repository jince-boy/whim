import { pluginPagePath } from '../../../../../packages/plugin-sdk/src/protocol'
import { computed, onActivated, onDeactivated, ref, shallowRef, watch } from 'vue'
import { useRoute } from 'vue-router'
import { fetchWorkspace } from './api'
import type { Workspace } from './types'

/** 每次进入已登记的菜单都重新核验页面授权和当前版本。 */
export function useWorkspace() {
  const route = useRoute()
  const location = computed(() => pluginPagePath.exec(route.path))
  const pluginId = computed(() => location.value?.[1] ?? '')
  const pageKey = computed(() => location.value?.[2] ?? '')
  const active = ref(true)
  const reloadKey = ref(0)
  const workspace = shallowRef<Workspace>()
  const error = ref('')

  /** 重新从宿主加载当前授权和版本，不重放原页面的写请求。 */
  function reloadWorkspace() {
    reloadKey.value++
  }

  onActivated(() => { active.value = true })
  onDeactivated(() => { active.value = false })
  watch([pluginId, active, reloadKey, pageKey], async ([id, visible, , page], _previous, onCleanup) => {
    workspace.value = undefined
    error.value = ''
    if (!visible) return
    if (!id || !page) {
      error.value = '插件页面路径无效'
      return
    }
    const controller = new AbortController()
    onCleanup(() => controller.abort())
    try {
      const response = await fetchWorkspace(id, controller.signal)
      if (controller.signal.aborted) return
      if (response.code !== 200) throw new Error(response.message)
      if (!Object.hasOwn(response.data.registration.pages, page)) {
        throw new Error('此页面已移除或当前账号没有访问权限')
      }
      workspace.value = response.data
    } catch (cause) {
      if (!controller.signal.aborted) error.value = cause instanceof Error ? cause.message : '加载工作区失败'
    }
  }, { immediate: true })

  return { workspace, pluginId, pageKey, error, reloadWorkspace }
}
