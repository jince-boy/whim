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
  official: boolean
  createTime: string
  enabled: boolean
  grantedCapabilityCount: number
}

export interface PluginActivation {
  id: InstalledPlugin['id']
  enabled: boolean
  grants: string[]
  acceptedRiskSha256?: string
}

export interface PluginDetail {
  activationIssues: string[]
  databaseIssue?: string | null
  grants: string[]
  installation: InstalledPlugin
  manifest: {
    supportedApiVersions: number[]
    manifestVersion: number
    database?: Record<string, {
      scope: 'owner' | 'role' | 'sequence'
      operations: Record<string, {
        select?: string[]
        insert?: string[]
        update?: string[]
        delete?: boolean
        public?: 'query' | 'download'
      }>
    }>
    operations: Record<string, { title: string; showInMenu?: boolean; action?: string; acceptFile?: boolean; public?: string }>
    capabilities: Record<string, { required: boolean; reason: string; url?: string }>
  }
}
