import type { TypedPluginContext } from '@whim/plugin-sdk'
import type { Draft, Platform, Release, ReleaseOperations } from './types'

/** 只提交当前分发方式需要的字段，文件走 SDK 的 multipart 通道。 */
export function getReleaseApi(plugin: TypedPluginContext<ReleaseOperations>) {
  return {
    getPage: (query: ReleaseOperations['page']['input'], signal: AbortSignal) =>
      plugin.invoke('page', query, { signal }),

    saveDraft({ draft, platform, row }: { draft: Draft; platform: Platform; row?: Release }) {
      if (!draft.versionCode || !draft.minimumVersionCode) throw new Error('请填写版本码')
      const input = {
        platform: platform.code,
        versionName: draft.versionName.trim(),
        versionCode: draft.versionCode,
        minimumVersionCode: draft.minimumVersionCode,
        releaseNotes: draft.releaseNotes.trim(),
        delivery: draft.delivery,
        downloadUrl: draft.delivery === 'LINK' ? draft.downloadUrl.trim() : undefined,
      }
      const options = draft.delivery === 'FILE' && draft.file ? { file: draft.file } : undefined
      return row
        ? plugin.invoke('update', { ...input, id: row.id, revision: row.revision }, options)
        : plugin.invoke('add', input, options)
    },

    changeRelease(action: 'publish' | 'withdraw' | 'delete', { id, revision }: Release) {
      return plugin.invoke(action, { id, revision })
    },
  }
}
