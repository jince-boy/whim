import { computed, onScopeDispose, ref, watch, type Ref } from 'vue'
import { message } from '@/plugins'
import { useUserStore } from '@/stores/modules/user'
import { installMarketPlugin, installPlugin, previewPlugin } from './api'
import type { InstallSource, PluginPreview } from './types'

/** 市场和本地安装都先预览，确认后才下载或提交安装包。 */
export function usePluginInstall(
  source: Ref<InstallSource | null>,
  emit: (event: 'installed', id: string) => void,
) {
  const user = useUserStore()
  const preview = ref<PluginPreview>()
  const inspecting = ref(false)
  const visible = ref(false)
  const acceptRisk = ref(false)
  const phase = ref<'download' | 'install'>()
  const error = ref('')
  const lifetime = new AbortController()
  onScopeDispose(() => lifetime.abort())

  const file = computed(() => source.value instanceof File ? source.value : undefined)
  // 接口按文件名返回脚本映射，展示时按版本号排序，避免 V10 排在 V2 前面。
  const migrations = computed(() => Object.entries(preview.value?.migrations ?? {})
    .sort(([left], [right]) => left.localeCompare(right, 'en', { numeric: true })))
  const plugin = computed(() => {
    const current = source.value
    return current && current !== 'local' && !(current instanceof File) ? current : undefined
  })

  const invalidFile = computed(() => {
    const archive = file.value
    return archive && (!/\.zip$/i.test(archive.name) || !archive.size || archive.size > 64 * 1024 * 1024)
  })
  // 关闭动画期间保留当前预览，离场后再释放文件，避免市场安装闪回本地选包。
  watch(source, async (value, _old, onCleanup) => {
    preview.value = undefined
    inspecting.value = false
    acceptRisk.value = false
    visible.value = value !== null
    error.value = invalidFile.value ? '请选择不超过 64 MiB 的非空 ZIP 包' : ''
    if (!file.value || invalidFile.value) return
    const controller = new AbortController()
    onCleanup(() => controller.abort())
    inspecting.value = true
    try {
      const result = await previewPlugin(file.value, controller.signal)
      if (result.code !== 200) throw new Error(result.message)
      if (!controller.signal.aborted) preview.value = result.data
    } catch (cause) {
      if (!controller.signal.aborted) error.value = cause instanceof Error ? cause.message : '无法预览安装包'
    } finally {
      if (!controller.signal.aborted) inspecting.value = false
    }
  }, { immediate: true })
  const canInstall = computed(() => {
    if (!user.hasPermission('system:plugin:install') || phase.value) return false
    if (plugin.value) return !plugin.value.installed
    return !!preview.value && !!file.value && !invalidFile.value && acceptRisk.value
  })

  /** 下载校验和宿主安装分阶段反馈，失败保留当前选择，允许重试。 */
  async function install() {
    if (!canInstall.value) return
    error.value = ''
    try {
      const selected = plugin.value
      phase.value = selected ? 'download' : 'install'
      const result = selected
        ? await installMarketPlugin(selected, lifetime.signal)
        : await installPlugin({ file: file.value!, sha256: preview.value!.sha256, acceptRisk: acceptRisk.value, signal: lifetime.signal })
      if (lifetime.signal.aborted) return
      if (result.code !== 200) throw new Error(result.message)
      message.success(result.message)
      visible.value = false
      emit('installed', result.data)
    } catch (cause) {
      if (lifetime.signal.aborted) return
      error.value = cause instanceof Error ? cause.message : '插件安装失败'
    } finally {
      phase.value = undefined
    }
  }

  return { visible, preview, migrations, inspecting, file, plugin, phase, error, acceptRisk, canInstall, install }
}
