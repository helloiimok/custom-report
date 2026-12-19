/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
import { defineStore } from 'pinia'
import { authApi, type LoginOptions, type LoginResp, type TenantMode } from '@/api/auth'
import { storage } from '@/utils/storage'
import { clearMenuSessionState } from './menuSession'

const PLATFORM_OPTIONS: LoginOptions = { tenantMode: 'PLATFORM', tenantRequired: true }

function normalizeLoginOptions(value: any): LoginOptions | null {
  if (value?.tenantMode !== 'SINGLE' && value?.tenantMode !== 'PLATFORM') return null
  return {
    tenantMode: value.tenantMode,
    tenantRequired: value.tenantMode === 'PLATFORM'
  }
}

function storedLoginOptions(): LoginOptions | null {
  return normalizeLoginOptions(storage.getLoginOptions<LoginOptions>())
}

export const useAuthStore = defineStore('auth', {
  state: () => ({
    token: storage.getToken() || '',
    user: storage.getUser() as LoginResp | null,
    loginOptions: storedLoginOptions()
  }),
  getters: {
    isLogin: (s) => !!s.token,
    roles: (s) => s.user?.roles || [],
    tenantMode: (s): TenantMode => s.loginOptions?.tenantMode || 'PLATFORM',
    isSingleTenant(): boolean {
      return this.tenantMode === 'SINGLE'
    }
  },
  actions: {
    async fetchLoginOptions() {
      try {
        const resp: any = await authApi.loginOptions()
        const data = normalizeLoginOptions(resp?.data ?? resp)
        if (!data) throw new Error('登录选项响应格式无效')
        this.loginOptions = data
        storage.setLoginOptions(data)
        return data
      } catch {
        this.loginOptions = PLATFORM_OPTIONS
        storage.setLoginOptions(PLATFORM_OPTIONS)
        return PLATFORM_OPTIONS
      }
    },
    async login(username: string, password: string, tenantCode?: string) {
      const code = tenantCode?.trim()
      const req = { username, password, ...(code ? { tenantCode: code } : {}) }
      const resp: any = await authApi.login(req)
      // 后端返回 { code, data, ... } 信封, 真实数据在 data 字段
      const data: LoginResp = resp?.data ?? resp
      this.token = data.token
      this.user = data
      storage.setToken(data.token)
      storage.setUser(data)
      return data
    },
    async fetchMe() {
      const resp: any = await authApi.me()
      const data: LoginResp = resp?.data ?? resp
      this.user = data
      storage.setUser(data)
      return data
    },
    async logout() {
      let endSessionUrl: string | null = null
      try {
        const resp: any = await authApi.logout()
        const data = resp?.data ?? resp
        endSessionUrl = typeof data?.endSessionUrl === 'string' ? data.endSessionUrl : null
      } catch {
        // Local credentials must be cleared even when revocation or IdP discovery fails.
      } finally {
        this.clearSession()
      }
      return endSessionUrl
    },
    clearSession() {
      this.token = ''
      this.user = null
      storage.removeToken()
      storage.removeUser()
      clearMenuSessionState()
    }
  }
})
