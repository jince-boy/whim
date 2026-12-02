import { computed, h, ref, shallowRef } from 'vue'
import { NDropdown, NSpace, NTag, type DataTableColumns } from 'naive-ui'
import { TableAction, useDataTable, type TablePage } from '@/components/dataTable'
import { useFormDialog } from '@/components/formDialog'
import { invoke } from './api'
import { visible } from './usePluginForm'
import type { Action, Column, NativePage, PluginRow } from './types'
import PluginForm from '../form.vue'

export interface TableProps {
  pluginId: string
  page: NativePage
  operations: string[]
  grants: string[]
}

export function usePluginTable(props: TableProps) {
  const { page } = props
  const { openConfirmDialog, openDeleteDialog, openFormDialog } = useFormDialog()
  const filterValue = ref(page.filter?.options[0]?.value ?? '')
  const selected = shallowRef<PluginRow>()
  const showingDetail = ref(false)
  const can = (code: string) => props.operations.includes(code)
  const filterInput = (): PluginRow => (page.filter ? { [page.filter.key]: filterValue.value } : {})
  const actions = page.actions.filter((action) => can(action.operation))
  const hasDetails = !!page.details?.length

  function display(column: Column, row: PluginRow) {
    const value = row[column.key]
    return (
      column.options?.find((option) => option.value === value)?.label ??
      String(value ?? column.fallback ?? '—')
    )
  }

  function edit(label: string, operation: string, row?: PluginRow) {
    const filter = filterInput()
    const fields = page.fields || []
    openFormDialog({
      title: label,
      width: 560,
      formComponent: PluginForm,
      formProps: { fields, grants: props.grants, filterValue: filterValue.value, row },
      onSubmit: (draft) => {
        const input = { ...filter }
        let upload: File | undefined
        for (const field of fields) {
          if (!visible(field, draft)) continue
          const value = draft[field.key]
          if (field.kind === 'file') {
            if (value instanceof File) upload = value
          } else if (!(value instanceof File)) input[field.key] = value ?? null
        }
        if (row) for (const key of [page.rowKey, ...(page.editKeys || [])]) input[key] = row[key]
        return invoke(props.pluginId, operation, input, upload)
      },
      onSuccess: () => (row ? table.reload() : table.search()),
    })
  }

  function perform(action: Action, row: PluginRow) {
    if (action.kind === 'edit') return edit(action.label, action.operation, row)
    const confirm = action.kind === 'delete' ? openDeleteDialog : openConfirmDialog
    confirm({
      title: action.label,
      content: '确认' + action.label + '「' + display(page.columns[0]!, row) + '」？',
      onSubmit: () => invoke(props.pluginId, action.operation, { [page.rowKey]: row[page.rowKey] }),
      onSuccess: table.reload,
    })
  }

  function rowButtons(row: PluginRow) {
    const buttons = actions
      .filter((a) => !a.when || a.when.values.some((v) => v === row[a.when!.field]))
      .map((a) => ({
        label: a.label,
        icon: a.icon || 'circle',
        kind: a.kind,
        run: () => perform(a, row),
      }))
    if (hasDetails)
      buttons.push({
        label: '详情',
        icon: 'eye',
        kind: 'command',
        run: () => {
          selected.value = row
          showingDetail.value = true
        },
      })
    if (buttons.length > 4)
      buttons.sort((a, b) => Number(b.kind === 'delete') - Number(a.kind === 'delete'))
    const direct = buttons.length > 4 ? buttons.slice(0, 3) : buttons
    const nodes = direct.map((item) =>
      h(TableAction, {
        label: item.label,
        icon: item.icon,
        onClick: item.run,
        type: item.kind === 'delete' ? 'error' : item.kind === 'edit' ? 'warning' : 'info',
      }),
    )
    if (buttons.length > 4)
      nodes.push(
        h(
          NDropdown,
          {
            options: buttons.slice(3).map((item, index) => ({ label: item.label, key: index + 3 })),
            onSelect: (index: number) => buttons[index]?.run(),
            trigger: 'click',
          },
          () => h(TableAction, { label: '更多', icon: 'ellipsis' }),
        ),
      )
    return h(NSpace, { wrap: false, size: 6 }, () => nodes)
  }

  const columns: DataTableColumns<PluginRow> = page.columns.map((column) => ({
    key: column.key,
    title: column.label,
    ellipsis: { tooltip: true },
    render: (row) => {
      const label = display(column, row)
      const option = column.options?.find((item) => item.value === row[column.key])
      if (option?.tone) return h(NTag, { size: 'small', type: option.tone }, () => label)
      if (column.badge && row[column.badge.field])
        return h(NSpace, { size: 4 }, () => [
          label,
          h(NTag, { size: 'small', type: 'success' }, () => column.badge!.label),
        ])
      return label
    },
  }))
  const buttonCount = Math.min(4, actions.length + Number(hasDetails))
  if (buttonCount)
    columns.push({
      key: '__actions',
      title: '操作',
      fixed: 'right',
      width: buttonCount * 38 + 16,
      render: rowButtons,
    })
  const [registerTable, table] = useDataTable<PluginRow>(() => ({
    title: page.title,
    columns,
    rowKey: (row) => String(row[page.rowKey]),
    scrollX: page.columns.length * 135 + buttonCount * 38,
    toolbar: { buttons: page.create && can(page.create.operation) ? ['add'] : [] },
    request: (query) =>
      invoke<TablePage<PluginRow>>(props.pluginId, page.list, { ...query, ...filterInput() }),
  }))
  function create() {
    if (page.create && can(page.create.operation)) edit(page.create.label, page.create.operation)
  }
  function selectFilter(value: string | number) {
    filterValue.value = value
    void table.search()
  }
  const links = computed(() => {
    if (!props.grants.includes('plugin.public')) return []
    const base = new URL(
      (import.meta.env.VITE_API_BASE_URL || '/').replace(/\/?$/, '/'),
      location.origin,
    )
    return (page.publicLinks || []).map((link) => {
      const url = new URL('pluginPublic/' + link.endpoint, base)
      for (const [key, value] of Object.entries({ ...link.params, ...filterInput() }))
        url.searchParams.set(key, String(value))
      url.searchParams.set('pluginId', props.pluginId)
      url.searchParams.set('operation', link.operation)
      return { label: link.label, url: url.href }
    })
  })
  return {
    registerTable,
    create,
    filterValue,
    selectFilter,
    links,
    selected,
    showingDetail,
    display,
  }
}
