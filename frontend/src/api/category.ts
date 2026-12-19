/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
import request from './request'

export interface ReportLeaf {
  id: number
  name: string
  code?: string
  description?: string
  status?: number
}

export interface CategoryNode {
  id: number
  parentId: number
  name: string
  sortOrder: number
  reportCount?: number
  totalReportCount?: number
  children: CategoryNode[]
  /** includeReports=true 时填充 */
  reports?: ReportLeaf[]
  /** category / ungrouped */
  type?: string
}

export interface Category {
  id?: number
  parentId: number
  name: string
  sortOrder?: number
}

export const categoryApi = {
  tree: (includeReports = false) =>
    request.get<CategoryNode[], any>('/api/v1/categories/tree', { params: { includeReports } }),
  create: (data: Category) => request.post('/api/v1/categories', data),
  update: (id: number, data: Category) => request.put(`/api/categories/${id}`, data),
  remove: (id: number) => request.delete(`/api/categories/${id}`),
  /** M6: 移动分类到新父级 + 改排序 */
  move: (id: number, parentId: number, sortOrder: number) =>
    request.patch(`/api/categories/${id}/move`, { parentId, sortOrder })
}