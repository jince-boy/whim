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
  const saving = ref(false)
  const configError = ref('')
  const router = useRouter()
  const permission = usePermissionStore()
  const workspaceRoute = computed(() => permission.dynamicRoutes.find(
    route => route.name === 'Plugin_' + detail.value?.installation.pluginId,
  )?.name)
  const capabilityNames: Record<string, string> = {
    'plugin.storage': '保存插件自己的业务数据', 'plugin.files': '上传和分发插件私有附件',
    'organization.read': '在当前用户数据权限内读取组织部门',
    'plugin.public': '向未登录的客户端提供公开查询和下载', 'employee.summary.read': '读取员工 ID 和姓名',
  }
  let detailRequest: AbortController | undefined
  onScopeDispose(() => detailRequest?.abort())

  const columns = computed<DataTableColumns<InstalledPlugin>>(() => {
    const items: DataTableColumns<InstalledPlugin> = [
      { title: '插件名称', key: 'name', ellipsis: { tooltip: true } },
      { title: '插件标识', key: 'pluginId', ellipsis: { tooltip: true } },
      { title: '版本', key: 'version', ellipsis: { tooltip: true } },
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
    title: '已安装插件', rowKey: row => row.id, columns, scrollX: 880, request: fetchPluginPage,
  }))

  async function openDetail(id: InstalledPlugin['id']) {
    detailRequest?.abort()
    const controller = new AbortController()
    detailRequest = controller
    detail.value = undefined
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

  async function saveConfiguration(enabled: boolean) {
    if (!detail.value || saving.value) return
    const id = detail.value.installation.id
    saving.value = true
    configError.value = ''
    try {
      const result = await configurePlugin({ id, enabled, grants: enabled ? selectedGrants.value : [] })
      if (result.code !== 200) throw new Error(result.message)
      message.success(result.message)
      await Promise.all([openDetail(id), table.reload(), permission.reloadMenus()])
    } catch (cause) {
      configError.value = cause instanceof Error ? cause.message : '保存插件配置失败'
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
    user, picker, uploading, installError, detail, showDetail, loadingDetail, detailError, selectedGrants,
    saving, configError, router, workspaceRoute, capabilityNames, register, upload, openDetail, saveConfiguration, confirmUninstall,
  }
}
