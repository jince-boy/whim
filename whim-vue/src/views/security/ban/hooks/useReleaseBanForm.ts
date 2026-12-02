import { ref, useTemplateRef } from 'vue'
import type { FormInst } from 'naive-ui'
export function useReleaseBanForm(id: string | number) {
  const formRef = useTemplateRef<FormInst>('formRef')
  const formModel = ref({ id, releaseReason: '' })
  return { formModel, formRef }
}
