export interface MarketPlugin {
  pluginId: string
  version: string
  name: string
  description: string
  downloadUrl: string
  sha256: string
  installed: boolean
}

export interface PluginMarket {
  repositoryUrl: string
  catalogAvailable: boolean
  plugins: MarketPlugin[]
}

export interface InstalledPlugin {
  id: string | number
  pluginId: string
  name: string
  version: string
  packageSize: number
  sha256: string
  createTime: string
  enabled: boolean
  grantedCapabilityCount: number
}

export interface PluginDetail {
  grants: string[]
  installation: InstalledPlugin
  manifest: {
    runtime?: string
    supportedApiVersions: number[]
    backendEntry?: string
    frontendEntry?: string
    migrationDirectory?: string
    operations: Record<string, { title: string; showInMenu?: boolean }>
    capabilities: Record<string, { required: boolean; reason: string }>
  }
}
