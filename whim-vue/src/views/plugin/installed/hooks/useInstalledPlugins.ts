import { computed, h, onScopeDispose, ref, useTemplateRef } from 'vue'
import { NSpace, NTag, type DataTableColumns } from 'naive-ui'
import { TableAction, useDataTable } from '@/components/dataTable'
import { useUserStore } from '@/stores/modules/user'
import { message } from '@/plugins'
import { useFormDialog } from '@/components/formDialog'
import { useRouter } from 'vue-router'
import { usePermissionStore } from '@/stores/modules/permission'
import {
  configurePlugin, fetchPluginPage, fetchPluginDetail, installPlugin, uninstallPlugin,
} from './api'
import type { InstalledPlugin, PluginDetail } from './types'

/** 管理已安装插件的列表、详情、授权和卸载。 */
export function useInstalledPlugins() {
  const user = useUserStore()
  const { openDeleteDialog } = useFormDialog()
  const picker = useTemplateRef<HTMLInputElement>('picker')
  const uploading = ref(false)
  const installError = ref('')
  const detail = ref<PluginDetail>()
  const showDetail = ref(false)
  const loadingDetail = ref(false)
  const detailError = ref('')
  const selectedGrants = ref<string[]>([])
  const riskAccepted = ref(false)
  const saving = ref(false)
  const configError = ref('')
  const router = useRouter()
  const permission = usePermissionStore()
  const restrictedPlugin = computed(() => {
    const manifest = detail.value?.manifest
    return manifest?.manifestVersion === 2 && manifest.supportedApiVersions.includes(4)
  })
  const canConfigure = computed(() => user.hasPermission('system:plugin:configure') &&
    (restrictedPlugin.value || detail.value?.installation.enabled))
  const missingGrants = computed(() => Object.entries(detail.value?.manifest.capabilities ?? {})
    .filter(([code, capability]) => capability.required && !selectedGrants.value.includes(code))
    .map(([code]) => code))
  const needsRiskConsent = computed(() => restrictedPlugin.value && !detail.value?.installation.official)
  // 写入和逻辑删除能力在折叠表清单前汇总，避免授权时遗漏敏感操作。
  const databaseWrites = computed(() => {
    const tables = Object.values(detail.value?.manifest.database ?? {})
    const rules = tables.flatMap(table => Object.values(table.operations))
    const actions: string[] = []
    if (rules.some(rule => rule.insert?.length)) actions.push('新增')
    if (rules.some(rule => rule.update?.length)) actions.push('修改')
    if (rules.some(rule => rule.delete)) actions.push('逻辑删除')
    return actions.join('、')
  })
  // 可选的数据库能力未获批时仍可使用其他功能，卸载和停用始终可用。
  const activationIssues = computed(() => {
    const issues = [...(detail.value?.activationIssues ?? [])]
    const databaseIssue = detail.value?.databaseIssue
    if (databaseIssue && (detail.value?.manifest.capabilities['plugin.storage']?.required ||
      selectedGrants.value.includes('plugin.storage'))) issues.push(databaseIssue)
    return issues
  })
  const enableDisabled = computed(() => activationIssues.value.length > 0 || missingGrants.value.length > 0 ||
    (needsRiskConsent.value && !riskAccepted.value))
  const hasPage = restrictedPlugin
  const workspaceRoute = computed(() => permission.dynamicRoutes.find(
    route => route.name === 'Plugin_' + detail.value?.installation.pluginId,
  )?.name)
  const capabilityNames: Record<string, string> = {
    'plugin.storage': '按已审核的表和字段访问 MySQL', 'files.upload': '上传附件到本安装版本（每个最多 20 MiB）',
    'files.download': '下载本人私有附件或经批准的公开附件',
    'organization.read': '在当前用户数据权限内读取组织部门',
    'plugin.public': '向未登录的客户端提供公开查询和下载', 'employee.summary.read': '读取员工 ID 和姓名',
  }
  function capabilityLabel(code: string) {
    const url = detail.value?.manifest.capabilities[code]?.url
    return url ? '访问外部网络 · GET ' + url : capabilityNames[code] || code
  }

  let detailRequest: AbortController | undefined
  onScopeDispose(() => detailRequest?.abort())

  const columns = computed<DataTableColumns<InstalledPlugin>>(() => {
    const items: DataTableColumns<InstalledPlugin> = [
      { title: '插件名称', key: 'name', ellipsis: { tooltip: true } },
      { title: '插件标识', key: 'pluginId', ellipsis: { tooltip: true } },
      { title: '版本', key: 'version', ellipsis: { tooltip: true } },
      { title: '来源', key: 'official', render: row =>
        h(NTag, { size: 'small', bordered: false, type: row.official ? 'success' : 'warning' },
          () => row.official ? '官方' : '第三方') },
      { title: '状态', key: 'enabled', render: row =>
        h(NTag, { size: 'small', bordered: false, type: row.enabled ? 'success' : 'default' },
          () => row.enabled ? '已启用' : '未启用') },
      { title: '已授权能力', key: 'grantedCapabilityCount', width: 104 },
      { title: '安装时间', key: 'createTime', width: 175 },
    ]
    const canView = user.hasPermission('system:plugin:detail')
    const canUninstall = user.hasPermission('system:plugin:uninstall')
    if (canView || canUninstall) {
      items.push({
        title: '操作', key: 'action', fixed: 'right', width: canView && canUninstall ? 90 : 58,
        render: row => h(NSpace, { size: 6, wrap: false }, () => [
          canView && h(TableAction, { label: '查看详情', icon: 'eye', onClick: () => openDetail(row.id) }),
          canUninstall && h(TableAction, {
            label: '卸载', icon: 'trash-2', type: 'error', onClick: () => confirmUninstall(row),
          }),
        ]),
      })
    }
    return items
  })
  const [register, table] = useDataTable<InstalledPlugin>(() => ({
    title: '已安装插件', rowKey: row => row.id, columns, scrollX: 980, request: fetchPluginPage,
  }))

  async function openDetail(id: InstalledPlugin['id']) {
    detailRequest?.abort()
    const controller = new AbortController()
    detailRequest = controller
    detail.value = undefined
    // 每次打开详情都重新确认，避免将另一个版本的授权和风险选择带入当前安装包。
    riskAccepted.value = false
    selectedGrants.value = []
    detailError.value = ''
    configError.value = ''
    showDetail.value = true
    loadingDetail.value = true
    try {
      const response = await fetchPluginDetail(id, controller.signal)
      if (response.code !== 200) throw new Error(response.message)
      if (!controller.signal.aborted) {
        detail.value = response.data
        selectedGrants.value = [...response.data.grants]
      }
    } catch (error) {
      if (!controller.signal.aborted) detailError.value = error instanceof Error ? error.message : '详情查询失败'
    } finally {
      if (!controller.signal.aborted) loadingDetail.value = false
    }
  }

  async function upload(event: Event) {
    const input = event.target as HTMLInputElement
    const file = input.files?.[0]
    input.value = ''
    if (!file || uploading.value) return
    installError.value = ''
    if (!file.size || file.size > 64 * 1024 * 1024) {
      installError.value = '请选择不超过 64 MiB 的非空 ZIP 包'
      return
    }
    uploading.value = true
    try {
      const response = await installPlugin(file)
      if (response.code !== 200) throw new Error(response.message)
      message.success(response.message)
      await table.search()
      if (user.hasPermission('system:plugin:detail')) await openDetail(response.data)
    } catch (error) {
      installError.value = error instanceof Error ? error.message : '插件安装失败'
    } finally {
      uploading.value = false
    }
  }

  /** 第三方插件仅在操作者主动勾选后提交所见包的摘要，停用始终可用。 */
  async function saveConfiguration(enabled: boolean) {
    if (!detail.value || saving.value || (enabled && enableDisabled.value)) return
    const { id, sha256 } = detail.value.installation
    const acceptedRiskSha256 = enabled && needsRiskConsent.value && riskAccepted.value ? sha256 : undefined
    saving.value = true
    configError.value = ''
    try {
      const result = await configurePlugin({ id, enabled, grants: enabled ? [...selectedGrants.value] : [], acceptedRiskSha256 })
      if (result.code !== 200) throw new Error(result.message)
      message.success(result.message)
      await Promise.all([showDetail.value && detail.value?.installation.id === id && openDetail(id), table.reload(), permission.reloadMenus()])
    } catch (cause) {
      if (detail.value?.installation.id === id) {
        configError.value = cause instanceof Error ? cause.message : '保存插件配置失败'
      }
    } finally {
      saving.value = false
    }
  }

  /** 确认影响的安装版本，成功后同步表格、详情和宿主菜单。 */
  function confirmUninstall(row: InstalledPlugin) {
    openDeleteDialog({
      title: '卸载插件版本',
      content: `确定卸载「${row.name}」${row.version} 吗？此版本的安装包和能力授权将被移除，若此版本已启用，将同时停用。插件业务数据和附件会保留。若这是最后一个版本，插件菜单及其角色授权也会被移除。`,
      modalProps: { positiveText: '卸载' },
      successMessage: '插件版本已卸载',
      onSubmit: () => uninstallPlugin(row.id),
      onSuccess: async () => {
        if (detail.value?.installation.id === row.id) {
          detailRequest?.abort()
          showDetail.value = false
          detail.value = undefined
        }
        await Promise.all([table.reload(), permission.reloadMenus()])
      },
    })
  }

  return {
    restrictedPlugin, canConfigure, missingGrants, hasPage, needsRiskConsent, riskAccepted, enableDisabled, databaseWrites, activationIssues,
    user, picker, uploading, installError, detail, showDetail, loadingDetail, detailError, selectedGrants,
    saving, configError, router, workspaceRoute, capabilityLabel, register, upload, openDetail, saveConfiguration, confirmUninstall,
  }
}
