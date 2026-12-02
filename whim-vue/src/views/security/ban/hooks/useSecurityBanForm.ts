import { ref, useTemplateRef } from 'vue'
import type { FormInst } from 'naive-ui'
import type { SecurityBanCreate } from './types'
export function useSecurityBanForm() {
  const formRef = useTemplateRef<FormInst>('formRef')
  const formModel = ref<SecurityBanCreate>({
    address: '',
    entryScope: 'LOGIN',
    durationMinutes: 30,
    reason: '',
  })
  return { formRef, formModel }
}
