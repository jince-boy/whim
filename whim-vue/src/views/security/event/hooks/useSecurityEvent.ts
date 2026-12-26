import { computed, h, onActivated, onDeactivated, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { NText, type DataTableColumns } from 'naive-ui'
import { TableAction, useDataTable } from '@/components/dataTable'
import { useFormDialog } from '@/components/formDialog'
import { useUserStore } from '@/stores/modules/user'
import { useDictStore } from '@/stores/modules/dict'
import { renderDictionaryTag } from '@/utils/dictionary'
import { clearSecurityEventHistory, getEventPage, getEventRuleOptions } from './api'
import { ruleDefinitions, type SecurityRule } from '../../policy/hooks/types'
import type { EventDetail, EventDisposition, SecurityEvent, SecurityEventFilters } from './types'

/** 时长以服务端记录的秒数为准，避免用最近命中时间倒推处置起点。 */
function formatDuration(seconds: number) {
  const hours = Math.floor(seconds / 3600)
  const minutes = Math.floor((seconds % 3600) / 60)
  const rest = seconds % 60
  return (
    [hours && `${hours} 小时`, minutes && `${minutes} 分钟`, rest && `${rest} 秒`]
      .filter(Boolean)
      .join(' ') || '不足 1 秒'
  )
}

export function useSecurityEvent() {
  const route = useRoute()
  const router = useRouter()
  const user = useUserStore()
  const dictionary = useDictStore()
  const { openConfirmDialog } = useFormDialog()
  const canClean = computed(() => user.hasPermission('system:securityEvent:clean'))
  const canView = computed(() => user.hasPermission('system:securityEvent:page'))
  const canViewBans = computed(() => user.hasPermission('system:securityBan:page'))
  const selected = ref<SecurityEvent>()
  const showDetail = ref(false)
  const pageActive = ref(true)
  const elapsedSeconds = ref(0)
  const ruleOptions = ref<{ label: string; value: string }[]>([])
  const loadingRules = ref(false)
  let receivedAt = 0

  async function loadRuleOptions(open: boolean) {
    if (!open || !canView.value || loadingRules.value || ruleOptions.value.length) return
    loadingRules.value = true
    try {
      const response = await getEventRuleOptions()
      ruleOptions.value = response.data.map((rule) => ({
        label: rule.ruleName,
        value: rule.ruleCode,
      }))
    } catch {
      // 请求层已提示错误，下次打开筛选框时重新获取。
    } finally {
      loadingRules.value = false
    }
  }

  function restrictionDisplay(row: SecurityEvent): EventDetail['status'] {
    const status = dictionary.getDictData('sys_security_restriction_status', row.restrictionStatus)
    if (row.restrictionStatus !== 'ACTIVE' || row.remainingSeconds == null) return status
    const seconds = row.remainingSeconds - elapsedSeconds.value
    if (seconds <= 0) return dictionary.getDictData('sys_security_restriction_status', 'ENDED')
    return { ...status, remaining: `剩余 ${formatDuration(seconds)}` }
  }

  /** 列表和详情统一展示本轮参数，提前解封优先显示实际执行时长。 */
  function getDisposition(row: SecurityEvent): EventDisposition {
    const label = dictionary.getDictData('sys_security_action', row.actionType).label
    if (row.actionType === 'LOG') return { label, duration: '', supplement: '' }
    const planned = row.durationSeconds == null ? '' : formatDuration(row.durationSeconds)
    if (row.releasedAt) {
      return {
        label,
        duration:
          row.releasedDurationSeconds == null
            ? '实际时长未记录'
            : `实际 ${formatDuration(row.releasedDurationSeconds)}`,
        supplement: planned ? `原定 ${planned}` : '',
      }
    }
    const uncertain = row.restrictionStatus === 'INACTIVE' || row.restrictionStatus === 'UNKNOWN'
    const duration = planned ? (uncertain ? '原定 ' + planned : planned) : '时长未记录'
    let supplement = ''
    if (row.ratePerMinute != null) supplement = `每分钟最多 ${row.ratePerMinute} 次`
    if (row.challengeLength != null) supplement = `使用 ${row.challengeLength} 位图形验证码`
    return { label, duration, supplement }
  }

  const detail = computed<EventDetail | undefined>(() => {
    const row = selected.value
    if (!row) return
    const rule = Object.hasOwn(ruleDefinitions, row.ruleCode)
      ? ruleDefinitions[row.ruleCode as SecurityRule]
      : undefined
    let condition = row.reason
    // 未识别的策略或不完整的快照直接显示原文，避免按现行参数重算历史。
    if (rule && row.windowSeconds != null && row.triggerCount != null) {
      const comparison = row.ruleCode.endsWith('_RATE') ? '超过' : '达到'
      const window = formatDuration(row.windowSeconds)
      condition = `${window}内，同一${rule.target}的${rule.thresholdLabel}${comparison} ${row.triggerCount} 次。`
      if (row.ruleCode === 'MULTI_FAILURE') {
        condition = `同一来源 IP 在 ${window}内，有 ${row.triggerCount} 个不同账号验证失败。`
      } else if (row.ruleCode === 'CAPTCHA_FAILURE') {
        condition = `同一来源 IP 在 ${window}内连续答错 ${row.triggerCount} 次行为验证码。`
      }
    }
    const byAccount = ['LOGIN_NAME_RATE', 'ACCOUNT_FAILURE', 'TWO_FACTOR_RATE'].includes(
      row.ruleCode,
    )
    const value = byAccount ? row.username : row.ipAddress
    return {
      action: getDisposition(row),
      status: restrictionDisplay(row),
      condition,
      subject: [rule?.target, value].filter(Boolean).join(' '),
    }
  })

  const columns: DataTableColumns<SecurityEvent> = [
    { title: '命中策略', key: 'ruleName' },
    {
      title: '处置方式与时长',
      key: 'actionType',
      render: (row) => {
        const { label, duration, supplement } = getDisposition(row)
        return h('div', { class: 'event-disposition' }, [
          h('span', label),
          duration && h('strong', duration),
          supplement && h(NText, { depth: 3, class: 'event-supplement' }, () => supplement),
        ])
      },
    },
    {
      title: '处置状态',
      key: 'restrictionStatus',
      render: (row) => {
        const status = restrictionDisplay(row)
        const tag = renderDictionaryTag(status, 'small')
        return status.remaining ? h('div', [tag, h('div', status.remaining)]) : tag
      },
    },
    {
      title: '到期 / 解封时间',
      key: 'restrictionExpiresAt',
      render: (row) => {
        if (row.releasedAt) return row.releasedAt
        if (!row.restrictionExpiresAt) return '—'
        // 提前失效的处置没有实际结束时间，避免把原定时间当作解封时间。
        const planned = row.restrictionStatus === 'INACTIVE' || row.restrictionStatus === 'UNKNOWN'
        return planned ? '原定 ' + row.restrictionExpiresAt : row.restrictionExpiresAt
      },
    },
    { title: '首次来源 IP', key: 'ipAddress' },
    { title: '首次涉及账号', key: 'username', render: (row) => row.username || '—' },
    { title: '命中次数', key: 'hitCount' },
    { title: '最近触发', key: 'lastTime' },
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
  const defaultFilters: SecurityEventFilters = { id: '', ipAddress: '', ruleCode: null }
  const [registerTable, table] = useDataTable<SecurityEvent, SecurityEventFilters>(() => ({
    title: '安全事件',
    columns,
    rowKey: (row) => row.id,
    scrollX: 1480,
    request: getEventPage,
    search: {
      defaultValues: defaultFilters,
      fields: [
        { key: 'ipAddress', label: '首次来源 IP' },
        {
          key: 'ruleCode',
          label: '命中策略',
          format: (row) =>
            ruleOptions.value.find((option) => option.value === row.ruleCode)?.label ??
            row.ruleCode ??
            '',
        },
        { key: 'id', label: '事件编号' },
      ],
    },
  }))

  watch(
    table.data,
    (rows) => {
      receivedAt = Date.now()
      elapsedSeconds.value = 0
      if (showDetail.value) {
        selected.value = rows.find((row) => row.id === selected.value?.id)
        if (!selected.value) showDetail.value = false
      }
    },
    { flush: 'sync' },
  )

  // 倒计时从服务端剩余秒数起算。页面有生效中的处置时定期复核，以反映提前解封或策略变更。
  watch(
    () =>
      pageActive.value &&
      canView.value &&
      table.data.value.some((row) => row.restrictionStatus === 'ACTIVE'),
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
    },
  )
  onDeactivated(() => {
    pageActive.value = false
  })
  onActivated(() => {
    if (!pageActive.value && canView.value && !table.loading.value) void table.reload()
    pageActive.value = true
  })
  watch(
    [() => route.path, () => route.query.id],
    ([path, id]) => {
      if (path === '/security/event' && canView.value && (id || table.submittedQuery.value.id)) {
        table.setSearchValues({ ...defaultFilters, id: typeof id === 'string' ? id : '' })
        void table.search()
      }
    },
    { immediate: true },
  )
  function confirmClearHistory() {
    openConfirmDialog({
      title: '清空安全事件历史',
      content:
        '确定清空统计窗口和风控均已结束的事件吗？仅记录的事件会在窗口结束后清理。操作包含当前筛选范围以外的记录。',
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
    loadingRules,
    loadRuleOptions,
    canView,
    canViewBans,
    canClean,
    confirmClearHistory,
    submittedQuery: table.submittedQuery,
    selected,
    showDetail,
    detail,
    openBan,
  }
}
