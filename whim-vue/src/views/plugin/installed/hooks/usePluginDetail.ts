import { computed, onScopeDispose, ref, watch, type Ref } from 'vue'
import { useFormDialog } from '@/components/formDialog'
import { useUserStore } from '@/stores/modules/user'
import { message } from '@/plugins'
import { configurePlugin, fetchPluginDetail } from './api'
import type { InstalledPlugin, PluginDetail } from './types'

/** 仅在当前安装版本的详情中维护授权草稿和第三方包确认。 */
export function usePluginDetail(
  id: Ref<InstalledPlugin['id'] | null>,
  emit: (event: 'configured') => void,
) {
  const user = useUserStore()
  const { openConfirmDialog } = useFormDialog()
  const detail = ref<PluginDetail>()
  const loading = ref(false)
  const detailError = ref('')
  const section = ref('grants')
  const selectedGrants = ref<string[]>([])
  const riskAccepted = ref(false)
  const replaceAccepted = ref(false)
  const saving = ref(false)
  const configError = ref('')
  // 宿主已检查安装包和运行环境，存在阻断项时只展示授权清单，仍可停用和卸载。
  const canActivate = computed(() => detail.value?.activationIssues.length === 0)
  const canConfigure = computed(() => user.hasPermission('system:plugin:configure'))
  const canGrant = computed(() => canConfigure.value && canActivate.value)
  const needsRiskConsent = computed(() => canActivate.value && !detail.value?.installation.official)
  const missingGrants = computed(() => Object.entries(detail.value?.manifest.capabilities ?? {})
    .filter(([code, capability]) => capability.required && !selectedGrants.value.includes(code)).length)

  // 写入范围在折叠表清单前汇总，未展开时也能看见敏感操作。
  const databaseWrites = computed(() => {
    const tables = Object.values(detail.value?.manifest.database ?? {})
    const rules = tables.flatMap(table => Object.values(table.operations))
    const actions: string[] = []
    if (rules.some(rule => rule.insert?.length)) actions.push('新增')
    if (rules.some(rule => rule.update?.length)) actions.push('修改')
    if (rules.some(rule => rule.delete)) actions.push('逻辑删除')
    return actions.join('、')
  })
  // 可选数据库能力未授予时不阻断其他能力，停用也不受启用条件限制。
  const activationIssues = computed(() => {
    const issues = [...(detail.value?.activationIssues ?? [])]
    const databaseIssue = detail.value?.databaseIssue
    if (databaseIssue && (detail.value?.manifest.capabilities['plugin.storage']?.required ||
      selectedGrants.value.includes('plugin.storage'))) issues.push(databaseIssue)
    return issues
  })
  const enableDisabled = computed(() => activationIssues.value.length > 0 || missingGrants.value > 0 ||
    (needsRiskConsent.value && !riskAccepted.value) || (!!detail.value?.previousDigest && !replaceAccepted.value))

  const capabilityNames: Record<string, string> = {
    'plugin.frontend': '在管理后台原生运行前端代码',
    'plugin.database': '插件业务表读写与结构迁移',
    'dictionary.read': '读取已授权的系统字典',
    'session.safe': '查询本次会话的二次认证状态',
    'notification.send': '向当前账号发送通知',
    'attachment.read': '读取授权附件',
    'cache.read': '读取插件缓存',
    'cache.write': '写入插件缓存',
    'cache.delete': '清理插件缓存',
    'plugin.storage': '按已审核的表和字段访问 MySQL',
    'plugin.files': '上传和分发插件附件',
    'files.upload': '上传附件（每个最多 20 MiB，升级后保留业务附件）',
    'files.download': '下载本人私有附件或经批准的公开附件',
    'organization.read': '在当前用户数据权限内读取组织部门',
    'plugin.public': '向未登录的客户端提供公开查询和下载',
    'employee.summary.read': '读取员工 ID 和姓名',
  }

  /** 网络授权显示完整的目标地址，未识别的能力保留原始编码。 */
  function capabilityLabel(code: string) {
    const url = detail.value?.manifest.capabilities[code]?.url
    return url ? '访问外部网络 · GET ' + url : capabilityNames[code] || code
  }

  let request: AbortController | undefined
  onScopeDispose(() => request?.abort())

  /** 打开或重新检查时读取当前包，避免把其他版本的授权和风险选择带入当前版本。 */
  async function loadDetail() {
    request?.abort()
    if (id.value === null) return
    const controller = new AbortController()
    request = controller
    riskAccepted.value = false
    replaceAccepted.value = false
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

  /** 仅在用户主动确认第三方风险后随本次启用提交所见安装包的摘要。 */
  async function enablePlugin() {
    if (!detail.value || saving.value || !canGrant.value || enableDisabled.value) return
    const { id: installationId, sha256 } = detail.value.installation
    saving.value = true
    configError.value = ''
    try {
      const result = await configurePlugin({
        id: installationId,
        previousDigest: detail.value.previousDigest,
        enabled: true,
        grants: [...selectedGrants.value],
        acceptedRiskSha256: needsRiskConsent.value && riskAccepted.value ? sha256 : undefined,
      })
      if (result.code !== 200) throw new Error(result.message)
      message.success(result.message)
      id.value = null
      emit('configured')
    } catch (cause) {
      configError.value = cause instanceof Error ? cause.message : '保存插件配置失败'
    } finally {
      saving.value = false
    }
  }

  /** 停用会同时清除能力授权，单独确认且无需接受第三方风险。 */
  function confirmDisable() {
    if (!detail.value?.installation.enabled || !canConfigure.value || saving.value) return
    const installation = detail.value.installation
    openConfirmDialog({
      title: '停用插件',
      content: `停用「${installation.name}」${installation.version} 并清除本版本的授权？`,
      modalProps: { type: 'warning', positiveText: '停用', positiveButtonProps: { type: 'warning' } },
      onSubmit: () => configurePlugin({ id: installation.id, enabled: false, grants: [] }),
      onSuccess: () => {
        id.value = null
        emit('configured')
      },
    })
  }

  return {
    detail, loading, detailError, section, canActivate, canConfigure, canGrant, needsRiskConsent,
    selectedGrants, riskAccepted, replaceAccepted, missingGrants, databaseWrites, activationIssues, enableDisabled,
    saving, configError, loadDetail, capabilityLabel, enablePlugin, confirmDisable,
  }
}
