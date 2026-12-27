import type { ApplicationVO, ReleaseVO } from '../../../whim.generated'

export type Release = Required<Omit<ReleaseVO, 'publishedAt'>> & Pick<ReleaseVO, 'publishedAt'>
export type Application = Required<ApplicationVO>
export type Action = 'publish' | 'withdraw' | 'delete'
export interface Draft {
  platform: string
  channel: string
  versionCode: number | null
  versionName: string
  minimumVersionCode: number | null
  releaseNotes: string
  rollout: number | null
  source: 'local' | 'external'
  externalUrl: string
  file?: File
}

export const platforms = [
  { label: 'Android', value: 'ANDROID', accept: '.apk' },
  { label: 'iOS', value: 'IOS', accept: '.ipa' },
  { label: '鸿蒙', value: 'HARMONY', accept: '.app,.hap' },
  { label: 'Windows', value: 'WINDOWS', accept: '.exe,.msi,.msix,.msixbundle,.appx,.appxbundle,.zip' },
  { label: 'macOS', value: 'MACOS', accept: '.dmg,.pkg,.zip' },
  { label: 'Linux', value: 'LINUX', accept: '.deb,.rpm,.appimage,.gz,.xz,.zip' },
]
export const channels = [{ label: '正式版', value: 'stable' }, { label: '测试版', value: 'beta' }]
export const states = [
  { label: '草稿', value: 'DRAFT' },
  { label: '已上架', value: 'PUBLISHED' },
  { label: '已下架', value: 'WITHDRAWN' },
]

/** 将接口平台码转为产品名称。 */
export function platformName(value: string) {
  return platforms.find(item => item.value === value)?.label ?? value
}

/** 安装文件与宿主上传上限统一按二进制单位显示。 */
export function fileSize(value: number | string) {
  const size = Number(value)
  if (size < 1024) return size + ' B'
  if (size < 1024 ** 2) return Number((size / 1024).toFixed(1)) + ' KiB'
  if (size < 1024 ** 3) return Number((size / 1024 ** 2).toFixed(2)) + ' MiB'
  return Number((size / 1024 ** 3).toFixed(2)) + ' GiB'
}
