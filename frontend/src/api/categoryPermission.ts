/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
import request from './request'

export interface RoleWithGranted {
  id: number
  code: string
  name: string
  granted: boolean
}

export interface CategoryPermission {
  categoryId: number
  categoryName: string
  roleIds: number[]
}

export const categoryPermissionApi = {
  rolesOfCategory: (categoryId: number) =>
    request.get<RoleWithGranted[], any>(`/api/category-permissions/${categoryId}/roles`),
  setRoles: (categoryId: number, roleIds: number[]) =>
    request.put<void, any>(`/api/category-permissions/${categoryId}/roles`, { roleIds }),
  all: () =>
    request.get<CategoryPermission[], any>('/api/v1/category-permissions/all')
}
