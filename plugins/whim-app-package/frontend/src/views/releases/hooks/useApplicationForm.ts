import { reactive, useTemplateRef } from 'vue'
import type { FormInst, FormItemInst } from 'naive-ui'
import type { Application } from './types'
import { applicationRules } from './rule'

/** 每次打开应用弹窗单独创建草稿，取消时保留目录中原有的名称。 */
export function useApplicationForm(applications: Application[], initial?: Application) {
  const formRef = useTemplateRef<FormInst>('formRef')
  const codeItem = useTemplateRef<FormItemInst>('codeItem')
  const formModel = reactive({ name: initial?.name ?? '', appCode: initial?.appCode ?? '' })
  const rules = applicationRules(applications)

  /** 优先采用名称中的英文和数字，纯中文名称或重复标识使用带随机后缀的短标识。 */
  function generateCode() {
    const slug = formModel.name.trim().toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '')
    const base = /^[a-z]/.test(slug) ? slug : slug ? 'app-' + slug : 'app'
    let code = base.slice(0, 32).replace(/-$/, '')
    if (!slug || applications.some(item => item.appCode === code)) {
      const suffix = crypto.getRandomValues(new Uint32Array(1))[0]!.toString(16).padStart(8, '0')
      code = base.slice(0, 23).replace(/-$/, '') + '-' + suffix
    }
    formModel.appCode = code
    codeItem.value?.restoreValidation()
  }

  return { formRef, formModel, rules, generateCode }
}
