import { computed, ref, useTemplateRef } from 'vue'
import type { FormInst } from 'naive-ui'
import { useDictStore } from '@/stores/modules/dict'
import {
  ruleDefinitions,
  usesDuration,
  type SecurityRule,
  type SecurityPolicyUpdate,
} from './types'

export function useSecurityPolicyForm(ruleCode: SecurityRule, initialModel: SecurityPolicyUpdate) {
  const dictionary = useDictStore()
  const formRef = useTemplateRef<FormInst>('formRef')
  const formModel = ref({ ...initialModel })
  const definition = ruleDefinitions[ruleCode]
  const actionOptions = computed(() =>
    dictionary
      .getDictOptions('sys_security_action')
      .filter((item) => definition.actions.some((code) => code === item.value)),
  )
  const statusOptions = computed(() =>
    dictionary
      .getDictOptions('sys_common_status')
      .filter((item) => item.value === '0' || item.value === '1'),
  )
  const thresholdHint = ruleCode.endsWith('_RATE') ? '超过时触发' : '达到时触发'
  const timed = computed(() => usesDuration(formModel.value.actionType))
  return { formRef, formModel, definition, actionOptions, statusOptions, thresholdHint, timed }
}
