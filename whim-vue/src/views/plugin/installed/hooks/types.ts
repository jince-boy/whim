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
  retainedVersion?: string
  activeVersion?: string
  previousDigest?: string
  activeGrants?: string[]
  runtimeError?: string
  activationIssues: string[]
  grants: string[]
  installation: InstalledPlugin
  manifest: {
    settings?: Record<string, { title: string; type: 'string' | 'integer' | 'boolean'; default: string | number | boolean }>
    jobs?: Record<string, { title: string; cron: string }>
    subscriptions?: Record<string, { title: string; pluginId: string; event: string }>
    services?: Record<string, { title: string }>
    publishes?: Record<string, { title: string }>
    dependencies?: Record<string, { minVersion?: string; maxVersion?: string; services?: string[] }>
    pages?: Record<string, { title: string; entry: string }>
    migrations?: Record<string, string>
    operations: Record<string, {
      title: string
      transport?: 'upload' | 'optionalUpload' | 'publicQuery' | 'publicDownload'
      path: string
      method: string
    }>
    capabilities: Record<string, { required: boolean; reason: string }>
  }
}

export interface PluginPreview {
  manifest: PluginDetail['manifest'] & Pick<InstalledPlugin, 'pluginId' | 'version' | 'name'>
  sha256: string
  author: string
  description: string
  compatibility?: { apiVersion: string; minHostVersion?: string; maxHostVersion?: string }
  migrations: Record<string, string>
  current?: PluginPreview['manifest']
}

export interface PluginHistory {
  versions: (Pick<InstalledPlugin, 'id' | 'version' | 'sha256' | 'enabled'> & {
    capabilities: PluginDetail['manifest']['capabilities']
    migrations: Record<string, string>
    blockedReason?: string
  })[]
  operations: {
    action: string
    version?: string
    sha256: string
    previousDigest?: string
    stage: string
    failureReason?: string
    operatorId?: number | string
    time: string
  }[]
}

export type PluginSettings = Record<string, string | number | boolean>
