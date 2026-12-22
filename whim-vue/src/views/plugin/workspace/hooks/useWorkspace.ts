import { computed, onActivated, onDeactivated, ref, shallowRef, watch } from 'vue'
import { useRoute } from 'vue-router'
import { downloadAttachment, fetchWorkspace, invoke } from './api'
import type { JavaWorkspace, Workspace } from './types'

/** 声明式操作由宿主展示，已授权的原生页面交给 JavaWorkspace 挂载。 */
export function useWorkspace() {
  const route = useRoute()
  const pluginId = computed(() => /^\/plugins\/([a-z][A-Za-z0-9]{0,63})$/.exec(route.path)?.[1] ?? '')
  const active = ref(true)
  const reloadKey = ref(0)
  const workspace = shallowRef<Workspace>()
  const application = shallowRef<JavaWorkspace>()
  const collection = computed(() => Object.entries(workspace.value?.operations ?? {}).find(([, item]) => item.view))
  const error = ref('')
  const selected = ref('')
  const action = computed(() => workspace.value?.operations[selected.value])
  const choices = computed(() => Object.entries(workspace.value?.operations ?? {})
    .map(([value, item]) => ({ value, label: item.title })))
  const fields = ref<Record<string, string>>({})
  const file = shallowRef<File>()
  const pending = ref(false)
  const result = ref('')
  let invocation: AbortController | undefined

  /** 重新从宿主加载当前授权和版本，不重放原页面的写请求。 */
  function reloadWorkspace() {
    reloadKey.value++
  }

  onActivated(() => { active.value = true })
  onDeactivated(() => { active.value = false })
  watch([pluginId, active, reloadKey], async ([id, visible], _previous, onCleanup) => {
    workspace.value = undefined
    application.value = undefined
    selected.value = ''
    error.value = ''
    if (!id || !visible) return
    const controller = new AbortController()
    onCleanup(() => {
      controller.abort()
      invocation?.abort()
      pending.value = false
    })
    try {
      const response = await fetchWorkspace(id, controller.signal)
      if (controller.signal.aborted) return
      if (response.code !== 200) throw new Error(response.message)
      if (response.data.pageFormat === 'whim.java') {
        application.value = response.data
        return
      }
      if (response.data.pageFormat !== 'whim.actions.v1') throw new Error('暂不支持此插件的页面格式')
      workspace.value = response.data
      selected.value = choices.value[0]?.value ?? ''
    } catch (cause) {
      if (!controller.signal.aborted) error.value = cause instanceof Error ? cause.message : '加载工作区失败'
    }
  }, { immediate: true })

  watch(action, () => {
    fields.value = Object.create(null)
    file.value = undefined
    result.value = ''
  })

  function selectFile(event: Event) {
    file.value = (event.target as HTMLInputElement).files?.[0]
  }

  async function submit() {
    const operation = action.value
    if (!workspace.value || !operation || pending.value) return
    const controller = new AbortController()
    invocation = controller
    pending.value = true
    result.value = ''
    error.value = ''
    try {
      const input: Record<string, unknown> = Object.create(null)
      for (const [code, field] of Object.entries(operation.fields)) {
        const value = fields.value[code]
        if (!value) {
          if (field.required) throw new Error('请填写' + field.title)
          continue
        }
        if (field.type === 'ids') input[code] = value.split(/[,，\s]+/).filter(Boolean)
        else if (field.type === 'boolean') input[code] = value === 'true'
        else input[code] = value
      }
      const command = { pluginId: pluginId.value, revision: workspace.value.revision, operation: selected.value, input }
      if (operation.action === 'files.download') {
        input.fileKey = fields.value.fileKey
        await downloadAttachment(command, controller.signal)
        if (!controller.signal.aborted) result.value = '附件已下载'
        return
      }
      if (operation.acceptFile && (file.value || !operation.optionalFile) && (!file.value?.size || file.value.size > 20 * 1024 * 1024)) {
        throw new Error('请选择不超过 20 MiB 的非空附件')
      }
      const response = await invoke(command, controller.signal, file.value)
      if (controller.signal.aborted) return
      if (response.code !== 200) throw new Error(response.message)
      result.value = JSON.stringify(response.data, null, 2) ?? response.message
    } catch (cause) {
      if (!controller.signal.aborted) error.value = cause instanceof Error ? cause.message : '操作失败'
    } finally {
      if (!controller.signal.aborted) pending.value = false
    }
  }

  return { workspace, application, pluginId, collection, error, selected, action, choices, fields, pending, result, selectFile, submit, reloadWorkspace }
}
