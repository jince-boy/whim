import type { TablePageQuery } from '@whim/plugin-sdk'

export const platformFiles = {
  ANDROID: { label: 'Android', accept: '.apk' },
  IOS: { label: 'iOS', accept: '.ipa' },
  HARMONY: { label: '鸿蒙', accept: '.app,.hap' },
  WINDOWS: { label: 'Windows', accept: '.exe,.msi,.msix,.msixbundle,.appx,.appxbundle,.zip' },
} as const
export type Platform = keyof typeof platformFiles
export const platforms = Object.entries(platformFiles).map(([value, item]) => ({ value, label: item.label }))
export const labels = { DRAFT: '草稿', PUBLISHED: '已上架', WITHDRAWN: '已下架' } as const
export type Status = keyof typeof labels
export const statuses = Object.entries(labels).map(([value, label]) => ({ value, label }))
export interface ReleaseQuery extends TablePageQuery {
  versionName: string
  platform: Platform | null
  status: Status | null
}
export interface Release {
  id: string
  revision: number
  versionName: string
  versionCode: number
  minimumVersionCode: number
  platform: Platform
  releaseNotes: string
  fileName: string
  fileSize: number
  status: Status
  publishedAt?: string | null
}
export interface Draft {
  platform: Platform
  versionCode: number | null
  versionName: string
  minimumVersionCode: number | null
  releaseNotes: string
  file?: File
}
export type Change = Pick<Release, 'id' | 'revision'>
export type Action = 'publish' | 'withdraw' | 'delete'
