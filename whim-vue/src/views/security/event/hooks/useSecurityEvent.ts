import { computed, h, onActivated, onDeactivated, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { NTag, type DataTableColumns } from 'naive-ui'
import { TableAction, useDataTable } from '@/components/dataTable'
import { useFormDialog } from '@/components/formDialog'
import { useUserStore } from '@/stores/modules/user'
import { actionLabels, ruleDefinitions } from '../../policy/hooks/types'
import { clearSecurityEventHistory, getEventPage } from './api'
import { restrictionLabels, type SecurityEvent, type SecurityEventFilters } from './types'

export function useSecurityEvent() {
  const route = useRoute()
  const router = useRouter()
  const user = useUserStore()
  const { openConfirmDialog } = useFormDialog()
  const canClean = computed(() => user.hasPermission('system:securityEvent:clean'))
  const canView = computed(() => user.hasPermission('system:securityEvent:page'))
  const canViewBans = computed(() => user.hasPermission('system:securityBan:page'))
  const selected = ref<SecurityEvent>()
  const showDetail = ref(false)
  const pageActive = ref(true)
  const elapsedSeconds = ref(0)
  let receivedAt = 0

  function remaining(row: SecurityEvent) {
    return Math.max(0, (row.remainingSeconds ?? 0) - elapsedSeconds.value)
  }

  function restrictionLabel(row: SecurityEvent) {
    if (row.restrictionStatus !== 'ACTIVE') return restrictionLabels[row.restrictionStatus]
    const seconds = remaining(row)
    if (!seconds) return restrictionLabels.ENDED
    const hours = Math.floor(seconds / 3600)
    const minutes = Math.floor((seconds % 3600) / 60)
    const duration = (hours ? `${hours}小时` : '') + (minutes ? `${minutes}分` : '') + `${seconds % 60}秒`
    return `风控中 · 剩余 ${duration}`
  }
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
      title: '本次风控状态',
      key: 'restrictionStatus',
      render: (row) => h(NTag, {
        size: 'small',
        bordered: false,
        type: row.restrictionStatus === 'ACTIVE' && remaining(row) > 0 ? 'warning' : 'default',
      }, () => restrictionLabel(row)),
    },
    {
      title: '到期 / 解封时间',
      key: 'restrictionExpiresAt',
      render: (row) => row.releasedAt ?? row.restrictionExpiresAt ?? '—',
    },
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
    scrollX: 1480,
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

  watch(table.data, (rows) => {
    receivedAt = Date.now()
    elapsedSeconds.value = 0
    if (showDetail.value) {
      selected.value = rows.find(row => row.id === selected.value?.id)
      if (!selected.value) showDetail.value = false
    }
  }, { flush: 'sync' })

  // 倒计时从服务端剩余秒数起算。页面有生效中的处置时定期复核，以反映提前解封或策略变更。
  watch(() => pageActive.value && canView.value && table.data.value.some(row => row.restrictionStatus === 'ACTIVE'),
    (running, _, onCleanup) => {
      if (!running) return
      let lastRefresh = receivedAt
      const timer = window.setInterval(() => {
        if (document.hidden) return
        const now = Date.now()
        elapsedSeconds.value = Math.max(0, Math.floor((now - receivedAt) / 1000))
        if (now - Math.max(lastRefresh, receivedAt) >= 15000 && !table.loading.value) {
          lastRefresh = now
          void table.reload()
        }
      }, 1000)
      onCleanup(() => window.clearInterval(timer))
    })
  onDeactivated(() => { pageActive.value = false })
  onActivated(() => {
    if (!pageActive.value && canView.value && !table.loading.value) void table.reload()
    pageActive.value = true
  })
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
  function confirmClearHistory() {
    openConfirmDialog({
      title: '清空安全事件历史',
      content: '确定清空统计窗口和风控均已结束的事件吗？仅记录的事件会在窗口结束后清理。操作包含当前筛选范围以外的记录。',
      modalProps: { type: 'warning', positiveText: '清空', positiveButtonProps: { type: 'error' } },
      onSubmit: clearSecurityEventHistory,
      onSuccess: table.reload,
    })
  }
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
    canClean,
    confirmClearHistory,
    submittedQuery: table.submittedQuery,
    selected,
    showDetail,
    restrictionLabel,
    openBan,
  }
}
