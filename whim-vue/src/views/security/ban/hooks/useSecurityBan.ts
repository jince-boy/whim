import { computed, h, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { NSpace, NTag, type DataTableColumns } from 'naive-ui'
import { TableAction, useDataTable } from '@/components/dataTable'
import { useFormDialog } from '@/components/formDialog'
import { useUserStore } from '@/stores/modules/user'
import { useDictStore } from '@/stores/modules/dict'
import type { SecurityBan, SecurityBanFilters } from './types'
import { addBan, clearSecurityBanHistory, getBanPage, releaseBan } from './api'
import BanForm from '../form.vue'
import ReleaseBanForm from '../ReleaseBanForm.vue'

export function useSecurityBan() {
  const user = useUserStore()
  const dictionary = useDictStore()
  const route = useRoute()
  const router = useRouter()
  const { openFormDialog, openConfirmDialog } = useFormDialog()
  const canClean = computed(() => user.hasPermission('system:securityBan:clean'))
  const canView = computed(() => user.hasPermission('system:securityBan:page'))
  const canRelease = computed(() => user.hasPermission('system:securityBan:release'))
  const canViewEvent = computed(() => user.hasPermission('system:securityEvent:page'))
  const selected = ref<SecurityBan>()
  const showDetail = ref(false)
  const statusOptions = computed(() => dictionary.getDictOptions('sys_security_ban_status')
    .filter(item => ['ACTIVE', 'RELEASED', 'EXPIRED'].includes(item.value))
    .map(({ value, label }) => ({ value, label })))
  const banStatus = (row: SecurityBan) => dictionary.getDictData('sys_security_ban_status', row.status)
  const banSource = (row: SecurityBan) =>
    dictionary.getDictData('sys_security_ban_source', row.eventId == null ? 'MANUAL' : 'AUTO').label
  const banExpiry = (row: SecurityBan) =>
    row.expiresAt ?? dictionary.getDictData('sys_security_ban_duration', 'true').label
  const columns = computed<DataTableColumns<SecurityBan>>(() => [
    { title: 'IP / 网段', key: 'address' },
    { title: '封禁来源', key: 'eventId', render: banSource },
    { title: '封禁原因', key: 'reason', ellipsis: { tooltip: true } },
    { title: '到期时间', key: 'expiresAt', render: banExpiry },
    {
      title: '状态',
      key: 'status',
      render: (row) => {
        const status = banStatus(row)
        return h(NTag, { type: status.listClass, bordered: false }, () => status.label)
      },
    },
    {
      title: '操作',
      key: 'action',
      width: canRelease.value ? 92 : 60,
      fixed: 'right',
      render: (row) =>
        h(NSpace, { size: 6, wrap: false }, () => [
          h(TableAction, {
            label: '封禁详情',
            icon: 'eye',
            type: 'info',
            onClick: () => {
              selected.value = row
              showDetail.value = true
            },
          }),
          canRelease.value && row.status === 'ACTIVE'
            ? h(TableAction, {
                label: '提前解封',
                icon: 'lock-open',
                type: 'warning',
                onClick: () => openRelease(row),
              })
            : null,
        ]),
    },
  ])
  const [registerTable, table] = useDataTable<SecurityBan, SecurityBanFilters>(() => ({
    title: '封禁管理',
    rowKey: (row) => row.id,
    columns,
    scrollX: 950,
    request: getBanPage,
    immediate: canView.value,
    search: {
      defaultValues: { eventId: '', address: '', status: null },
      fields: [
        { key: 'address', label: 'IP / 网段' },
        {
          key: 'status',
          label: '状态',
          format: (row) => row.status ? dictionary.getDictData('sys_security_ban_status', row.status).label : '',
        },
        { key: 'eventId', label: '关联事件' },
      ],
    },
  }))
  watch(
    () => [route.path, route.query.eventId] as const,
    ([path, id]) => {
      if (path === '/security/ban' && canView.value && (id || table.submittedQuery.value.eventId)) {
        table.setSearchValues({
          eventId: typeof id === 'string' ? id : '',
          address: '',
          status: null,
        })
        void table.search()
      }
    },
    { immediate: true },
  )
  function openAdd() {
    openFormDialog({
      title: '封禁 IP · 全站生效',
      formComponent: BanForm,
      width: 480,
      onSubmit: addBan,
      onSuccess: async () => {
        await table.reload()
      },
    })
  }
  function openRelease(row: SecurityBan) {
    openFormDialog({
      title: '提前解封 · ' + row.address,
      formComponent: ReleaseBanForm,
      formProps: { id: row.id },
      width: 480,
      onSubmit: releaseBan,
      onSuccess: async () => {
        await table.reload()
      },
    })
  }
  function confirmClearHistory() {
    openConfirmDialog({
      title: '清空封禁历史',
      content: '确定清空所有已到期或已提前解封的记录吗？生效中的封禁会保留。操作包含当前筛选范围以外的记录。',
      modalProps: { type: 'warning', positiveText: '清空', positiveButtonProps: { type: 'error' } },
      onSubmit: clearSecurityBanHistory,
      onSuccess: table.reload,
    })
  }
  function openEvent() {
    if (!selected.value?.eventId || !canViewEvent.value) return
    showDetail.value = false
    void router.push({ path: '/security/event', query: { id: selected.value.eventId } })
  }
  const canAdd = computed(() => user.hasPermission('system:securityBan:create'))
  return {
    canView,
    canAdd,
    canClean,
    confirmClearHistory,
    submittedQuery: table.submittedQuery,
    canViewEvent,
    registerTable,
    form: table.searchModel,
    statusOptions,
    banStatus,
    banSource,
    banExpiry,
    selected,
    showDetail,
    openAdd,
    openEvent,
  }
}
