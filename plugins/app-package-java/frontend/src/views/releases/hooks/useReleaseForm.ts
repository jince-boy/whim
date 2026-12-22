import { computed, ref, useTemplateRef } from 'vue'
import type { FormInst, UploadFileInfo } from 'naive-ui'
import type { Draft, Release } from './types'
import { platformFiles } from './types'
import { getDraftRules } from './rule'

export function useReleaseForm(current?: Release) {
  const formRef = useTemplateRef<FormInst>('formRef')
  const formModel = ref<Draft>({
    platform: current?.platform ?? 'ANDROID',
    versionCode: current?.versionCode ?? null,
    versionName: current?.versionName ?? '',
    minimumVersionCode: current?.minimumVersionCode ?? 0,
    releaseNotes: current?.releaseNotes ?? '',
  })
  const rules = getDraftRules(formModel.value, !!current)
  const accept = computed(() => platformFiles[formModel.value.platform].accept)
  const files = ref<UploadFileInfo[]>([])
  function selectFiles(list: UploadFileInfo[]) {
    files.value = list.slice(-1)
    formModel.value.file = files.value[0]?.file ?? undefined
  }
  return { formRef, formModel, rules, accept, files, selectFiles }
}
