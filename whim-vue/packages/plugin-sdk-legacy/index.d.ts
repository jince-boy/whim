import type { DefineComponent } from 'vue'

type DisplayField = DefineComponent<{ field: string; title: string }>
export const PluginCollection: DefineComponent<{
  operation: string
  title: string
  groupBy: string
  initialGroup: string
  currentLabel: string
}>
export const PluginColumn: DisplayField
export const PluginDetail: DisplayField
export const PluginMetric: DisplayField
export const PluginState: DefineComponent<{ value: number; title: string }>
export const PluginAction: DefineComponent<{
  operation: string
  title: string
  intent: 'create' | 'edit' | 'publish' | 'withdraw' | 'delete'
  statuses?: readonly number[]
}>
export const PluginForm: DefineComponent<{ operations: readonly string[] }>
export const PluginField: DefineComponent<{ name: string; immutable?: boolean; multiline?: boolean }>
