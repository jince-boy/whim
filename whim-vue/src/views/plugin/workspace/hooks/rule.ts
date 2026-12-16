import type { FormRules } from 'naive-ui'
import type { Field, PluginAction } from './types'

/** 只使用宿主支持的字段与文件约束，提交时服务端会再次校验。 */
export function getCollectionRules(action: PluginAction, fields: [string, Field][], extensions: string[]): FormRules {
  const rules: FormRules = {}
  for (const [key, field] of fields) {
    rules['values.' + key] = field.type === 'integer'
      ? { type: 'integer', required: field.required, min: field.min, max: field.max,
        message: '请填写有效的' + field.title, trigger: ['blur', 'change'] }
      : { type: 'string', required: field.required, whitespace: true, max: field.maxLength,
        message: '请填写' + field.title, trigger: 'blur' }
  }
  if (action.acceptFile) {
    rules.file = {
      required: !action.optionalFile,
      validator: (_, file: File | null) => {
        if (!file && action.optionalFile) return true
        if (!file?.size || file.size > 20 * 1024 * 1024) return new Error('请选择不超过 20 MiB 的非空文件')
        if (extensions.length && !extensions.some(ext => file.name.toLowerCase().endsWith(ext))) {
          return new Error('文件后缀与当前分组不符')
        }
        return true
      },
    }
  }
  return rules
}
