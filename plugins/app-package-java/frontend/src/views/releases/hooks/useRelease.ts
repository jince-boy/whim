import { computed, h } from 'vue'
import { NTag, type DataTableColumns } from 'naive-ui'
import { TableAction, useDataTable, useFormDialog, useUserStore } from '@whim/plugin-sdk'
import ReleaseForm from '../form.vue'
import { changeRelease, getReleasePage, saveDraft } from './api'
import { labels, platformFiles, type Action, type Release, type ReleaseQuery } from './types'

export function useRelease() {
  const user = useUserStore()
  const can = (operation: string) => user.hasPermission('plugin:appPackage:' + operation)
  const { openFormDialog, openConfirmDialog } = useFormDialog()
  const titles = { publish: '上架', withdraw: '下架', delete: '删除' }
  const columns = computed<DataTableColumns<Release>>(() => {
    const list: DataTableColumns<Release> = [
      { title: '平台', key: 'platform', render: item => platformFiles[item.platform].label },
      { title: '版本名称', key: 'versionName', ellipsis: { tooltip: true } },
      { title: '版本码', key: 'versionCode' },
      { title: '最低支持版本码', key: 'minimumVersionCode' },
      { title: '安装文件', key: 'fileName', ellipsis: { tooltip: true } },
      { title: '大小', key: 'fileSize', render: item => (item.fileSize / 1048576).toFixed(2) + ' MiB' },
      { title: '更新说明', key: 'releaseNotes', ellipsis: { tooltip: true } },
      { title: '首次上架（UTC）', key: 'publishedAt', render: item => item.publishedAt || '—', ellipsis: { tooltip: true } },
      { title: '状态', key: 'status', render: item => h(NTag, {
        bordered: false,
        type: item.status === 'PUBLISHED' ? 'success' : item.status === 'DRAFT' ? 'info' : 'default',
      }, () => labels[item.status]) },
    ]
    const count = Math.max(['update', 'publish', 'delete'].filter(can).length, Number(can('withdraw')))
    if (count) list.push({
      title: '操作', key: 'action', fixed: 'right', width: Math.max(64, 12 + count * 38),
      // 状态切换后必须卸载原操作，避免旧按钮复用新操作的事件和提示。
      render: item => h('div', { class: 'release-actions', key: item.id + ':' + item.status }, [
        item.status === 'DRAFT' && can('update') ?
          h(TableAction, { key: 'edit', label: '编辑', icon: 'pencil', type: 'warning', onClick: () => openDraft(item) }) : null,
        item.status !== 'PUBLISHED' && can('publish') ?
          h(TableAction, { key: 'publish', label: '上架', icon: 'arrow-up', type: 'success', onClick: () => confirm('publish', item) }) : null,
        item.status === 'PUBLISHED' && can('withdraw') ?
          h(TableAction, { key: 'withdraw', label: '下架', icon: 'arrow-down', type: 'warning', onClick: () => confirm('withdraw', item) }) : null,
        item.status !== 'PUBLISHED' && can('delete') ?
          h(TableAction, { key: 'delete', label: '删除', icon: 'trash-2', type: 'error', onClick: () => confirm('delete', item) }) : null,
      ]),
    })
    return list
  })
  const [registerTable, table] = useDataTable<Release, Omit<ReleaseQuery, 'pageNum' | 'pageSize'>>(() => ({
    title: '软件包版本',
    columns,
    rowKey: item => item.id,
    scrollX: 1360,
    request: getReleasePage,
    search: {
      defaultValues: { versionName: '', platform: null, status: null },
      fields: [
        { key: 'versionName', label: '版本名称' },
        { key: 'platform', label: '发布平台', format: model => model.platform ? platformFiles[model.platform].label : '' },
        { key: 'status', label: '状态', format: model => model.status ? labels[model.status] : '' },
      ],
    },
    toolbar: { buttons: can('add') ? ['add'] : [], showFullscreen: false },
  }))

  function openDraft(current?: Release) {
    openFormDialog({
      title: current ? '编辑草稿' : '新增版本',
      width: 620,
      formComponent: ReleaseForm,
      formProps: { current },
      onSubmit: model => saveDraft(model, current),
      onSuccess: table.reload,
      successMessage: '草稿已保存',
    })
  }

  function confirm(action: Action, row: Release) {
    const name = titles[action]
    const hint = action === 'publish' ? '上架后安装文件将公开下载，请先核验来源与签名。'
      : action === 'withdraw' ? '客户端将回退到该平台仍在上架的最高版本。' : '删除后无法在列表中恢复。'
    openConfirmDialog({
      title: name + '版本',
      content: '确认' + name + ' ' + platformFiles[row.platform].label + ' ' + row.versionName + '（' + row.versionCode + '）？' + hint,
      onSubmit: () => changeRelease(action, row),
      onSuccess: table.reload,
      successMessage: '版本已' + name,
    })
  }
  return { registerTable, form: table.searchModel, openDraft }
}
