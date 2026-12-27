import type { PluginRegistration } from '../../../../../packages/plugin-sdk/src/protocol'

export interface Workspace {
  pageFormat: 'whim.vue'
  name: string
  version: string
  revision: string
  activation: string
  resourceBase: string
  uploadLimit?: number
  registration: PluginRegistration
}

export interface PluginCommand {
  page: string
  activation: string
  pluginId: string
  revision: string
  operation: string
  input: Record<string, unknown>
}
