import { computed, h } from 'vue'
import { NSpace, type DataTableColumns } from 'naive-ui'
import { TableAction, useDataTable, useFormDialog, usePlugin } from '@whim/plugin-sdk'
import NoteForm from '../form.vue'
import { getNoteApi } from './api'
import type { Note, NoteOperations, NoteQuery } from './types'

/** 按当前安装授权和操作权限展示个人备忘。 */
export function useNotes() {
  const plugin = usePlugin<NoteOperations>()
  const api = getNoteApi(plugin)
  const { openFormDialog, openDeleteDialog } = useFormDialog()
  const canAdd = computed(() => plugin.hasOperation('addNote'))
  const columns = computed<DataTableColumns<Note>>(() => {
    const items: DataTableColumns<Note> = [
      { title: '标题', key: 'title', ellipsis: { tooltip: true } },
      { title: '内容', key: 'value', ellipsis: { tooltip: true } },
    ]
    const edit = plugin.hasOperation('updateNote')
    const remove = plugin.hasOperation('deleteNote')
    if (edit || remove) {
      items.push({
        title: '操作', key: 'action', fixed: 'right', width: edit && remove ? 90 : 58,
        render: row => h(NSpace, { wrap: false, size: 6 }, () => [
          edit && h(TableAction, { label: '编辑', icon: 'pencil', onClick: () => openNote(row) }),
          remove && h(TableAction, {
            label: '删除', icon: 'trash-2', type: 'error', onClick: () => deleteNote(row),
          }),
        ]),
      })
    }
    return items
  })
  const [registerTable, table] = useDataTable<Note, NoteQuery>({
    title: '我的备忘',
    columns,
    rowKey: note => note.id,
    search: { defaultValues: { title: null }, fields: [{ key: 'title', label: '标题' }] },
    request: api.getNotes,
  })

  /** 更新使用打开时的版本，冲突由宿主提示并保留编辑草稿。 */
  function openNote(note?: Note) {
    openFormDialog({
      title: note ? '编辑备忘' : '新增备忘',
      formComponent: NoteForm,
      formProps: { note },
      onSubmit: draft => note ? api.updateNote({ ...note, ...draft }) : api.addNote(draft),
      onSuccess: note ? table.reload : table.search,
    })
  }

  /** 确认后按主键和原版本删除。 */
  function deleteNote(note: Note) {
    openDeleteDialog({
      content: '确定删除「' + note.title + '」吗？',
      onSubmit: () => api.deleteNote(note),
      onSuccess: table.reload,
    })
  }

  return { registerTable, searchModel: table.searchModel, canAdd, openNote }
}
