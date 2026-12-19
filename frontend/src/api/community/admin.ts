import request from '../request'

export interface AdminPageResult<T> { records: T[]; total: number; pageNum: number; pageSize: number }
export interface AdminRole { id: number; code: string; name: string; description?: string; userCount?: number; builtIn?: boolean }
export interface AdminUser { id: number; username: string; realName: string; email?: string; phone?: string; deptId: number; deptName?: string; status: number; passwordChangeRequired?: boolean; lastLoginAt?: string; createdAt?: string; roles: AdminRole[] }
export interface DepartmentNode { id: number; parentId: number; name: string; sortOrder: number; userCount: number; children: DepartmentNode[] }
export interface UserCreatePayload { username: string; realName: string; email?: string; phone?: string; deptId: number; status: number; roleIds: number[] }
export interface UserUpdatePayload { realName: string; email?: string; phone?: string; deptId: number }
export interface RolePayload { code: string; name: string; description?: string }
export interface DepartmentPayload { parentId: number; name: string; sortOrder: number }
export interface TemporaryPassword { userId: number; temporaryPassword: string }
export interface UserPageQuery { pageNum: number; pageSize: number; keyword?: string; deptId?: number; status?: number }
export interface RolePageQuery { pageNum: number; pageSize: number; keyword?: string }

export const adminUserApi = {
  page: (params: UserPageQuery) => request.get<AdminPageResult<AdminUser>, any>('/api/admin/users', { params }),
  get: (id: number) => request.get<AdminUser, any>(`/api/admin/users/${id}`),
  create: (data: UserCreatePayload) => request.post<TemporaryPassword, any>('/api/admin/users', data),
  update: (id: number, data: UserUpdatePayload) => request.put<void, any>(`/api/admin/users/${id}`, data),
  updateStatus: (id: number, status: number) => request.put<void, any>(`/api/admin/users/${id}/status`, { status }),
  assignRoles: (id: number, roleIds: number[]) => request.put<void, any>(`/api/admin/users/${id}/roles`, { roleIds }),
  resetPassword: (id: number) => request.post<TemporaryPassword, any>(`/api/admin/users/${id}/password-reset`)
}

export const adminRoleApi = {
  page: (params: RolePageQuery) => request.get<AdminPageResult<AdminRole>, any>('/api/admin/roles', { params }),
  options: () => request.get<AdminRole[], any>('/api/admin/roles/options'),
  get: (id: number) => request.get<AdminRole, any>(`/api/admin/roles/${id}`),
  create: (data: RolePayload) => request.post<number, any>('/api/admin/roles', data),
  update: (id: number, data: RolePayload) => request.put<void, any>(`/api/admin/roles/${id}`, data),
  remove: (id: number) => request.delete<void, any>(`/api/admin/roles/${id}`)
}

export const adminDepartmentApi = {
  tree: () => request.get<DepartmentNode[], any>('/api/admin/departments/tree'),
  get: (id: number) => request.get<DepartmentNode, any>(`/api/admin/departments/${id}`),
  create: (data: DepartmentPayload) => request.post<number, any>('/api/admin/departments', data),
  update: (id: number, data: DepartmentPayload) => request.put<void, any>(`/api/admin/departments/${id}`, data),
  remove: (id: number) => request.delete<void, any>(`/api/admin/departments/${id}`)
}
