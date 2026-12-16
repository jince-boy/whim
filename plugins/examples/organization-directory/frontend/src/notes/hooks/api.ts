import type { TypedPluginContext } from '@whim/plugin-sdk'
import type { NoteOperations } from './types'

/** 插件标识由工作区绑定，业务参数只包含当前操作需要的数据。 */
export function getNoteApi(plugin: TypedPluginContext<NoteOperations>) {
  return {
    getNotes: (query: NoteOperations['getNotes']['input']) => plugin.invoke('getNotes', query),
    addNote: (draft: NoteOperations['addNote']['input']) => plugin.invoke('addNote', draft),
    updateNote: (note: NoteOperations['updateNote']['input']) => plugin.invoke('updateNote', note),
    deleteNote: ({ id, version }: NoteOperations['deleteNote']['input']) => plugin.invoke('deleteNote', { id, version }),
  }
}
