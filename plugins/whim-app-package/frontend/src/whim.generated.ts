// 由 Whim CLI 自动生成，请修改 Java 控制器或 plugin.project.json 后运行 sync。
import { request, RequestMethod, type PluginRequestOptions } from '@whim/plugin-sdk'

export const api = {
  page<T = { data: Array<ReleaseVO>; currentPage: number; pages: number; size: number; total: number | string }>(options: Pick<PluginRequestOptions, 'signal'> & { params: ReleasePageDTO }) {
    return request<T>('/release/page', RequestMethod.GET, options)
  },
  applications<T = Array<ApplicationVO>>(options: Pick<PluginRequestOptions, 'signal'> = {}) {
    return request<T>('/application/list', RequestMethod.GET, options)
  },
  addApp<T = void>(options: Pick<PluginRequestOptions, 'signal'> & { data: ApplicationAddDTO }) {
    return request<T>('/application/add', RequestMethod.POST, options)
  },
  updateApp<T = void>(options: Pick<PluginRequestOptions, 'signal'> & { data: ApplicationUpdateDTO }) {
    return request<T>('/application/update', RequestMethod.POST, options)
  },
  add<T = number | string>(options: Pick<PluginRequestOptions, 'signal' | 'file'> & { data: ReleaseAddDTO }) {
    return request<T>('/release/add', RequestMethod.POST, options)
  },
  update<T = void>(options: Pick<PluginRequestOptions, 'signal' | 'file'> & { data: ReleaseUpdateDTO }) {
    return request<T>('/release/update', RequestMethod.POST, options)
  },
  publish<T = void>(options: Pick<PluginRequestOptions, 'signal'> & { data: ReleaseChangeDTO }) {
    return request<T>('/release/publish', RequestMethod.POST, options)
  },
  withdraw<T = void>(options: Pick<PluginRequestOptions, 'signal'> & { data: ReleaseChangeDTO }) {
    return request<T>('/release/withdraw', RequestMethod.POST, options)
  },
  delete<T = void>(options: Pick<PluginRequestOptions, 'signal'> & { data: ReleaseChangeDTO }) {
    return request<T>('/release/delete', RequestMethod.POST, options)
  },
  expand<T = void>(options: Pick<PluginRequestOptions, 'signal'> & { data: RolloutDTO }) {
    return request<T>('/release/expand', RequestMethod.POST, options)
  },
}

export interface ReleasePageDTO {
  appCode: string
  platform?: string
  channel?: string
  status?: string
  versionName?: string
}

export interface ReleaseVO {
  id?: number | string
  appCode?: string
  platform?: string
  channel?: string
  versionName?: string
  versionCode?: number
  minimumVersionCode?: number
  releaseNotes?: string
  publishedAt?: string
  fileName?: string
  fileSize?: number | string
  externalUrl?: string
  status?: string
  revision?: number
  rollout?: number
  downloadCount?: number | string
  createTime?: string
}

export interface ApplicationVO {
  id?: number | string
  appCode?: string
  name?: string
  revision?: number
}

export interface ApplicationAddDTO {
  appCode: string
  name: string
}

export interface ApplicationUpdateDTO {
  id: number | string
  revision: number
  name: string
}

export interface ReleaseAttachmentDTO {
  fileKey: string
  fileName: string
  fileSize: number | string
}

export interface ReleaseDetailsDTO {
  versionName: string
  minimumVersionCode: number
  releaseNotes: string
  rollout: number
  externalUrl?: string
  attachment?: ReleaseAttachmentDTO
}

export interface ReleaseAddDTO extends ReleaseDetailsDTO {
  appCode: string
  platform: string
  channel: string
  versionCode: number
}

export interface ReleaseUpdateDTO extends ReleaseDetailsDTO {
  id: number | string
  revision: number
}

export interface ReleaseChangeDTO {
  id: number | string
  revision: number
}

export interface RolloutDTO extends ReleaseChangeDTO {
  rollout: number
}

