import { ref } from 'vue'
import type { FormInst, FormRules } from 'naive-ui'
import type { NoteDraft } from './types'

/** 只编辑业务字段，主键和版本保留在打开弹窗时的原始行。 */
export function useNoteForm(note?: NoteDraft) {
  const formRef = ref<FormInst | null>(null)
  const formModel = ref<NoteDraft>({ title: note?.title ?? '', value: note?.value ?? '' })
  const rules: FormRules = {
    title: { required: true, whitespace: true, message: '请输入标题', trigger: 'blur' },
    value: { required: true, whitespace: true, message: '请输入内容', trigger: 'blur' },
  }
  return { formRef, formModel, rules }
}
