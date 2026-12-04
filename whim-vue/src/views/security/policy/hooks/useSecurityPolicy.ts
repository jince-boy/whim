import { computed, h } from 'vue'
import { type DataTableColumns, NTag } from 'naive-ui'
import { useUserStore } from '@/stores/modules/user'
import { useDictStore } from '@/stores/modules/dict'
import { useFormDialog } from '@/components/formDialog'
import { TableAction, useDataTable } from '@/components/dataTable'
import PolicyForm from '../form.vue'
import { getPolicies, updatePolicy } from './api'
import { ruleDefinitions, usesDuration, type SecurityPolicy } from './types'

export function useSecurityPolicy() {
  const user = useUserStore()
  const dictionary = useDictStore()
  const canView = computed(() => user.hasPermission('system:securityPolicy:page'))
  const { openFormDialog } = useFormDialog()
  const columns = computed<DataTableColumns<SecurityPolicy>>(() => {
    const result: DataTableColumns<SecurityPolicy> = [
      { title: '策略名称', key: 'ruleName' },
      {
        title: '触发条件',
        key: 'triggerCount',
        render: (row) =>
          `${row.windowMinutes} 分钟内${row.ruleCode.endsWith('_RATE') ? '超过' : '达到'} ${row.triggerCount} ${ruleDefinitions[row.ruleCode].unit}`,
      },
      {
        title: '处置方式',
        key: 'actionType',
        render: (row) => {
          const action = dictionary.getDictData('sys_security_action', row.actionType)
          const quota = row.actionType === 'LIMIT' ? ` · ${row.ratePerMinute} 次/分钟` : ''
          const duration = usesDuration(row.actionType) ? ` · ${row.durationMinutes} 分钟` : ''
          return action.label + quota + duration
        },
      },
      {
        title: '管理员通知',
        key: 'notifyAdmin',
        render: (row) => dictionary.getDictData('sys_common_status', row.notifyAdmin ? 0 : 1).label,
      },
      {
        title: '状态',
        key: 'enabled',
        render: (row) => {
          const status = dictionary.getDictData('sys_common_status', row.enabled ? 0 : 1)
          return h(NTag, { type: status.listClass, bordered: false }, () => status.label)
        },
      },
    ]
    if (user.hasPermission('system:securityPolicy:update'))
      result.push({
        title: '操作',
        key: 'action',
        width: 60,
        render: (row) =>
          h(TableAction, {
            label: '编辑策略',
            icon: 'pencil',
            type: 'warning',
            onClick: () => edit(row),
          }),
      })
    return result
  })
  const [registerTable, table] = useDataTable<SecurityPolicy>(() => ({
    title: '防护策略',
    columns,
    request: getPolicies,
    rowKey: (row) => row.id,
    scrollX: 830,
  }))
  function edit({ ruleName, ruleCode, ...initialModel }: SecurityPolicy) {
    openFormDialog({
      title: '编辑策略 · ' + ruleName,
      formComponent: PolicyForm,
      width: 570,
      formProps: { ruleCode, initialModel },
      onSubmit: (model) =>
        updatePolicy({
          ...model,
          durationMinutes: model.durationMinutes ?? initialModel.durationMinutes,
          ratePerMinute: model.ratePerMinute ?? initialModel.ratePerMinute,
        }),
      onSuccess: table.reload,
    })
  }
  return { registerTable, canView }
}
