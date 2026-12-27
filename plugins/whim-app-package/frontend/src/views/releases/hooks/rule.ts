import type { FormRules } from 'naive-ui'
import type { Application, Draft } from './types'

/** 应用名称允许重复，客户端标识须在整个目录内唯一。 */
export function applicationRules(applications: Application[]): FormRules {
  return {
    name: { required: true, whitespace: true, message: '请填写应用名称', trigger: ['input', 'blur'] },
    appCode: {
      required: true,
      trigger: ['input', 'blur'],
      validator: (_, value: string) => {
        const code = value.trim()
        if (!code) return new Error('请填写或自动生成应用标识')
        if (!/^[a-z][a-z0-9_-]{0,31}$/.test(code)) return new Error('请以小写字母开头，仅使用小写字母、数字、短横线或下划线')
        const existing = applications.find(item => item.appCode === code)
        return existing ? new Error('标识已被「' + existing.name + '」使用，请更换') : true
      },
    },
  }
}

/** 关联校验版本阈值及本地文件与外部地址的互斥关系。 */
export function draftRules(model: Draft, retainedFile: boolean): FormRules {
  return {
    versionName: { required: true, whitespace: true, message: '请填写版本名称' },
    versionCode: { required: true, type: 'integer', min: 1, max: 2147483647, message: '请输入正整数版本码' },
    minimumVersionCode: {
      required: true,
      validator: () => Number.isInteger(model.minimumVersionCode) && model.minimumVersionCode! >= 0 &&
        model.minimumVersionCode! <= (model.versionCode ?? 0) || new Error('请输入 0 至当前版本码之间的整数'),
    },
    releaseNotes: { required: true, whitespace: true, message: '请填写更新说明' },
    rollout: { required: true, type: 'integer', min: 1, max: 100, message: '请输入 1 至 100 的整数' },
    externalUrl: {
      required: true,
      validator: () => {
        const url = URL.parse(model.externalUrl.trim())
        return !!url && url.protocol === 'https:' && !url.username && !url.password && url.port !== '0'
          || new Error('请输入不含账号密码的 HTTPS 下载地址')
      },
    },
    file: { validator: () => !!model.file || retainedFile || new Error('请选择安装文件') },
  }
}
