/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
import request from './request'

export type DashboardWidgetType = 'table' | 'metric' | 'bar' | 'line' | 'pie'

export interface DashboardWidgetDrillConfig {
  enabled: boolean
  targetReportId: number
  params: Array<{ source: 'x' | 'series'; paramName: string }>
}

export interface DashboardWidget {
  id?: number
  dashboardId?: number
  widgetType: DashboardWidgetType
  reportId?: number
  chartConfigId?: number
  title?: string
  gridX: number
  gridY: number
  gridW: number
  gridH: number
  sortOrder: number
  configJson?: Record<string, any> | string
  drillConfig?: DashboardWidgetDrillConfig
  dictCode?: string
  showTitle?: boolean
}

export interface DashboardFilter {
  id?: number
  dashboardId?: number
  fieldName: string
  filterType: string
  defaultValue?: any
  required?: boolean
  configJson?: Record<string, any> | string
  sortOrder?: number
  dictCode?: string
}

export interface DashboardShareItem {
  id: number
  dashboardId: number
  shareType: 'user' | 'role'
  shareToId: number
  shareToName: string
  permission: string
  createdAt: string
}

export interface Dashboard {
  id?: number
  name: string
  code: string
  description?: string
  ownerId?: number
  categoryId?: number
  status?: number
  versionNo?: number
  createdAt?: string
  updatedAt?: string
  widgets?: DashboardWidget[]
  filters?: DashboardFilter[]
}

export interface DashboardPage {
  records: Dashboard[]
  total: number
  pageNum: number
  pageSize: number
}

export const dashboardApi = {
  page: (params: { pageNum: number; pageSize: number; keyword?: string; status?: number }) =>
    request.get<DashboardPage, any>('/api/dashboards', { params }),
  get: (id: number) => request.get<Dashboard, any>(`/api/dashboards/${id}`),
  create: (data: Dashboard) => request.post<number, any>('/api/dashboards', data),
  update: (id: number, data: Dashboard) => request.put<void, any>(`/api/dashboards/${id}`, data),
  remove: (id: number) => request.delete<void, any>(`/api/dashboards/${id}`),
  copy: (id: number, data?: { name?: string; code?: string }) =>
    request.post<number, any>(`/api/dashboards/${id}/copy`, data || {}),
  saveWidgets: (id: number, widgets: DashboardWidget[]) =>
    request.put<void, any>(`/api/dashboards/${id}/widgets`, widgets),
  saveFilters: (id: number, filters: DashboardFilter[]) =>
    request.put<void, any>(`/api/dashboards/${id}/filters`, filters),
  // 分享管理
  share: (id: number, data: { shareType: string; shareToId: number; permission?: string }) =>
    request.post<void, any>(`/api/dashboards/${id}/share`, data),
  revokeShare: (id: number, shareId: number) =>
    request.delete<void, any>(`/api/dashboards/${id}/share/${shareId}`),
  listShares: (id: number) =>
    request.get<DashboardShareItem[], any>(`/api/dashboards/${id}/shares`)
}
