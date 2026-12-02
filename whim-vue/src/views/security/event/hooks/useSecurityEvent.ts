import { computed, h, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import type { DataTableColumns } from 'naive-ui'
import { TableAction, useDataTable } from '@/components/dataTable'
import { useUserStore } from '@/stores/modules/user'
import { actionLabels, ruleDefinitions } from '../../policy/hooks/types'
import { getEventPage } from './api'
import type { SecurityEvent, SecurityEventFilters } from './types'

export function useSecurityEvent() {
  const route = useRoute()
  const router = useRouter()
  const user = useUserStore()
  const canView = computed(() => user.hasPermission('system:securityEvent:page'))
  const canViewBans = computed(() => user.hasPermission('system:securityBan:page'))
  const selected = ref<SecurityEvent>()
  const showDetail = ref(false)
  const ruleOptions = Object.entries(ruleDefinitions).map(([value, item]) => ({
    label: item.label,
    value,
  }))
  const columns: DataTableColumns<SecurityEvent> = [
    { title: '命中策略', key: 'ruleName' },
    { title: '首次来源 IP', key: 'ipAddress' },
    { title: '首次涉及账号', key: 'username', render: (row) => row.username || '—' },
    { title: '命中次数', key: 'hitCount' },
    { title: '最近触发', key: 'lastTime' },
    { title: '处置方式', key: 'actionType', render: (row) => actionLabels[row.actionType] },
    {
      title: '操作',
      key: 'action',
      width: 60,
      render: (row) =>
        h(TableAction, {
          label: '事件详情',
          icon: 'eye',
          type: 'info',
          onClick: () => {
            selected.value = row
            showDetail.value = true
          },
        }),
    },
  ]
  const [registerTable, table] = useDataTable<SecurityEvent, SecurityEventFilters>(() => ({
    title: '安全事件',
    columns,
    rowKey: (row) => row.id,
    scrollX: 980,
    immediate: canView.value,
    request: getEventPage,
    search: {
      defaultValues: { id: '', ipAddress: '', ruleCode: null },
      fields: [
        { key: 'ipAddress', label: '首次来源 IP' },
        {
          key: 'ruleCode',
          label: '命中策略',
          format: (row) => (row.ruleCode ? ruleDefinitions[row.ruleCode].label : ''),
        },
        { key: 'id', label: '事件编号' },
      ],
    },
  }))
  watch(
    () => [route.path, route.query.id] as const,
    ([path, id]) => {
      if (path === '/security/event' && canView.value && (id || table.submittedQuery.value.id)) {
        table.setSearchValues({
          id: typeof id === 'string' ? id : '',
          ipAddress: '',
          ruleCode: null,
        })
        void table.search()
      }
    },
    { immediate: true },
  )
  function openBan() {
    if (!selected.value || !canViewBans.value) return
    showDetail.value = false
    void router.push({ path: '/security/ban', query: { eventId: selected.value.id } })
  }
  return {
    form: table.searchModel,
    registerTable,
    ruleOptions,
    canView,
    canViewBans,
    selected,
    showDetail,
    openBan,
  }
}
