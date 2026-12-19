/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
import request from './request'

export interface UserInfo {
  id: number
  username: string
  realName: string
  email?: string
  deptId?: number
  status?: number
}

export interface RoleInfo {
  id: number
  name: string
  code: string
}

export const userApi = {
  search: (keyword: string) =>
    request.get<UserInfo[], any>('/api/users/search', { params: { keyword } })
}

export const roleApi = {
  list: () => request.get<RoleInfo[], any>('/api/roles')
}