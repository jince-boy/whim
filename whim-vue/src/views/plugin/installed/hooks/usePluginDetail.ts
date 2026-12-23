import { computed, onScopeDispose, ref, watch, type Ref } from 'vue'
import { useUserStore } from '@/stores/modules/user'
import { message } from '@/plugins'
import { configurePlugin, fetchPluginDetail } from './api'
import type { InstalledPlugin, PluginDetail } from './types'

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

/** 授权编辑和旧版权限恢复使用相同的能力名称和网络目标。 */
export function getCapabilityLabel(code: string, detail?: PluginDetail) {
  const url = detail?.manifest.capabilities[code]?.url
  return url ? '访问外部网络 · GET ' + url : capabilityNames[code] || code
}

/** 同一安装包的风险由后端按当前管理员判定，不能从启用状态推断已经同意。 */
export function needsPluginRiskConsent(detail: PluginDetail) {
  return !detail.installation.official && !detail.riskAccepted
}

/** 首次运行和管理授权都明确说明第三方页面使用当前登录身份的风险。 */
export function getPluginRiskNotice(detail: PluginDetail) {
  return detail.manifest.capabilities['plugin.frontend']
    ? '插件可读取后台页面和浏览器存储，并以你的身份发起请求。请仅运行来源可信的插件。'
    : '请核对插件来源和权限范围，风险确认仅对当前安装包生效。'
}

/** 核对清单必需项，列表启用和管理页保存共用同一规则。 */
export function getMissingGrantCount(detail: PluginDetail, grants: string[]) {
  return Object.entries(detail.manifest.capabilities)
    .filter(([code, capability]) => capability.required && !grants.includes(code)).length
}

/** 旧后端只通过业务表归属标识曾经运行过的版本。历史选择丢失时仅建议必需项，仍须明确批准。 */
export function getGrantChoices(detail: PluginDetail) {
  const canRestore = detail.canRestoreGrants ?? detail.installation.canDeleteData
  if (!canRestore || detail.installation.enabled || detail.grants.length) return [...detail.grants]
  return Object.keys(detail.manifest.capabilities).filter(code => detail.manifest.capabilities[code]?.required)
}

/** 可选数据库能力未授予时，数据库不可用不影响其他功能。 */
export function getActivationIssues(detail: PluginDetail, grants: string[]) {
  const issues = [...detail.activationIssues]
  if (detail.databaseIssue && (detail.manifest.capabilities['plugin.storage']?.required || grants.includes('plugin.storage'))) {
    issues.push(detail.databaseIssue)
  }
  return issues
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
  const selectedGrants = ref<string[]>([])
  const riskAccepted = ref(false)
  const saving = ref(false)
  const configError = ref('')
  const canGrant = computed(() => user.hasPermission('system:plugin:configure') && detail.value?.activationIssues.length === 0)
  const needsRiskConsent = computed(() => !!detail.value && needsPluginRiskConsent(detail.value))
  const missingGrants = computed(() => detail.value ? getMissingGrantCount(detail.value, selectedGrants.value) : 0)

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
  const activationIssues = computed(() => detail.value ? getActivationIssues(detail.value, selectedGrants.value) : [])
  // 禁用提示与提交校验使用同一组条件，优先引导用户处理当前阻断项。
  const grantDisabledReason = computed(() => {
    if (activationIssues.value.length) return '请先处理权限设置中的启用问题'
    if (missingGrants.value) return `请勾选剩余 ${missingGrants.value} 项必需权限`
    if (needsRiskConsent.value && !riskAccepted.value) return '请在权限列表上方确认第三方插件风险'
    return undefined
  })

  /** 网络授权显示完整的目标地址，未识别的能力保留原始编码。 */
  function capabilityLabel(code: string) {
    return getCapabilityLabel(code, detail.value)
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
      selectedGrants.value = getGrantChoices(result.data)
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
    detail, loading, detailError, section, canGrant, needsRiskConsent,
    selectedGrants, riskAccepted, missingGrants, databaseWrites, activationIssues, grantDisabledReason,
    saving, configError, loadDetail, capabilityLabel, savePluginGrants, copyDigest,
  }
}
