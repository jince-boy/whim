export type InstallSource = 'local' | File | MarketPlugin

export interface MarketPlugin {
  pluginId: string
  logo?: string | null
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
  canDeleteData: boolean
  logo?: string | null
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
  savedCapabilityCount?: number | null
}

export interface PluginActivation {
  id: InstalledPlugin['id']
  enabled: boolean
  grantsOnly?: boolean
  statusOnly?: boolean
  grants: string[]
  acceptedRiskSha256?: string
  previousDigest?: string
}

export interface PluginDetail {
  riskAccepted: boolean
  canRestoreGrants?: boolean
  retainedVersion?: string
  activeVersion?: string
  previousDigest?: string
  activeGrants?: string[]
  processId?: number | string
  runtimeError?: string
  activationIssues: string[]
  databaseIssue?: string | null
  grants: string[]
  installation: InstalledPlugin
  manifest: {
    runtime?: 'java'
    pages?: Record<string, { title: string; entry: string }>
    migrations?: Record<string, string>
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
    operations: Record<string, { title: string; showInMenu?: boolean; action?: string; acceptFile?: boolean; public?: string; path?: string; method?: string }>
    capabilities: Record<string, { required: boolean; reason: string; url?: string }>
  }
}
