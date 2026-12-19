/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
import request from './request'

export interface CacheStats {
  size: number
  hitCount: number
  missCount: number
  hitRate: number
  requestCount: number
  evictionCount: number
}

export const cacheApi = {
  stats: () => request.get<CacheStats, any>('/api/cache/stats'),
  keys: () => request.get<string[], any>('/api/cache/keys'),
  clear: () => request.delete<void, any>('/api/cache'),
  clearByDatasource: (datasourceId: number) => request.post<void, any>(`/api/cache/by-datasource/${datasourceId}`),
  clearBySql: (datasourceId: number, sqlTemplate: string) => request.post<void, any>('/api/cache/by-sql', { datasourceId, sqlTemplate })
}