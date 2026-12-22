import { request, RequestMethod, type TablePage } from '@whim/plugin-sdk'
import type { Action, Change, Draft, Release, ReleaseQuery } from './types'

export function getReleasePage(params: ReleaseQuery) {
  return request<TablePage<Release>>('/release/page', RequestMethod.GET, { params })
}

export function saveDraft(model: Draft, current?: Change) {
  const { file, versionName, releaseNotes, minimumVersionCode, platform, versionCode } = model
  const details = { versionName: versionName.trim(), releaseNotes: releaseNotes.trim(), minimumVersionCode }
  if (current) {
    const data = { ...details, id: current.id, revision: current.revision }
    return request('/release/update', RequestMethod.POST, { data, file })
  }
  const data = { ...details, platform, versionCode }
  return request('/release/add', RequestMethod.POST, { data, file })
}

export function changeRelease(action: Action, { id, revision }: Change) {
  return request('/release/' + action, RequestMethod.POST, { data: { id, revision } })
}
