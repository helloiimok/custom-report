/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
import request from './request'

export interface MenuNode {
  id: number
  parentId: number | null
  code: string
  title: string
  path: string | null
  icon: string
  category: 'COMMON' | 'ADMIN' | 'VIP'
  menuType: 'MENU' | 'DIR'
  featureKey: string | null
  requiredRoles: string
  platformOnly: boolean
  sortOrder: number
  visible: boolean
  enabled: boolean
  builtin: boolean
  lockedBehavior: 'LOCK' | 'HIDE'
  remark: string
  accessible: boolean
  locked: boolean
  children: MenuNode[]
}

export type MenuPayload = Omit<MenuNode, 'id' | 'builtin' | 'accessible' | 'locked' | 'children'>
export interface MenuRouteOption {
  code: string
  title: string
  path: string
  icon: string
  category: MenuNode['category']
  requiredRoles: string
  featureKey: string | null
  platformOnly: boolean
  lockedBehavior: MenuNode['lockedBehavior']
}

export const menuApi = {
  current: () => request.get<MenuNode[], any>('/api/menus/current', { silentError: true, timeout: 5000 }),
  tree: () => request.get<MenuNode[], any>('/api/menus/tree'),
  routes: () => request.get<MenuRouteOption[], any>('/api/menus/routes'),
  create: (data: MenuPayload) => request.post<number, any>('/api/menus', data),
  update: (id: number, data: MenuPayload) => request.put<void, any>(`/api/menus/${id}`, data),
  move: (id: number, parentId: number | null, sortOrder: number) =>
    request.put<void, any>(`/api/menus/${id}/move`, { parentId, sortOrder }),
  remove: (id: number) => request.delete<void, any>(`/api/menus/${id}`),
  reset: () => request.post<void, any>('/api/menus/reset')
}
