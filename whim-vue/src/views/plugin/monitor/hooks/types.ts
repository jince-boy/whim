export interface PluginIncident {
  time: number
  operation: string
  elapsed: number
  reason: string
}

export interface PluginMetrics {
  id: string | number
  pluginId: string
  name: string
  version: string
  enabled: boolean
  runtimeError?: string
  concurrent: number
  limit: number
  consecutiveFailures: number
  blockedUntil: number
  probing: boolean
  requests: number
  failures: number
  rejected: number
  slow: number
  average: number
  p95: number
  p99: number
  trend: { time: number; requests: number; failures: number; slow: number; rejected: number }[]
  incidents: PluginIncident[]
}
