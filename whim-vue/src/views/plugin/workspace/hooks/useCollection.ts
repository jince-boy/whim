import { computed, h, onScopeDispose, ref, shallowRef } from 'vue'
import { NButton, NEllipsis, NSpace, NTag, type DataTableColumns } from 'naive-ui'
import { TableAction, useDataTable } from '@/components/dataTable'
import { useFormDialog } from '@/components/formDialog'
import { message } from '@/plugins'
import CollectionForm from '../form.vue'
import { invoke } from './api'
import type { CollectionProps, CollectionResult, CollectionRow, PluginAction } from './types'

type Filters = { keyword: string | null; status: number | null }
type Action = [string, PluginAction]

/** 宿主列表只渲染普通文本、表单与固定按钮，操作和版本均绑定到这次工作区响应。 */
export function useCollection(props: CollectionProps) {
  const { openFormDialog, openConfirmDialog, openDeleteDialog } = useFormDialog()
  const page = props.workspace.operations[props.operation]!
  const groups = page.fields[props.view.groupBy]?.options ?? {}
  const group = ref(props.view.initialGroup)
  const states = Object.entries(props.view.states).map(([value, label]) => ({ value: Number(value), label }))
  const summary = shallowRef<CollectionResult>()
  const detail = shallowRef<CollectionRow>()
  const showLinks = ref(false)
  const clientVersion = ref<number | null>(1)
  const operations = Object.entries(props.workspace.operations)
  const create = operations.find(([, item]) => item.intent === 'create')
  const commands = operations.filter(([, item]) => item.intent && item.intent !== 'create')
  const icons = { edit: 'pencil', publish: 'arrow-up', withdraw: 'arrow-down', delete: 'trash-2', create: 'plus' } as const
  const headers = Object.entries(props.view.columns)
  const primary = headers[0]![0]
  const lifetime = new AbortController()
  let request: AbortController | undefined
  onScopeDispose(() => {
    lifetime.abort()
    request?.abort()
  })

  function command(operation: string, input: Record<string, unknown>) {
    return { pluginId: props.pluginId, revision: props.workspace.revision, operation, input }
  }

  function rowActions(status: number) {
    return commands.filter(([, action]) => !action.statuses || action.statuses.includes(status))
  }

  const columns = computed<DataTableColumns<CollectionRow>>(() => {
    const items: DataTableColumns<CollectionRow> = headers.map(([key, title]) => ({
      title, key, titleEllipsis: true, ellipsis: { tooltip: true },
      render: row => {
        if (key === primary) {
          return h(NSpace, { vertical: true, size: 2 }, () => [
            h(NButton, { text: true, type: 'primary', onClick: () => { detail.value = row } },
              () => h(NEllipsis, { style: 'max-width: 130px' }, () => String(row[key] ?? '—'))),
            String(row.id) === String(summary.value?.currentId)
              && h(NTag, { size: 'small', type: 'success', bordered: false }, () => props.view.currentLabel),
          ])
        }
        if (key === 'status') {
          return h(NTag, { size: 'small', bordered: false, type: row.status === 1 ? 'success' : row.status === 0 ? 'warning' : 'default' },
            () => props.view.states[row.status] ?? '—')
        }
        return row[key] ?? '—'
      },
    }))
    const count = Math.max(0, ...states.map(state => rowActions(state.value).length))
    items.push({
      title: '操作', key: 'action', fixed: 'right', width: 58 + count * 36,
      render: row => h(NSpace, { size: 6, wrap: false }, () => [
        h(TableAction, { label: '详情', icon: 'eye', onClick: () => { detail.value = row } }),
        ...rowActions(row.status).map(item => h(TableAction, {
          label: item[1].title, icon: icons[item[1].intent!],
          type: item[1].intent === 'delete' ? 'error' : item[1].intent === 'publish' ? 'success' : 'warning',
          onClick: () => runAction(item, row),
        })),
      ]),
    })
    return items
  })

  const [register, table] = useDataTable<CollectionRow, Filters>(() => ({
    title: '记录列表', rowKey: row => row.id, columns, scrollX: 1050,
    search: {
      defaultValues: { keyword: null, status: null },
      fields: [
        { key: 'keyword', label: '关键词' },
        { key: 'status', label: '状态', format: values => values.status === null ? '' : props.view.states[values.status] ?? '' },
      ],
    },
    transformData: rows => rows.filter(item => item[props.view.groupBy] === group.value),
    request: async query => {
      request?.abort()
      const controller = new AbortController()
      request = controller
      const response = await invoke<CollectionResult>(command(props.operation, {
        ...query, [props.view.groupBy]: group.value,
      }), controller.signal)
      if (response.code !== 200) throw new Error(response.message)
      if (!controller.signal.aborted) summary.value = response.data
      // 查询模板使用已审批的数据库列名，表单和表头使用小驼峰字段。
      const data = response.data.data.map(row => Object.fromEntries(Object.entries(row)
        .map(([name, value]) => [name.replace(/_([a-z])/g, (_, letter: string) => letter.toUpperCase()), value])) as CollectionRow)
      const total = response.data.total
      return { ...response, data: { data, total, currentPage: query.pageNum, size: query.pageSize, pages: Math.ceil(total / query.pageSize) } }
    },
  }))

  function switchGroup(next: string) {
    if (group.value === next) return
    group.value = next
    summary.value = undefined
    detail.value = undefined
    void table.resetSearch()
  }

  function runAction([code, action]: Action, row?: CollectionRow) {
    const target = group.value
    const identity = row ? { id: row.id, revision: row.revision } : {}
    if (action.intent === 'create' || action.intent === 'edit') {
      openFormDialog({
        title: groups[target] + ' · ' + action.title, width: 650,
        formComponent: CollectionForm, formProps: { groupBy: props.view.groupBy, group: target, action, row },
        modalProps: { positiveText: '保存' },
        onSubmit: draft => invoke(command(code, {
          ...draft.values, ...identity, [props.view.groupBy]: target,
        }), lifetime.signal, draft.file ?? undefined),
        onSuccess: row ? table.reload : table.resetSearch,
      })
      return
    }
    if (!row) return
    const confirm = action.intent === 'delete' ? openDeleteDialog : openConfirmDialog
    const hint = action.intent === 'delete' ? '当前安装版本关联的附件也会删除。'
      : action.intent === 'publish' ? '上架后不能直接编辑，已授权的公开接口将同步生效。' : '下架后停止分发这条记录。'
    confirm({
      title: action.title, content: '确定' + action.title + '「' + groups[target] + ' · ' + row[primary] + '」吗？' + hint,
      modalProps: { positiveText: action.title },
      onSubmit: () => invoke(command(code, identity), lifetime.signal),
      onSuccess: table.reload,
    })
  }

  const links = computed(() => Object.entries(props.workspace.publicOperations ?? {}).map(([code, item]) => {
    const url = new URL(import.meta.env.VITE_API_BASE_URL + '/pluginPublic/' + item.kind, location.origin)
    url.searchParams.set('pluginId', props.pluginId)
    url.searchParams.set('operation', code)
    url.searchParams.set(props.view.groupBy, group.value)
    if (item.fields.versionCode) url.searchParams.set('versionCode', String(clientVersion.value ?? 0))
    return { title: item.title, url: url.href }
  }))

  async function copyLink(value: string) {
    try {
      await navigator.clipboard.writeText(value)
      message.success('已复制地址')
    } catch {
      message.warning('请选中地址后手动复制')
    }
  }

  const details = Object.entries({ ...props.view.columns, ...props.view.details })
  const keyword = page.fields.keyword
  const versionField = Object.values(props.workspace.publicOperations).find(item => item.fields.versionCode)?.fields.versionCode

  return {
    register, filters: table.searchModel, group, groups, summary, states, create, runAction, switchGroup,
    detail, details, links, showLinks, clientVersion, copyLink, keyword, versionField,
  }
}
