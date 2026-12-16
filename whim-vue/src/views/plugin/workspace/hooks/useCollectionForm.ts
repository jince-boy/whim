import { ref, useTemplateRef } from 'vue'
import type { FormInst } from 'naive-ui'
import { getCollectionRules } from './rule'
import type { CollectionDraft, CollectionFormProps } from './types'

/** 表单只接收宿主提供的字段规则，主键、修订号和分组不可编辑。 */
export function useCollectionForm(props: CollectionFormProps) {
  const formRef = useTemplateRef<FormInst>('formRef')
  const fields = Object.entries(props.action.fields).filter(([key]) =>
    !['id', 'revision', props.groupBy].includes(key))
  const extensions = props.action.fields[props.groupBy]?.extensions?.[props.group] ?? []
  const formModel = ref<CollectionDraft>({
    values: Object.fromEntries(fields.map(([key, field]) => [
      key, props.row?.[key] ?? field.initial ?? (field.type === 'text' ? '' : null),
    ])),
    file: null,
  })
  const rules = getCollectionRules(props.action, fields, extensions)

  function selectFile(event: Event) {
    const input = event.target as HTMLInputElement
    formModel.value.file = input.files?.[0] ?? null
    input.value = ''
    formRef.value?.restoreValidation()
  }

  return { formRef, fields, extensions, formModel, rules, selectFile }
}
