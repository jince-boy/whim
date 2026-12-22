import type { FormRules } from 'naive-ui'
import type { Draft } from './types'
import { platformFiles } from './types'

export function getDraftRules(draft: Draft, editing: boolean): FormRules {
  return {
    platform: { required: true, message: '请选择平台' },
    versionName: { required: true, whitespace: true, message: '请输入版本名称', trigger: 'blur' },
    versionCode: { type: 'integer', required: true, min: 1, max: 2147483647, message: '请输入正整数版本码' },
    minimumVersionCode: {
      required: true,
      validator: () => draft.minimumVersionCode !== null && draft.minimumVersionCode >= 0 &&
        draft.minimumVersionCode <= (draft.versionCode ?? 0) || new Error('最低支持版本码须在 0 和当前版本码之间'),
    },
    releaseNotes: { required: true, whitespace: true, message: '请输入更新说明', trigger: 'blur' },
    file: {
      required: !editing,
      validator: () => {
        if (!draft.file) return editing || new Error('请上传安装文件')
        if (!draft.file.size || draft.file.size > 20 * 1024 * 1024) return new Error('请选择非空且不超过 20 MiB 的文件')
        return platformFiles[draft.platform].accept.split(',').some(ext => draft.file!.name.toLowerCase().endsWith(ext))
          || new Error('扩展名与所选平台不匹配')
      },
    },
  }
}
