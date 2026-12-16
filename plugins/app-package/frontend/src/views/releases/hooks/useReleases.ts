import { computed, h, onDeactivated, onScopeDispose, ref, shallowRef } from 'vue'
import { NButton, NEllipsis, NSpace, NTag, type DataTableColumns } from 'naive-ui'
import { AppIcon, message, TableAction, useDataTable, useFormDialog, usePlugin } from '@whim/plugin-sdk'
import ReleaseForm from '../form.vue'
import { getReleaseApi } from './api'
import { platforms, states, type Filters, type Platform, type Release, type ReleaseOperations, type Summary } from './types'

/** 版本列表、当前平台汇总及受操作权限限制的发布流程。 */
export function useReleases() {
  const plugin = usePlugin<ReleaseOperations>()
  const api = getReleaseApi(plugin)
  const { openFormDialog, openConfirmDialog, openDeleteDialog } = useFormDialog()
  const platform = shallowRef<Platform>(platforms[2])
  const summary = shallowRef<Summary>()
  const selected = shallowRef<Release>()
  const showLinks = ref(false)
  const clientVersion = ref<number | null>(1)
  const allowAdd = computed(() => plugin.hasOperation('add'))
  const allowFiles = computed(() => plugin.hasCapability('plugin.files'))
  const publicEnabled = computed(() => plugin.hasCapability('plugin.public'))
  let request: AbortController | undefined
  onScopeDispose(() => request?.abort())
  onDeactivated(() => {
    selected.value = undefined
    showLinks.value = false
  })

  const columns = computed<DataTableColumns<Release>>(() => {
    const edit = plugin.hasOperation('update')
    const publish = plugin.hasOperation('publish')
    const withdraw = plugin.hasOperation('withdraw')
    const remove = plugin.hasOperation('delete')
    const buttons = Math.max(Number(withdraw), Number(edit) + Number(publish) + Number(remove))
    const items: DataTableColumns<Release> = [
      {
        title: '版本名称', key: 'versionName',
        render: row => h(NSpace, { vertical: true, size: 2 }, () => [
          h(NButton, { text: true, type: 'primary', onClick: () => { selected.value = row } },
            () => h(NEllipsis, { style: 'max-width: 130px' }, () => row.versionName)),
          row.currentRelease && h(NTag, { type: 'success', bordered: false, size: 'small' }, () => '当前发行版'),
        ]),
      },
      { title: '版本码', key: 'versionCode' },
      { title: '最低支持版本码', key: 'minimumVersionCode' },
      { title: '状态', key: 'status', render: row =>
        h(NTag, { type: states[row.status].type, size: 'small', bordered: false }, () => states[row.status].label) },
      {
        title: '分发方式', key: 'fileName', render: row => h(NSpace, { wrap: false, size: 6, align: 'center' }, () => [
          h(AppIcon, { name: row.fileName ? 'download' : 'link' }),
          h(NEllipsis, { style: 'max-width: 112px' }, () => row.fileName || '外部链接'),
        ]),
      },
      { title: '首次发布（UTC）', key: 'publishTime', render: row => row.publishTime || '—' },
      {
        title: '操作', key: 'action', fixed: 'right', width: 58 + buttons * 36,
        render: row => h(NSpace, { wrap: false, size: 6 }, () => [
          h(TableAction, { label: '版本详情', icon: 'eye', onClick: () => { selected.value = row } }),
          edit && row.status === 0 && h(TableAction, { label: '编辑草稿', icon: 'pencil', onClick: () => openDraft(row) }),
          publish && row.status !== 1 && h(TableAction, {
            label: '上架', icon: 'arrow-up', type: 'success', disabled: !!row.fileName && !allowFiles.value,
            tooltip: row.fileName && !allowFiles.value ? '上传文件的版本需要附件授权' : '上架',
            onClick: () => confirmAction(row, 'publish'),
          }),
          withdraw && row.status === 1 && h(TableAction, {
            label: '下架', icon: 'arrow-down', type: 'warning', onClick: () => confirmAction(row, 'withdraw'),
          }),
          remove && row.status !== 1 && h(TableAction, {
            label: '删除', icon: 'trash-2', type: 'error', onClick: () => confirmAction(row, 'delete'),
          }),
        ]),
      },
    ]
    return items
  })

  const [register, table] = useDataTable<Release, Filters>({
    title: '版本记录', columns, rowKey: row => row.id, scrollX: 1060,
    search: {
      defaultValues: { keyword: null, status: null },
      fields: [
        { key: 'keyword', label: '版本' },
        { key: 'status', label: '状态', format: values => values.status === null ? '' : states[values.status].label },
      ],
    },
    // 切换平台时旧响应即使晚到，也不能覆盖新平台的统计或保留可操作的旧行。
    transformData: rows => rows.filter(row => row.platform === platform.value.code),
    request: async query => {
      request?.abort()
      const controller = new AbortController()
      request = controller
      const response = await api.getPage({ ...query, platform: platform.value.code }, controller.signal)
      if (!controller.signal.aborted) summary.value = response.code === 200 ? response.data.summary : undefined
      return response
    },
  })

  /** 选择新平台后清除旧平台筛选条件和页码。 */
  function changePlatform(next: Platform) {
    if (next.code === platform.value.code) return
    platform.value = next
    summary.value = undefined
    void table.resetSearch()
  }

  /** 编辑时锁定原版本及修订号，新增完成后显示未筛选的第一页。 */
  function openDraft(row?: Release) {
    const target = platform.value
    openFormDialog({
      title: target.label + (row ? ' · 编辑草稿' : ' · 新增版本'),
      width: 650,
      formComponent: ReleaseForm,
      formProps: { platform: target, allowFiles: allowFiles.value, row },
      modalProps: { positiveText: '保存草稿' },
      successMessage: '版本草稿已保存',
      onSubmit: draft => api.saveDraft({ draft, platform: target, row }),
      onSuccess: row ? table.reload : table.resetSearch,
    })
  }

  /** 正式发布与撤回均影响客户端可见版本，确认时明确目标和影响。 */
  function confirmAction(row: Release, action: 'publish' | 'withdraw' | 'delete') {
    const name = platform.value.label + ' · ' + row.versionName + ' (#' + row.versionCode + ')'
    const label = { publish: '上架', withdraw: '下架', delete: '删除' }[action]
    const reason = {
      publish: '客户端将获取可分发版本中版本码最高的一条。上架后不能再编辑内容。',
      withdraw: row.currentRelease ? '客户端将回退到其他仍可分发的最高版本。' : '该版本将停止分发。',
      delete: '记录及其不再被引用的附件会一并删除。',
    }[action]
    const open = action === 'delete' ? openDeleteDialog : openConfirmDialog
    open({
      title: label + '版本', content: '确定' + label + '「' + name + '」吗？' + reason,
      modalProps: { positiveText: label }, successMessage: '版本已' + label,
      onSubmit: () => api.changeRelease(action, row), onSuccess: table.reload,
    })
  }

  const links = computed(() => {
    if (!publicEnabled.value) return []
    const params = { platform: platform.value.code }
    return [
      { label: '检查更新', value: plugin.getPublicUrl('query', 'checkUpdate', { ...params, versionCode: clientVersion.value ?? 0 }) },
      { label: '下载当前发行版', value: plugin.getPublicUrl('download', 'download', params) },
    ]
  })

  /** 非安全上下文无法访问剪贴板时保留可手动选择的地址。 */
  async function copyLink(value: string) {
    try {
      await navigator.clipboard.writeText(value)
      message.success('已复制地址')
    } catch {
      message.warning('无法访问剪贴板，请选中地址后手动复制')
    }
  }

  return {
    register, filters: table.searchModel, platform, summary, selected, showLinks, clientVersion, links,
    allowAdd, allowFiles, publicEnabled, changePlatform, openDraft, copyLink,
  }
}
