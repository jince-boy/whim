import type { Component, ComputedRef, MaybeRefOrGetter, Ref, VNode } from 'vue'
import type { DataTableInst, DataTableRowKey, FormInst, MessageApi } from 'naive-ui'
import type { DataTableOptions, DataTableRegister, TableActionProps } from './types/dataTable.js'
import type { SearchFormOptions, SearchFormRegister } from './types/searchForm.js'
import type { ConfirmDialogOptions, DialogController, DialogFormComponent, FormDialogOptions } from './types/formDialog.js'

export * from './types/http.js'
export * from './types/plugin.js'
export type { DataTableOptions, DataTableRegister, TableActionProps, TablePage, TablePageQuery, TableToolbarOptions } from './types/dataTable.js'
export type { SearchFormOptions, SearchFormField, SearchFormRegister } from './types/searchForm.js'
export type { ConfirmDialogOptions, DialogController, DialogFormComponent, FormDialogOptions } from './types/formDialog.js'

export const DataTable: Component
export const TableAction: Component<TableActionProps & { onClick?: (event: MouseEvent) => void }>
export const SearchForm: Component
export const AppIcon: Component<{ name?: string | null; size?: number | string; color?: string; strokeWidth?: number }>
export const message: MessageApi
export function createIcon(name?: string | null, size?: number | string, color?: string): () => VNode
export function formatFileSize(size: string | number): string

export function useDataTable<Row extends object, Query extends object = Record<never, never>>(
  source: MaybeRefOrGetter<DataTableOptions<Row, Query>>,
): readonly [registerTable: DataTableRegister, table: {
  reload(): Promise<boolean>
  search(): Promise<boolean>
  resetSearch(): Promise<boolean>
  searchModel: Ref<Query>
  setSearchValues(values: Partial<Query>): void
  getSearchValues(): Query
  getCheckedRowKeys(): DataTableRowKey[]
  getExpandedRowKeys(): DataTableRowKey[]
  setCheckedRowKeys(keys: DataTableRowKey[]): void
  setExpandedRowKeys(keys: DataTableRowKey[]): void
  getTableInstance(): DataTableInst
  data: ComputedRef<Row[]>
  submittedQuery: ComputedRef<Query>
  loading: ComputedRef<boolean>
  error: ComputedRef<string | undefined>
}]

export function useSearchForm<Values extends object>(
  source: MaybeRefOrGetter<SearchFormOptions<Values>>,
): readonly [register: SearchFormRegister, form: {
  model: Ref<Values>
  getValues(): Values
  setValues(values: Partial<Values>): void
  resetFields(): void
  validate: FormInst['validate']
  submit(): Promise<boolean>
  reset(): void
  commitValues(): void
  removeFilter(key: string): boolean
  submittedValues: ComputedRef<Values>
}]

export function useFormDialog(): {
  openFormDialog<C extends DialogFormComponent>(options: FormDialogOptions<C>): DialogController
  openConfirmDialog(options: ConfirmDialogOptions): DialogController
  openDeleteDialog(options: ConfirmDialogOptions): DialogController
}
