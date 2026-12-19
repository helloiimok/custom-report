/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
const TOKEN_KEY = 'cr_token'
const USER_KEY = 'cr_user'
const SIDEBAR_COLLAPSED_KEY = 'cr_sidebar_collapsed'
const WORKSPACE_TABS_KEY = 'cr_workspace_tabs'
const LOGIN_OPTIONS_KEY = 'cr_login_options'

export const storage = {
  getToken: () => localStorage.getItem(TOKEN_KEY),
  setToken: (t: string) => localStorage.setItem(TOKEN_KEY, t),
  removeToken: () => localStorage.removeItem(TOKEN_KEY),

  getUser: <T = any>() => {
    try {
      const s = localStorage.getItem(USER_KEY)
      return s ? (JSON.parse(s) as T) : null
    } catch {
      return null
    }
  },
  setUser: (u: any) => localStorage.setItem(USER_KEY, JSON.stringify(u)),
  removeUser: () => localStorage.removeItem(USER_KEY),

  getLoginOptions: <T = any>() => {
    try {
      const s = localStorage.getItem(LOGIN_OPTIONS_KEY)
      return s ? (JSON.parse(s) as T) : null
    } catch {
      return null
    }
  },
  setLoginOptions: (options: any) => localStorage.setItem(LOGIN_OPTIONS_KEY, JSON.stringify(options)),
  removeLoginOptions: () => localStorage.removeItem(LOGIN_OPTIONS_KEY),

  getSidebarCollapsed: () => localStorage.getItem(SIDEBAR_COLLAPSED_KEY) === '1',
  setSidebarCollapsed: (collapsed: boolean) => localStorage.setItem(SIDEBAR_COLLAPSED_KEY, collapsed ? '1' : '0'),
  removeSidebarCollapsed: () => localStorage.removeItem(SIDEBAR_COLLAPSED_KEY),

  getWorkspaceTabsState: <T = any>() => {
    try {
      const s = localStorage.getItem(WORKSPACE_TABS_KEY)
      return s ? (JSON.parse(s) as T) : null
    } catch {
      return null
    }
  },
  setWorkspaceTabsState: (state: any) => localStorage.setItem(WORKSPACE_TABS_KEY, JSON.stringify(state)),
  removeWorkspaceTabsState: () => localStorage.removeItem(WORKSPACE_TABS_KEY)
}
