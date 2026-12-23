import type { PluginRegistration } from '../../../../../packages/plugin-sdk/src/protocol'

export interface JavaWorkspace {
  pageFormat: 'whim.sandbox'
  name: string
  version: string
  revision: string
  activation: string
  resourceBase: string
  registration: PluginRegistration
}

export interface Workspace {
  pageFormat: 'whim.actions.v1'
  name: string
  version: string
  revision: string
  operations: Record<string, PluginAction>
  publicOperations: Record<string, { title: string; kind: 'query' | 'download'; fields: Record<string, Field> }>
}

export interface PluginAction {
  title: string
  action: string
  url: string
  acceptFile: boolean
  fields: Record<string, Field>
  optionalFile?: boolean
  intent?: 'create' | 'edit' | 'publish' | 'withdraw' | 'delete'
  statuses?: number[]
  view?: CollectionView
}

export interface Field {
  title: string
  type: 'text' | 'integer' | 'ids' | 'boolean'
  required: boolean
  min?: number
  max?: number
  initial?: number
  maxLength?: number
  immutable?: boolean
  multiline?: boolean
  options?: Record<string, string>
  extensions?: Record<string, string[]>
}

export interface CollectionView {
  groupBy: string
  initialGroup: string
  columns: Record<string, string>
  details?: Record<string, string>
  states: Record<string, string>
  currentLabel: string
  metrics: Record<string, string>
}

export interface CollectionProps {
  pluginId: string
  workspace: Workspace
  operation: string
  view: CollectionView
}

export interface CollectionRow extends Record<string, string | number | null> {
  id: string
  revision: number
  status: number
}

export interface CollectionResult {
  data: CollectionRow[]
  total: number
  currentId: string | number | null
  currentName: string | null
  currentCode: number | null
  [key: string]: unknown
}

export interface CollectionDraft {
  values: Record<string, string | number | null>
  file: File | null
}

export interface CollectionFormProps {
  groupBy: string
  group: string
  action: PluginAction
  row?: CollectionRow
}

export interface PluginCommand {
  page?: string
  activation?: string
  pluginId: string
  revision: string
  operation: string
  input: Record<string, unknown>
}
