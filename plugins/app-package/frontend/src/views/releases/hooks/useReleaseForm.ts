import { computed, ref } from 'vue'
import type { FormInst, FormRules } from 'naive-ui'
import type { Draft, Platform, Release } from './types'

/** 编辑期间锁定平台与版本码，分发方式切换不提交隐藏字段。 */
export function useReleaseForm(platform: Platform, allowFiles: boolean, row?: Release) {
  const formRef = ref<FormInst | null>(null)
  const formModel = ref<Draft>({
    versionName: row?.versionName ?? '',
    versionCode: row?.versionCode ?? null,
    minimumVersionCode: row?.minimumVersionCode ?? 1,
    releaseNotes: row?.releaseNotes ?? '',
    delivery: row?.fileName ? 'KEEP' : 'LINK',
    downloadUrl: row?.downloadUrl ?? '',
    file: null,
  })
  const methods = [
    { label: '外部链接', value: 'LINK' },
    ...(allowFiles ? [{ label: '上传文件', value: 'FILE' }] : []),
    ...(row?.fileName ? [{ label: '保留现有文件', value: 'KEEP' }] : []),
  ]
  const forced = computed(() => (formModel.value.minimumVersionCode ?? 0) > 1)
  const rules: FormRules = {
    versionName: { required: true, whitespace: true, message: '请填写版本名称', trigger: 'blur' },
    versionCode: { required: true, type: 'integer', min: 1, message: '请填写正整数版本码' },
    minimumVersionCode: {
      required: true, type: 'integer',
      validator: (_, value: number) => Number.isInteger(value) && value > 0 && value <= (formModel.value.versionCode ?? 0)
        || new Error('请填写不高于版本码的正整数'),
    },
    releaseNotes: { required: true, whitespace: true, message: '请填写更新说明', trigger: 'blur' },
    downloadUrl: {
      required: true,
      validator: (_, value: string) => {
        try {
          const url = new URL(value.trim())
          if (/^https?:$/.test(url.protocol) && !url.username && !url.password && !/[\\\s]/.test(value.trim())) return true
        } catch {
          return new Error('请填写完整的 HTTP 或 HTTPS 地址')
        }
        return new Error('链接须使用 HTTP 或 HTTPS 且不能包含账号信息')
      },
    },
    file: {
      required: true,
      validator: (_, value: File | null) => {
        if (!value?.size || value.size > 200 * 1024 * 1024) return new Error('请选择不超过 200 MiB 的非空文件')
        if (!platform.accept.split(',').some(ext => value.name.toLowerCase().endsWith(ext))) {
          return new Error('文件后缀与当前平台不符')
        }
        return true
      },
    },
  }

  /** 文件只在确认保存时上传，取消弹窗不会留下附件。 */
  function selectFile(event: Event) {
    const element = event.target as HTMLInputElement
    formModel.value.file = element.files?.[0] ?? null
    element.value = ''
    formRef.value?.restoreValidation()
  }

  return { formRef, formModel, methods, rules, forced, selectFile }
}
