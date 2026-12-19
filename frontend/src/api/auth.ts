/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
import request from './request'

export interface LoginReq {
  tenantCode?: string
  username: string
  password: string
}
export type TenantMode = 'SINGLE' | 'PLATFORM'
export interface LoginOptions {
  tenantMode: TenantMode
  tenantRequired: boolean
}
export interface LoginResp {
  token: string
  userId: number
  username: string
  tenantCode: string
  realName: string
  authSource?: 'PASSWORD' | 'OIDC' | 'SCIM' | string
  roles: string[]
  expiresIn: number
  mustChangePassword?: boolean
}

export interface LogoutResp {
  endSessionUrl?: string | null
}

export const authApi = {
  loginOptions: () => request.get<LoginOptions, any>('/api/v1/auth/login-options', { silentError: true } as any),
  login: (data: LoginReq) => request.post<LoginResp, any>('/api/v1/auth/login', data),
  me: () => request.get<LoginResp, any>('/api/v1/auth/me'),
  changePassword: (data: { oldPassword: string; newPassword: string }) => request.post<void, any>('/api/v1/auth/change-password', data),
  logout: () => request.post<LogoutResp, any>('/api/v1/auth/logout')
}
