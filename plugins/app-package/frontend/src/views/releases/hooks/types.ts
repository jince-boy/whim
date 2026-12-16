import type { TablePage, TablePageQuery } from '@whim/plugin-sdk'

/** 与软件包工作区的协议值一致，平台及后缀由插件随版本一起发布。 */
export const platforms = [
  { code: 'HARMONY', label: '鸿蒙', accept: '.app,.hap' },
  { code: 'IOS', label: 'iOS', accept: '.ipa' },
  { code: 'ANDROID', label: '安卓', accept: '.apk' },
  { code: 'WINDOWS', label: 'Windows', accept: '.exe,.msi,.msix,.msixbundle,.appx,.appxbundle,.zip' },
] as const

export type Platform = (typeof platforms)[number]
export type Status = 0 | 1 | 2
export type Delivery = 'LINK' | 'FILE' | 'KEEP'

export const states = [
  { value: 0, label: '草稿', type: 'warning' },
  { value: 1, label: '已上架', type: 'success' },
  { value: 2, label: '已下架', type: 'default' },
] as const

export interface Release {
  id: string | number
  revision: number
  platform: Platform['code']
  versionName: string
  versionCode: number
  minimumVersionCode: number
  releaseNotes: string
  fileName: string | null
  downloadUrl: string | null
  status: Status
  currentRelease: boolean
  publishTime: string | null
}

export interface Summary {
  total: number
  drafts: number
  published: number
  withdrawn: number
  currentName: string | null
  currentCode: number | null
}

export interface Filters {
  status: Status | null
  keyword: string | null
}

export interface Draft {
  versionName: string
  versionCode: number | null
  minimumVersionCode: number | null
  releaseNotes: string
  delivery: Delivery
  downloadUrl: string
  file: File | null
}

type DraftInput = Pick<Release, 'platform' | 'versionName' | 'versionCode' | 'minimumVersionCode' | 'releaseNotes'> & {
  delivery: Delivery
  downloadUrl?: string
}
type Revision = Pick<Release, 'id' | 'revision'>
type ReleaseCommand = { input: Revision; output: void }

export interface ReleaseOperations {
  page: { input: Filters & TablePageQuery & Pick<Release, 'platform'>; output: TablePage<Release> & { summary: Summary } }
  add: { input: DraftInput; output: void }
  update: { input: DraftInput & Revision; output: void }
  delete: ReleaseCommand
  publish: ReleaseCommand
  withdraw: ReleaseCommand
}
