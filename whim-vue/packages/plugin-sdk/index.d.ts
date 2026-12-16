import type { AxiosRequestConfig } from 'axios'
import type { DataTableColumns, DataTableRowKey, PaginationProps } from 'naive-ui'
import type { Component, MaybeRefOrGetter } from 'vue'

export const DataTable: Component
export const TableAction: Component

export interface ApiResponse<T> {
  code: number
  message: string
  data: T
}
export interface TablePage<Row> {
  data: Row[]
  total: number
  currentPage: number
  size: number
  pages: number
}
export interface TablePageQuery {
  pageNum: number
  pageSize: number
}
export interface DataTableOptions<Row extends object, Query extends object> {
  title?: string
  columns: MaybeRefOrGetter<DataTableColumns<Row>>
  rowKey: (row: Row) => DataTableRowKey
  request?: (query: Query & TablePageQuery) => Promise<ApiResponse<TablePage<Row> | Row[]>>
  data?: MaybeRefOrGetter<Row[]>
  immediate?: boolean
  pagination?: false | Omit<PaginationProps, 'page' | 'pageCount' | 'itemCount'>
  toolbar?: { showRefresh?: boolean; showColumns?: boolean; showFullscreen?: boolean }
}
export function useDataTable<Row extends object, Query extends object = Record<string, never>>(
  source: MaybeRefOrGetter<DataTableOptions<Row, Query>>,
): readonly [registerTable: (instance: unknown) => void, table: { reload: () => Promise<boolean> }]

export enum RequestMethod {
  GET = 'GET',
  POST = 'POST',
  PUT = 'PUT',
  DELETE = 'DELETE',
  PATCH = 'PATCH',
}
export function request<T>(url: string, method?: RequestMethod, options?: AxiosRequestConfig): Promise<ApiResponse<T>>
