import { computed } from 'vue'
import { useDataTable, usePlugin } from '@whim/plugin-sdk'

interface Department {
  id: string
  name: string
  children: Department[]
}

interface DepartmentRow {
  id: string
  name: string
  parentName: string
}

function flattenDepartments(departments: Department[], parentName = '—'): DepartmentRow[] {
  return departments.flatMap((department) => [
    { id: department.id, name: department.name, parentName },
    ...flattenDepartments(department.children ?? [], department.name),
  ])
}

export function useOrganizationDirectory() {
  const plugin = usePlugin()
  const showNotes = computed(() => plugin.hasCapability('plugin.storage') && plugin.hasOperation('getNotes'))
  const [registerTable, table] = useDataTable<DepartmentRow, { name: string | null }>({
    title: '组织目录',
    search: { defaultValues: { name: null }, fields: [{ key: 'name', label: '部门名称' }] },
    columns: [
      { title: '部门名称', key: 'name', ellipsis: { tooltip: true } },
      { title: '上级部门', key: 'parentName', ellipsis: { tooltip: true } },
    ],
    rowKey: (row) => row.id,
    request: async ({ pageNum, pageSize, name }) => {
      const response = await plugin.invoke<Department[]>('page')
      if (response.code !== 200) return { ...response, data: [] }

      // 宿主负责按当前账号裁剪部门树；插件只对已授权的结果分页展示。
      const rows = flattenDepartments(response.data ?? []).filter(row => row.name.includes(name?.trim() ?? ''))
      const offset = (pageNum - 1) * pageSize
      return {
        ...response,
        data: {
          data: rows.slice(offset, offset + pageSize),
          total: rows.length,
          pages: Math.ceil(rows.length / pageSize),
          currentPage: pageNum,
          size: pageSize,
        },
      }
    },
  })
  return { registerTable, searchModel: table.searchModel, showNotes }
}
