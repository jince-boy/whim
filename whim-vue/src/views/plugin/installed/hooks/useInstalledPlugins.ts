import { computed, h, onDeactivated, ref, shallowRef, watch } from 'vue'
import { NSpace, NTag, type DataTableColumns } from 'naive-ui'
import { useRouter } from 'vue-router'
import { TableAction, useDataTable } from '@/components/dataTable'
import { useFormDialog } from '@/components/formDialog'
import { message } from '@/plugins'
import { usePermissionStore } from '@/stores/modules/permission'
import { useUserStore } from '@/stores/modules/user'
import PluginStatus from '../components/PluginStatus.vue'
import { fetchPluginPage, uninstallPlugin } from './api'
import type { InstalledPlugin, InstallSource } from './types'

/** 卡片和表格共用当前页、已安装记录和操作权限。 */
export function useInstalledPlugins() {
  const user = useUserStore()
  const permission = usePermissionStore()
  const router = useRouter()
  const { openDeleteDialog } = useFormDialog()
  const tab = ref<'installed' | 'market'>('installed')
  const view = ref<'cards' | 'table'>('cards')
  const installSource = shallowRef<InstallSource | null>(null)
  const detailId = ref<InstalledPlugin['id'] | null>(null)
  const modalTarget = shallowRef<HTMLElement>()
  const canViewPage = computed(() => user.hasPermission('system:plugin:page'))
  const canInstall = computed(() => user.hasPermission('system:plugin:install'))
  const canView = computed(() => user.hasPermission('system:plugin:detail'))
  const canUninstall = computed(() => user.hasPermission('system:plugin:uninstall'))
  const workspaceRoutes = computed(() => new Set(permission.dynamicRoutes.map(route => route.name)))

  // 全屏元素之外的弹窗不可见，打开时跟随当前表格或页面的全屏容器。
  watch([detailId, installSource], () => {
    modalTarget.value = document.fullscreenElement instanceof HTMLElement ? document.fullscreenElement : undefined
  })

  const columns = computed<DataTableColumns<InstalledPlugin>>(() => {
    const items: DataTableColumns<InstalledPlugin> = [
      { title: '插件名称', key: 'name', ellipsis: { tooltip: true } },
      { title: '插件标识', key: 'pluginId', ellipsis: { tooltip: true } },
      { title: '版本', key: 'version', ellipsis: { tooltip: true } },
      { title: '来源', key: 'official', render: row =>
        h(NTag, { size: 'small', bordered: false, type: row.official ? 'success' : 'warning' },
          () => row.official ? '官方' : '第三方') },
      { title: '状态', key: 'enabled', render: row => h(PluginStatus, { enabled: row.enabled }) },
      { title: '已授权能力', key: 'grantedCapabilityCount' },
      { title: '安装时间', key: 'createTime', ellipsis: { tooltip: true } },
    ]
    if (canView.value || canUninstall.value) {
      items.push({
        title: '操作', key: 'action', fixed: 'right', width: canView.value && canUninstall.value ? 90 : 58,
        render: row => h(NSpace, { size: 6, wrap: false }, () => [
          canView.value && h(TableAction, {
            label: '查看详情', icon: 'eye', type: 'info', onClick: () => { detailId.value = row.id },
          }),
          canUninstall.value && h(TableAction, {
            label: '卸载', icon: 'trash-2', type: 'error', onClick: () => confirmUninstall(row),
          }),
        ]),
      })
    }
    return items
  })
  const [register, table] = useDataTable<InstalledPlugin>(() => ({
    title: '已安装插件', rowKey: row => row.id, columns, scrollX: 1160,
    request: fetchPluginPage, immediate: false,
    toolbar: { showRefresh: false },
  }))

  // 默认卡片视图也需要分页数据，切换展示方式时不重复发起请求。
  watch(() => canViewPage.value && tab.value === 'installed', visible => {
    // 安装成功时已有回到第一页的请求，普通切回则刷新官方包核验结果。
    if (visible && !table.loading.value) void table.reload()
  }, { immediate: true })

  /** 安装后回到第一页，详情权限与安装权限独立判断。 */
  function handleInstalled(id: InstalledPlugin['id']) {
    tab.value = 'installed'
    void table.search()
    if (canView.value) detailId.value = id
  }

  /** 启停、授权和卸载完成后同步列表及宿主动态菜单。 */
  async function refreshPlugins() {
    try {
      await Promise.all([table.reload(), permission.reloadMenus()])
    } catch {
      message.warning('插件已更新，菜单刷新失败，请刷新页面')
    }
  }

  /** 仅进入登录用户菜单中存在的工作区。 */
  function openWorkspace(plugin: InstalledPlugin) {
    const name = 'Plugin_' + plugin.pluginId
    if (!plugin.enabled || !workspaceRoutes.value.has(name)) return
    detailId.value = null
    void router.push({ name })
  }

  /** 卸载确认标明具体版本，并说明最后一个版本对菜单授权的影响。 */
  function confirmUninstall(row: InstalledPlugin) {
    openDeleteDialog({
      title: '卸载插件版本',
      content: `确定卸载「${row.name}」${row.version} 吗？此版本的安装包和能力授权将被移除，若此版本已启用，将同时停用。插件业务数据和附件会保留。若这是最后一个版本，插件菜单及其角色授权也会被移除。`,
      modalProps: { type: 'error', positiveText: '卸载', positiveButtonProps: { type: 'error' } },
      successMessage: '插件版本已卸载',
      onSubmit: () => uninstallPlugin(row.id),
      onSuccess: () => {
        if (detailId.value === row.id) detailId.value = null
        return refreshPlugins()
      },
    })
  }

  onDeactivated(() => {
    detailId.value = null
    installSource.value = null
  })

  return {
    tab, view, canViewPage, canInstall, canView, canUninstall, workspaceRoutes,
    register, installed: table.data, pagination: table.pagination, changePage: table.changePage,
    changePageSize: table.changePageSize, loading: table.loading, error: table.error, reload: table.reload,
    installSource, detailId, modalTarget, handleInstalled, refreshPlugins, openWorkspace, confirmUninstall,
  }
}
