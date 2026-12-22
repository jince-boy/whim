import { request, RequestMethod, type TablePage, type TablePageQuery } from '@whim/plugin-sdk'
import type { Department, Device, DeviceForm, Identifier } from './types'

export function getDevicePage(params: TablePageQuery) {
  return request<TablePage<Device>>('/device/page', RequestMethod.GET, { params })
}

export function getAvailableCount(signal: AbortSignal) {
  return request<number | string>('/device/available', RequestMethod.GET, { signal })
}

export function getDepartments(signal: AbortSignal) {
  return request<Department[]>('/device/departments', RequestMethod.GET, { signal })
}

export function addDevice(data: DeviceForm) {
  return request<Identifier>('/device/add', RequestMethod.POST, { data })
}

export function borrowDevice(id: Identifier) {
  return request<void>('/device/borrow', RequestMethod.POST, { data: { id } })
}
