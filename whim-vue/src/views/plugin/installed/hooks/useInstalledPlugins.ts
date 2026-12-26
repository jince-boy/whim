import { pluginPagePath } from '../../../../../packages/plugin-sdk/src/protocol'
import { computed, h, onDeactivated, onScopeDispose, ref, shallowRef, watch } from 'vue'
import { NRadio, NRadioGroup, NSpace, NSwitch, NTag, NText, type DataTableColumns } from 'naive-ui'
import { useRouter } from 'vue-router'
import { TableAction, useDataTable } from '@/components/dataTable'
import { useFormDialog } from '@/components/formDialog'
import type { DialogController } from '@/components/formDialog/types'
import { message } from '@/plugins'
import { useAuthStore } from '@/stores/modules/auth'
import { useDictStore } from '@/stores/modules/dict'
import { usePermissionStore } from '@/stores/modules/permission'
import { useUserStore } from '@/stores/modules/user'
import { renderDictionaryTag } from '@/utils/dictionary'
import { configurePlugin, fetchPluginHistory, fetchPluginDetail, fetchPluginPage, uninstallPlugin } from './api'
import type { InstalledPlugin, InstallSource, PluginActivation } from './types'
import {
  getMissingGrantCount,
  pluginRiskNotice, needsPluginRiskConsent,
} from './usePluginDetail'

/** 卡片和表格共用当前页、已安装记录和操作权限。 */
export function useInstalledPlugins() {
  const user = useUserStore()
  const auth = useAuthStore()
  const dictionary = useDictStore()
  const permission = usePermissionStore()
  const router = useRouter()
  const { openConfirmDialog, openDeleteDialog } = useFormDialog()
  const tab = ref<'installed' | 'market'>('installed')
  const view = ref<'cards' | 'table'>('cards')
  const installSource = shallowRef<InstallSource | null>(null)
  const detailId = ref<InstalledPlugin['id'] | null>(null)
  const modalTarget = shallowRef<HTMLElement>()
  const canViewPage = computed(() => user.hasPermission('system:plugin:page'))
  const canInstall = computed(() => user.hasPermission('system:plugin:install'))
  const canView = computed(() => user.hasPermission('system:plugin:detail'))
  const canConfigure = computed(() => user.hasPermission('system:plugin:configure'))
  const canUninstall = computed(() => user.hasPermission('system:plugin:uninstall'))
  const statusId = ref<InstalledPlugin['id']>()
  const statusDialog = shallowRef<DialogController>()
  const statusLoading = computed(() => statusId.value !== undefined &&
    (!statusDialog.value || statusDialog.value.submitting.value))
  let statusRequest: AbortController | undefined
  // 路由名称可在菜单管理中修改，插件入口按已授权的工作区路径匹配。
  const workspaceRoutes = computed(() => {
    const entries = new Map<string, string>()
    for (const route of permission.dynamicRoutes) {
      if (route.viewPath !== 'plugin/workspace/index') continue
      const id = pluginPagePath.exec(route.path)?.[1]
      if (id && !entries.has(id)) entries.set(id, route.path)
    }
    return entries
  })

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
      {
        title: '状态', key: 'enabled', align: 'center',
        render: row => canConfigure.value && (row.enabled || canView.value)
          ? h(NSwitch, {
              value: row.enabled, checkedValue: true, uncheckedValue: false,
              disabled: statusId.value !== undefined,
              loading: statusId.value === row.id && statusLoading.value,
              'aria-label': `${row.name}的状态`,
              onUpdateValue: () => changePluginStatus(row, 'table'),
            }, {
              checked: () => dictionary.getDictData('sys_common_status', 0).label,
              unchecked: () => dictionary.getDictData('sys_common_status', 1).label,
            })
          : renderDictionaryTag(dictionary.getDictData('sys_common_status', row.enabled ? 0 : 1)),
      },
      { title: '已授权能力', key: 'grantedCapabilityCount' },
      { title: '安装时间', key: 'createTime', ellipsis: { tooltip: true } },
    ]
    const canOpen = workspaceRoutes.value.size > 0
    const actionCount = Number(canOpen) + Number(canView.value) + Number(canUninstall.value)
    if (actionCount) {
      items.push({
        title: '操作', key: 'action', fixed: 'right', width: 26 + actionCount * 34,
        render: row => h(NSpace, { size: 6, wrap: false }, () => [
          row.enabled && workspaceRoutes.value.has(row.pluginId) && h(TableAction, {
            label: '打开插件', icon: 'external-link', type: 'info', onClick: () => openWorkspace(row),
          }),
          canView.value && h(TableAction, {
            label: '管理', icon: 'settings-2', type: 'info', disabled: statusId.value !== undefined,
            onClick: () => { detailId.value = row.id },
          }),
          canUninstall.value && h(TableAction, {
            label: '卸载', icon: 'trash-2', type: 'error', disabled: statusId.value !== undefined,
            onClick: () => confirmUninstall(row),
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
    // 安装成功时已有回到第一页的请求，普通切回则刷新安装状态。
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

  /** 卡片直接切换状态，表格保留行内操作确认。风险和版本交接始终单独核对。 */
  async function changePluginStatus(row: Pick<InstalledPlugin, 'id' | 'name' | 'enabled' | 'version'>, source: 'cards' | 'table' | 'version') {
    if (statusId.value !== undefined || !canConfigure.value || (!row.enabled && !canView.value)) return
    const controller = new AbortController()
    statusRequest = controller
    statusId.value = row.id
    const token = auth.getToken
    const change: PluginActivation = { id: row.id, enabled: !row.enabled, statusOnly: true, grants: [] }
    const label = dictionary.getDictData('sys_common_status', change.enabled ? 0 : 1).label
    const type = change.enabled ? 'success' : 'warning'
    let content = '停用后保留权限设置和业务数据。'
    let positiveText = label
    let requireConfirmation = source !== 'cards'
    if (source === 'version') detailId.value = null
    let riskDigest: string | undefined
    let riskNotice = ''
    const grantLabels: string[] = []
    try {
      if (change.enabled) {
        const result = await fetchPluginDetail(row.id, controller.signal)
        if (controller.signal.aborted || token !== auth.getToken) return
        if (result.code !== 200) throw new Error(result.message)
        const detail = result.data
        if (detail.installation.enabled) {
          message.info('插件已启用，正在刷新列表')
          await refreshPlugins()
          return
        }
        change.grants = [...detail.grants]
        const issues = detail.activationIssues
        if (issues.length || getMissingGrantCount(detail, change.grants)) {
          message.warning(issues[0] || '请先在管理中保存必需权限')
          detailId.value = row.id
          return
        }
        change.previousDigest = detail.previousDigest
        if (detail.previousDigest) {
          const history = await fetchPluginHistory(detail.installation.pluginId, controller.signal)
          if (controller.signal.aborted || token !== auth.getToken) return
          if (history.code !== 200) throw new Error(history.message)
          const original = history.data.versions.find(version => version.sha256 === detail.previousDigest)
          const next = history.data.versions.find(version => version.id === row.id)
          if (!next || next.blockedReason) throw new Error(next?.blockedReason || '版本已变化，请刷新后重试')
          if (original) {
            for (const [code, capability] of Object.entries(next.capabilities)) {
              const previous = original.capabilities[code]
              if (!previous || previous.required !== capability.required || previous.reason !== capability.reason) {
                grantLabels.push((previous ? '调整能力 ' : '新增能力 ') + code + ' · ' + capability.reason)
              }
            }
            for (const code of Object.keys(original.capabilities)) {
              if (!next.capabilities[code]) grantLabels.push('移除能力 ' + code)
            }
            for (const script of Object.keys(next.migrations)) {
              if (!original.migrations[script]) grantLabels.push('新增迁移 ' + script)
            }
          }
        }
        content = `将按已保存的 ${change.grants.length} 项权限运行此版本。`
        requireConfirmation ||= !!detail.retainedVersion || !!detail.previousDigest
        // 归档风险确认不能代替这一次对活动版本或保留数据的交接确认。
        if (detail.retainedVersion) {
          content += `将接回 ${detail.retainedVersion} 版保留的业务表和附件。`
          positiveText = '确认接管并启用'
        } else if (detail.previousDigest) {
          content += `新版本就绪后将停用 ${detail.activeVersion} 版并接管其数据。迁移期间请求可能短暂等待，已打开的页面需重新加载。`
          positiveText = '确认切换版本'
        }
        // 旧安装或其他管理员可能已保存权限，但当前账号尚未确认这份归档。
        if (needsPluginRiskConsent(detail)) {
          requireConfirmation = true
          riskDigest = detail.installation.sha256
          riskNotice = '此插件来自本地第三方安装包。' + pluginRiskNotice
          positiveText = detail.previousDigest || detail.retainedVersion ? '同意风险并接管'
            : grantLabels.length ? '同意授权并启用' : '同意风险并启用'
        }
      }
      if (!requireConfirmation) {
        const result = await configurePlugin(change)
        if (controller.signal.aborted || token !== auth.getToken) return
        if (result.code !== 200) throw new Error(result.message)
        message.success(`已${label}「${row.name}」`)
        await refreshPlugins()
        return
      }
      statusDialog.value = openConfirmDialog({
        title: `${label}「${row.name}」`,
        content: () => h(NSpace, { vertical: true, size: 12 }, () => [
          h('div', `版本 ${row.version} · ${content}`),
          change.previousDigest && h('div', { style: { overflowWrap: 'anywhere' } }, [
            h('div', '原安装包 SHA-256'),
            h('code', change.previousDigest),
          ]),
          grantLabels.length > 0 && h('ul', {
            style: { margin: 0, paddingInlineStart: '20px', maxHeight: '32dvh', overflowY: 'auto', overflowWrap: 'anywhere' },
          }, grantLabels.map(name => h('li', name))),
          riskNotice && h(NText, { type: 'warning' }, () => riskNotice),
        ]),
        modalProps: {
          type, positiveText, positiveButtonProps: { type },
          onAfterLeave: () => {
            if (statusRequest === controller) {
              statusId.value = undefined
              statusDialog.value = undefined
            }
          },
        },
        onSubmit: () => token === auth.getToken && !controller.signal.aborted
          ? configurePlugin({ ...change, acceptedRiskSha256: riskDigest })
          : false,
        onSuccess: refreshPlugins,
      })
    } catch (cause) {
      if (!controller.signal.aborted && token === auth.getToken) {
        message.error(cause instanceof Error ? cause.message : '切换插件状态失败')
      }
    } finally {
      if (statusRequest === controller && !statusDialog.value) statusId.value = undefined
    }
  }

  /** 仅进入登录用户菜单中存在的工作区。 */
  function openWorkspace(plugin: InstalledPlugin) {
    const path = workspaceRoutes.value.get(plugin.pluginId)
    if (!plugin.enabled || !path) return
    void router.push({ path })
  }

  /** 仅数据归属版本能选择清理业务表，每次打开都默认保留。 */
  function confirmUninstall(row: InstalledPlugin) {
    const choice = ref('keep')
    const submitting = ref(false)
    openDeleteDialog({
      title: '卸载插件版本',
      content: () => h(NSpace, { vertical: true, size: 12 }, () => [
        h('div', `确定卸载「${row.name}」${row.version} 吗？卸载会移除本版本的安装包和授权。卸载最后一个版本还会移除菜单及角色授权。`),
        row.canDeleteData && h(NRadioGroup, {
          value: choice.value,
          disabled: submitting.value,
          'onUpdate:value': (value: string) => { choice.value = value },
        }, () => h(NSpace, { size: 24 }, () => [
          h(NRadio, { value: 'keep' }, () => '保留数据'),
          h(NRadio, { value: 'delete' }, () => '永久删除数据'),
        ])),
        row.canDeleteData && choice.value === 'delete'
          ? h(NText, { type: 'error' }, () => '将永久删除此版本管理的业务表和业务附件，无法恢复。')
          : h(NText, { depth: 3 }, () => row.canDeleteData
              ? '保留业务表和附件。重新安装并启用同一安装包后，自动恢复数据。'
              : '此版本没有可清理的专属业务表，卸载不会删除其他版本的数据。'),
      ]),
      modalProps: { type: 'error', positiveText: '卸载', positiveButtonProps: { type: 'error' } },
      successMessage: false,
      onSubmit: async () => {
        submitting.value = true
        try {
          const result = await uninstallPlugin({ id: row.id, keepData: choice.value !== 'delete' })
          if (result.code === 200) {
            if (result.data === false) message.warning(result.message)
            else message.success(result.message)
          }
          return result
        } finally {
          submitting.value = false
        }
      },
      onSuccess: refreshPlugins,
    })
  }

  onScopeDispose(() => statusRequest?.abort())
  onDeactivated(() => {
    statusRequest?.abort()
    statusId.value = undefined
    statusDialog.value = undefined
    detailId.value = null
    installSource.value = null
  })

  return {
    tab, view, canViewPage, canInstall, canView, canConfigure, canUninstall, workspaceRoutes, dictionary,
    statusId, statusLoading, changePluginStatus,
    register, installed: table.data, pagination: table.pagination, changePage: table.changePage,
    changePageSize: table.changePageSize, loading: table.loading, error: table.error, reload: table.reload,
    installSource, detailId, modalTarget, handleInstalled, refreshPlugins, openWorkspace, confirmUninstall,
  }
}
