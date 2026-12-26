import { computed, onScopeDispose, ref, watch, type Ref } from 'vue'
import { useUserStore } from '@/stores/modules/user'
import { message } from '@/plugins'
import { configurePlugin, fetchPluginDetail, fetchPluginHistory, getPluginSettings, updatePluginSettings } from './api'
import type { InstalledPlugin, PluginDetail, PluginHistory, PluginSettings } from './types'

const capabilityNames: Record<string, string> = {
  'plugin.jobs': '执行后台定时任务',
  'plugin.services': '插件依赖与服务调用',
  'plugin.events': '发布和订阅事件',
  'plugin.frontend': '在后台直接加载插件页面',
  'plugin.database': '插件业务表读写与结构迁移',
  'dictionary.read': '读取已授权的系统字典',
  'session.safe': '查询本次会话的二次认证状态',
  'notification.send': '向当前账号发送通知',
  'cache.read': '读取插件缓存',
  'cache.write': '写入插件缓存',
  'cache.delete': '清理插件缓存',
  'files.upload': '上传附件（每个最多 20 MiB，升级后保留业务附件）',
  'files.download': '下载经批准的公开业务附件',
  'organization.read': '在当前用户数据权限内读取组织部门',
  'plugin.public': '向未登录的客户端提供公开查询和下载',
  'employee.summary.read': '读取员工 ID 和姓名',
}

export const pluginRiskNotice = '该插件在服务器主进程中执行，页面脚本共享后台登录环境，可能访问系统数据并影响所有用户。请仅启用可信安装包。'

/** 未登记显示名称的能力直接展示清单编码。 */
function capabilityLabel(code: string) {
  return capabilityNames[code] || code
}

/** 同一安装包的风险由后端按当前管理员判定，不能从启用状态推断已经同意。 */
export function needsPluginRiskConsent(detail: PluginDetail) {
  return !detail.installation.official && !detail.riskAccepted
}

/** 核对清单必需项，列表启用和管理页保存共用同一规则。 */
export function getMissingGrantCount(detail: PluginDetail, grants: string[]) {
  return Object.entries(detail.manifest.capabilities)
    .filter(([code, capability]) => capability.required && !grants.includes(code)).length
}

/** 仅在当前安装版本的详情中维护授权草稿和第三方包确认。 */
export function usePluginDetail(
  id: Ref<InstalledPlugin['id'] | null>,
  emit: (event: 'configured') => void,
) {
  const user = useUserStore()
  const detail = ref<PluginDetail>()
  const loading = ref(false)
  const detailError = ref('')
  const section = ref('grants')
  const history = ref<PluginHistory>()
  const historyError = ref('')
  const stages: Record<string, string> = {
    PREPARING: '准备中', MIGRATING: '迁移中', STARTING: '启动中', SWITCHING: '交接中', SUCCESS: '成功', FAILED: '失败',
  }
  watch(section, async (value, _previous, onCleanup) => {
    if (value !== 'versions' || !detail.value) return
    const controller = new AbortController()
    onCleanup(() => controller.abort())
    history.value = undefined
    historyError.value = ''
    try {
      const result = await fetchPluginHistory(detail.value.installation.pluginId, controller.signal)
      if (result.code !== 200) throw new Error(result.message)
      if (!controller.signal.aborted) history.value = result.data
    } catch (cause) {
      if (!controller.signal.aborted) historyError.value = cause instanceof Error ? cause.message : '查询版本记录失败'
    }
  })
  const selectedGrants = ref<string[]>([])
  const riskAccepted = ref(false)
  const saving = ref(false)
  const configError = ref('')
  const canGrant = computed(() => user.hasPermission('system:plugin:configure') && detail.value?.activationIssues.length === 0)
  const settings = ref<PluginSettings>()
  const settingsError = ref('')
  const showSettings = computed(() => canGrant.value && !!Object.keys(detail.value?.manifest.settings ?? {}).length)
  watch(section, async (value, _previous, onCleanup) => {
    if (value !== 'settings' || !showSettings.value || !detail.value) return
    settings.value = undefined
    settingsError.value = ''
    const controller = new AbortController()
    onCleanup(() => controller.abort())
    try {
      const result = await getPluginSettings(detail.value.installation.id, controller.signal)
      if (result.code !== 200) throw new Error(result.message)
      if (!controller.signal.aborted) settings.value = result.data
    } catch (cause) {
      if (!controller.signal.aborted) settingsError.value = cause instanceof Error ? cause.message : '加载配置失败'
    }
  })

  /** 独立保存当前版本配置，不修改启用状态或权限。 */
  async function saveSettings() {
    if (!settings.value || !showSettings.value || !detail.value || saving.value) return
    saving.value = true
    settingsError.value = ''
    try {
      const result = await updatePluginSettings({ id: detail.value.installation.id, values: settings.value })
      if (result.code !== 200) throw new Error(result.message)
      message.success(result.message)
    } catch (cause) {
      settingsError.value = cause instanceof Error ? cause.message : '保存配置失败'
    } finally {
      saving.value = false
    }
  }
  const needsRiskConsent = computed(() => !!detail.value && needsPluginRiskConsent(detail.value))
  const missingGrants = computed(() => detail.value ? getMissingGrantCount(detail.value, selectedGrants.value) : 0)

  const activationIssues = computed(() => detail.value?.activationIssues ?? [])
  // 禁用提示与提交校验使用同一组条件，优先引导用户处理当前阻断项。
  const grantDisabledReason = computed(() => {
    if (activationIssues.value.length) return '请先处理权限设置中的启用问题'
    if (missingGrants.value) return `请勾选剩余 ${missingGrants.value} 项必需权限`
    if (needsRiskConsent.value && !riskAccepted.value) return '请在权限列表上方确认第三方插件风险'
    return undefined
  })

  let request: AbortController | undefined
  onScopeDispose(() => request?.abort())

  /** 打开或重新检查时读取当前包，避免把其他版本的授权和风险选择带入当前版本。 */
  async function loadDetail() {
    request?.abort()
    if (id.value === null) return
    const controller = new AbortController()
    request = controller
    riskAccepted.value = false
    selectedGrants.value = []
    section.value = 'grants'
    detail.value = undefined
    detailError.value = ''
    configError.value = ''
    loading.value = true
    try {
      const result = await fetchPluginDetail(id.value, controller.signal)
      if (result.code !== 200) throw new Error(result.message)
      if (controller.signal.aborted) return
      detail.value = result.data
      selectedGrants.value = [...result.data.grants]
    } catch (cause) {
      if (!controller.signal.aborted) detailError.value = cause instanceof Error ? cause.message : '详情查询失败'
    } finally {
      if (!controller.signal.aborted) loading.value = false
    }
  }
  watch(id, loadDetail, { immediate: true })

  /** 仅保存权限和本次明确确认的摘要，版本切换、数据接管由列表开关单独确认。 */
  async function savePluginGrants() {
    if (!detail.value || saving.value || !canGrant.value || grantDisabledReason.value) return
    const { id: installationId, sha256, enabled } = detail.value.installation
    saving.value = true
    configError.value = ''
    try {
      const result = await configurePlugin({
        id: installationId,
        grantsOnly: true,
        enabled,
        grants: [...selectedGrants.value],
        acceptedRiskSha256: needsRiskConsent.value && riskAccepted.value ? sha256 : undefined,
      })
      if (result.code !== 200) throw new Error(result.message)
      message.success(enabled ? '授权已保存' : '权限已保存，可在插件列表启用')
      id.value = null
      emit('configured')
    } catch (cause) {
      configError.value = cause instanceof Error ? cause.message : '保存插件配置失败'
    } finally {
      saving.value = false
    }
  }

  /** 复制完整的安装包或迁移脚本校验值。 */
  async function copyDigest(digest: string) {
    try {
      await navigator.clipboard.writeText(digest)
      message.success('已复制 SHA-256 校验值')
    } catch {
      message.warning('请选中校验值后手动复制')
    }
  }

  return {
    settings, settingsError, showSettings, saveSettings,
    detail, loading, detailError, section, history, historyError, stages, canGrant, needsRiskConsent,
    selectedGrants, riskAccepted, missingGrants, activationIssues, grantDisabledReason,
    saving, configError, loadDetail, capabilityLabel, savePluginGrants, copyDigest,
  }
}
