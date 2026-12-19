/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
import request from './request'

export interface FavoriteReport {
  id: number
  name: string
  code?: string
  isComposite?: boolean
  status?: number
  categoryId?: number
}

export interface RecentReport {
  report_id: number
  report_name: string
}

export const favoriteApi = {
  list: () => request.get<FavoriteReport[], any>('/api/favorites'),
  add: (reportId: number) => request.post(`/api/favorites/${reportId}`),
  remove: (reportId: number) => request.delete(`/api/favorites/${reportId}`),
  check: (reportId: number) => request.get<{ favorited: boolean }, any>(`/api/favorites/check/${reportId}`),
  recent: () => request.get<RecentReport[], any>('/api/favorites/recent')
}
