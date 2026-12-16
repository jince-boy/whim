import type { TablePage, TablePageQuery } from '@whim/plugin-sdk'

export interface Note {
  id: string
  version: number
  title: string
  value: string
}
export type NoteDraft = Pick<Note, 'title' | 'value'>
export interface NoteQuery {
  title: string | null
}

export interface NoteOperations {
  getNotes: { input: NoteQuery & TablePageQuery; output: TablePage<Note> }
  addNote: { input: NoteDraft; output: Note['id'] }
  updateNote: { input: Note; output: void }
  deleteNote: { input: Pick<Note, 'id' | 'version'>; output: void }
}
