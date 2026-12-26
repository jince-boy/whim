import { computed, ref, useTemplateRef } from 'vue'
import type { FormInst } from 'naive-ui'
import { useDictStore } from '@/stores/modules/dict'
import type { SecurityBanCreate, SecurityBanRelease } from './types'

export function useSecurityBanForm() {
  const dictionary = useDictStore()
  const durationOptions = computed(() =>
    dictionary
      .getDictOptions('sys_security_ban_duration')
      .filter((item) => item.value === 'true' || item.value === 'false'),
  )
  const formRef = useTemplateRef<FormInst>('formRef')
  const formModel = ref<SecurityBanCreate>({
    address: '',
    permanent: false,
    durationMinutes: 30,
    reason: '',
  })
  return { formRef, formModel, durationOptions }
}

export function useReleaseBanForm(id: SecurityBanRelease['id']) {
  const formRef = useTemplateRef<FormInst>('formRef')
  const formModel = ref<SecurityBanRelease>({ id, releaseReason: '' })
  return { formModel, formRef }
}
