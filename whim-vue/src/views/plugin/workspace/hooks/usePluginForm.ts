import { computed, reactive, useTemplateRef } from 'vue'
import type { FormInst, FormItemRule } from 'naive-ui'
import type { Choice, Draft, Field, FormProps } from './types'

export function visible(field: Field, draft: Draft) {
  return !field.when || draft[field.when.field] === field.when.equals
}

export function usePluginForm(props: FormProps) {
  const formRef = useTemplateRef<FormInst>('formRef')
  const formModel = reactive<Draft>({})
  function allowed(option: Choice) {
    return (
      (!option.grant || props.grants.includes(option.grant)) &&
      (!option.requiresRow || !!props.row?.[option.requiresRow])
    )
  }
  for (const field of props.fields) {
    const options = field.options?.filter(allowed) || []
    const existingChoice = options.find((option) => option.requiresRow)
    formModel[field.key] = existingChoice?.value ?? props.row?.[field.key] ?? field.initial ?? null
  }
  const fields = computed(() => props.fields.filter((field) => visible(field, formModel)))
  function rule(field: Field): FormItemRule {
    return {
      trigger: ['blur', 'change'],
      validator: () => {
        const value = formModel[field.key]
        if (value == null || (typeof value === 'string' && !value.trim()))
          return field.required ? new Error('请填写或选择' + field.label) : true
        if (
          field.kind === 'integer' &&
          (!Number.isInteger(value) || Number(value) < (field.min ?? -Infinity))
        )
          return new Error(field.label + '超出范围')
        if (field.kind === 'url') {
          try {
            const url = new URL(String(value))
            if (['http:', 'https:'].includes(url.protocol) && !url.username && !url.password)
              return true
          } catch {
            /* 输入中的地址可能不完整。 */
          }
          return new Error('请输入有效的 HTTP 或 HTTPS 地址')
        }
        return true
      },
    }
  }
  function textValue(key: string) {
    const value = formModel[key]
    return typeof value === 'string' ? value : null
  }
  function numberValue(key: string) {
    const value = formModel[key]
    return typeof value === 'number' ? value : null
  }
  return { formRef, formModel, fields, allowed, rule, textValue, numberValue }
}
