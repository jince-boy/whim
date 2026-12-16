import type { TagProps } from 'naive-ui'

export type Value = string | number | boolean
export type PluginRow = Record<string, Value | null>
export type Draft = Record<string, Value | File | null>

export interface Choice {
  value: string | number
  label: string
  tone?: TagProps['type']
  grant?: string
  requiresRow?: string
}

export interface Column {
  key: string
  label: string
  options?: Choice[]
  fallback?: string
  badge?: { field: string; label: string }
}

export interface Field {
  key: string
  label: string
  kind: 'text' | 'integer' | 'textarea' | 'select' | 'file' | 'url'
  required?: boolean
  initial?: Value
  lockedOnEdit?: boolean
  min?: number
  maxLength?: number
  options?: Choice[]
  when?: { field: string; equals: Value }
  acceptByFilter?: Record<string, string>
}

export interface Action {
  operation: string
  label: string
  kind: 'edit' | 'delete' | 'command'
  icon?: string
  when?: { field: string; values: Value[] }
}

export interface NativePage {
  format: 'whim.table.v1'
  title: string
  list: string
  rowKey: string
  filter?: { key: string; label: string; options: Choice[] }
  columns: Column[]
  details?: Column[]
  fields?: Field[]
  editKeys?: string[]
  create?: { operation: string; label: string }
  actions: Action[]
  publicLinks?: {
    label: string
    operation: string
    endpoint: 'query' | 'download'
    params?: Record<string, Value>
  }[]
}

export interface Workspace {
  pageFormat?: 'whim.native.v1'
  nativeSource?: string
  version?: string
  revision?: string
  page?: NativePage
  operations: string[]
  grants: string[]
}

export interface FormProps {
  fields: Field[]
  row?: PluginRow
  grants: string[]
  filterValue: string | number
}
