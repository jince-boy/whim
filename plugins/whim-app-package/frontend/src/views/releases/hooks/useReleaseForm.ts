import { computed, reactive, useTemplateRef, watch } from 'vue'
import { useMessage, type FormInst, type UploadFileInfo } from 'naive-ui'
import { usePluginContext } from '@whim/plugin-sdk'
import { fileSize, platforms, type Draft, type Release } from './types'
import { draftRules } from './rule'

/** 每次打开模态框创建独立草稿，未提供替换文件时明确保留已有附件。 */
export function useReleaseForm(initial?: Release, platform?: string, channel?: string) {
  const message = useMessage()
  const context = usePluginContext()
  const uploadLimit = computed(() => context.value.uploadLimit)
  const uploadHint = computed(() => {
    if (uploadLimit.value === undefined) return '文件大小遵循宿主设置'
    if (uploadLimit.value === 0) return '宿主已关闭文件上传，请使用外部地址'
    return '单个文件 ≤ ' + fileSize(uploadLimit.value)
  })
  const formRef = useTemplateRef<FormInst>('formRef')
  const formModel = reactive<Draft>({
    platform: initial?.platform ?? platform ?? 'ANDROID',
    channel: initial?.channel ?? channel ?? 'stable',
    versionCode: initial?.versionCode ?? null,
    versionName: initial?.versionName ?? '',
    minimumVersionCode: initial?.minimumVersionCode ?? 0,
    releaseNotes: initial?.releaseNotes ?? '',
    rollout: initial?.rollout ?? 100,
    source: initial?.externalUrl ? 'external' : 'local',
    externalUrl: initial?.externalUrl ?? '',
  })
  const rules = draftRules(formModel, !!initial?.fileName)
  const accept = computed(() => platforms.find(item => item.value === formModel.platform)?.accept)
  watch(() => [formModel.platform, formModel.source], () => {
    formModel.file = undefined
    formRef.value?.restoreValidation()
  })

  /** 交由宿主随保存请求上传，选择文件时不写入后台。 */
  function selectFile({ file }: { file: UploadFileInfo }) {
    const selected = file.file
    if (!selected?.size) {
      message.warning('安装文件不能为空')
    } else if (uploadLimit.value !== undefined && selected.size > uploadLimit.value) {
      message.warning(uploadLimit.value === 0 ? uploadHint.value : '文件超过宿主上传上限 ' + fileSize(uploadLimit.value) + '，可改用外部地址')
    } else if (!accept.value?.split(',').some(ext => selected.name.toLowerCase().endsWith(ext))) {
      message.warning('安装文件格式与平台不匹配')
    } else {
      formModel.file = selected
      formRef.value?.restoreValidation()
    }
    return false
  }
  return { formRef, formModel, rules, accept, selectFile, uploadHint, uploadLimit }
}
