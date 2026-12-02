import { computed, ref, useTemplateRef } from 'vue'
import type { FormInst } from 'naive-ui'
import {
  actionLabels,
  ruleDefinitions,
  usesDuration,
  type SecurityPolicy,
  type SecurityPolicyUpdate,
} from './types'

export function useSecurityPolicyForm(props: { initialModel: SecurityPolicy }) {
  const formRef = useTemplateRef<FormInst>('formRef')
  const { ruleCode, ruleName, ...editable } = props.initialModel
  const formModel = ref<SecurityPolicyUpdate>({ ...editable })
  const definition = ruleDefinitions[ruleCode]
  const actionOptions = definition.actions.map((value) => ({ label: actionLabels[value], value }))
  const thresholdHint = ruleCode.endsWith('_RATE') ? '超过时触发' : '达到时触发'
  const timed = computed(() => usesDuration(formModel.value.actionType))
  return { formRef, formModel, definition, ruleName, actionOptions, thresholdHint, timed }
}
