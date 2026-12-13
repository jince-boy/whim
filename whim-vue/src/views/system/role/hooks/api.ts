import { request, RequestMethod } from '@/api'
import type { TablePage } from '@/components/dataTable'
import type {
  RoleDataScope,
  RoleId,
  RoleItem,
  RolePermissions,
  RolePermissionSave,
  RoleQuery,
  RoleSave,
  RoleStatus,
  RoleUserItem,
  RoleUserQuery,
  RoleUserAssignment,
} from './types'

export const fetchRolePage = (params: RoleQuery) =>
  request<TablePage<RoleItem>>('/system/role/page', RequestMethod.GET, { params })

export const fetchRoleDetail = (id: RoleId) =>
  request<RoleItem>('/system/role/detail', RequestMethod.GET, { params: { id } })

export const fetchRoleDataScope = (id: RoleId) =>
  request<RoleDataScope>('/system/role/dataScope', RequestMethod.GET, { params: { id } })

/** 复用已有的角色菜单树接口和实际勾选回显。 */
export const fetchRolePermissions = (id: RoleId) =>
  request<RolePermissions>(`/system/permission/roleTree/${id}`, RequestMethod.GET)

export const addRole = (model: RoleSave) =>
  request('/system/role/add', RequestMethod.POST, {
    data: { ...getRoleFields(model), status: model.status },
  })

/** 基础资料请求不携带状态、数据范围或权限，保持各操作权限独立。 */
export const updateRole = (model: RoleSave) =>
  request('/system/role/update', RequestMethod.PUT, {
    data: { id: model.id, ...getRoleFields(model) },
  })

export const updateRoleStatus = (data: { id: RoleId; status: RoleStatus }) =>
  request('/system/role/updateStatus', RequestMethod.PUT, { data })

export const assignRolePermissions = (data: RolePermissionSave) =>
  request('/system/role/assignPermissions', RequestMethod.PUT, { data })

export const assignRoleDataScope = (data: RoleDataScope) =>
  request('/system/role/assignDataScope', RequestMethod.PUT, { data })

export const deleteRole = (id: RoleId) =>
  request('/system/role/delete', RequestMethod.DELETE, { params: { id } })

export const fetchRoleUserPage = (params: RoleUserQuery) =>
  request<TablePage<RoleUserItem>>('/system/role/userPage', RequestMethod.GET, { params })

export const fetchAvailableRoleUserPage = (params: RoleUserQuery) =>
  request<TablePage<RoleUserItem>>('/system/role/availableUserPage', RequestMethod.GET, { params })

export const assignRoleUsers = (data: RoleUserAssignment) =>
  request('/system/role/assignUsers', RequestMethod.PUT, { data })

export const unassignRoleUsers = (data: RoleUserAssignment) =>
  request('/system/role/unassignUsers', RequestMethod.PUT, { data })

function getRoleFields(model: RoleSave) {
  return {
    roleName: model.roleName.trim(),
    roleCode: model.roleCode.trim(),
    roleType: model.roleType.trim() || null,
    sort: model.sort,
    remark: model.remark?.trim() || null,
  }
}
