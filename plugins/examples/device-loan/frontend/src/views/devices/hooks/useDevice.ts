import { computed, h, onScopeDispose, ref, shallowRef, watch } from 'vue'
import { NCheckbox, type DataTableColumns, type TreeSelectOption } from 'naive-ui'
import { TableAction, useDataTable, useFormDialog, useUserStore } from '@whim/plugin-sdk'
import DeviceForm from '../form.vue'
import { addDevice, borrowDevice, getAvailableCount, getDepartments, getDevicePage } from './api'
import type { Department, Device } from './types'

/** 台账读写使用插件独立库，部门选项由插件后端向 Whim 申请。 */
export function useDevice() {
  const user = useUserStore()
  const can = (name: string) => user.hasPermission('plugin:deviceLoan:' + name)
  const canReadDepartments = computed(() => can('departments'))
  const canAdd = computed(() => can('add') && canReadDepartments.value)
  const { openFormDialog, openConfirmDialog } = useFormDialog()
  const departments = shallowRef<TreeSelectOption[]>([])
  const names = shallowRef(new Map<string, string>())
  const loading = ref(false)
  const error = ref('')
  let controller: AbortController | undefined

  async function loadDepartments() {
    controller?.abort()
    departments.value = []
    names.value = new Map()
    error.value = ''
    loading.value = false
    if (!canReadDepartments.value) return
    controller = new AbortController()
    const { signal } = controller
    loading.value = true
    try {
      const result = await getDepartments(signal)
      if (signal.aborted) return
      if (result.code !== 200) throw new Error(result.message)
      const labels = new Map<string, string>()
      function toOption(item: Department): TreeSelectOption {
        labels.set(item.id, item.name)
        return {
          label: item.name,
          key: item.id,
          children: item.children.length ? item.children.map(toOption) : undefined,
        }
      }
      departments.value = result.data.map(toOption)
      names.value = labels
    } catch (reason) {
      if (!signal.aborted) error.value = reason instanceof Error ? reason.message : '部门加载失败'
    } finally {
      if (!signal.aborted) loading.value = false
    }
  }

  watch(canReadDepartments, loadDepartments, { immediate: true })
  onScopeDispose(() => controller?.abort())

  const columns = computed<DataTableColumns<Device>>(() => {
    const fields: DataTableColumns<Device> = [
      { title: '资产编号', key: 'assetCode', ellipsis: { tooltip: true } },
      { title: '设备名称', key: 'name', ellipsis: { tooltip: true } },
      {
        title: '所属部门',
        key: 'deptId',
        ellipsis: { tooltip: true },
        render: (row) => names.value.get(String(row.deptId)) ?? '—',
      },
      {
        title: '已领用',
        key: 'borrowed',
        align: 'center',
        render: (row) => h(NCheckbox, { checked: row.borrowed, disabled: true }),
      },
    ]
    if (can('borrow')) {
      fields.push({
        title: '操作',
        key: 'action',
        width: 68,
        align: 'center',
        render: (row) =>
          h(TableAction, {
            label: '领用',
            icon: 'clipboard-list',
            type: 'primary',
            disabled: row.borrowed,
            onClick: () => openBorrowDialog(row),
          }),
      })
    }
    return fields
  })

  const refresh = ref(0)
  const [registerTable, table] = useDataTable<Device>(() => ({
    title: '设备台账',
    rowKey: (row) => row.id,
    columns,
    scrollX: 680,
    request: (query) => {
      refresh.value++
      return getDevicePage(query)
    },
    toolbar: {
      buttons: canAdd.value ? ['add'] : [],
      loading: { add: loading.value },
      showFullscreen: false,
    },
  }))

  function openAddDialog() {
    if (!canAdd.value || loading.value) return
    if (!departments.value.length) {
      error.value = '没有可选部门，请确认部门授权后重试'
      return
    }
    openFormDialog({
      title: '新增设备',
      formComponent: DeviceForm,
      formProps: { departments: departments.value },
      onSubmit: addDevice,
      onSuccess: table.reload,
      successMessage: '设备已登记',
    })
  }

  function openBorrowDialog(row: Device) {
    if (row.borrowed || !can('borrow')) return
    openConfirmDialog({
      title: '领用设备',
      content: `确认领用「${row.name}」（${row.assetCode}）吗？`,
      onSubmit: () => borrowDevice(row.id),
      onSuccess: table.reload,
      successMessage: '设备已领用',
    })
  }

  return { registerTable, openAddDialog, loadDepartments, error, refresh }
}

/** 统计独立于分页；翻页刷新时取消已过期的计数请求。 */
export function useAvailableCount(refresh: () => number) {
  const count = ref<string | number>()
  const error = ref('')
  watch(
    refresh,
    async (_, __, onCleanup) => {
      const controller = new AbortController()
      onCleanup(() => controller.abort())
      error.value = ''
      try {
        const result = await getAvailableCount(controller.signal)
        if (result.code !== 200) throw new Error(result.message)
        if (!controller.signal.aborted) count.value = result.data
      } catch (reason) {
        if (!controller.signal.aborted)
          error.value = reason instanceof Error ? reason.message : '数量加载失败'
      }
    },
    { immediate: true },
  )
  return { count, error }
}
