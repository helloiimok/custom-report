/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
import request from './request'

export type ChartType = 'bar' | 'line' | 'area' | 'pie' | 'scatter'
export type Aggregation = 'count' | 'sum' | 'avg' | 'max' | 'min'

export interface ChartConfig {
  id?: number
  reportId?: number
  name: string
  chartType: ChartType
  xColumn?: string
  yColumns?: string        // JSON 数组字符串
  seriesColumn?: string
  stack?: boolean
  smooth?: boolean
  aggregation?: Aggregation
  extraConfig?: string     // JSON 字符串
  sortOrder?: number
  creatorId?: number
  createdAt?: string
  updatedAt?: string
}

export const chartApi = {
  list: (reportId: number) =>
    request.get<ChartConfig[], any>(`/api/reports/${reportId}/charts`),
  create: (reportId: number, data: ChartConfig) =>
    request.post<number, any>(`/api/reports/${reportId}/charts`, data),
  update: (id: number, data: ChartConfig) =>
    request.put<void, any>(`/api/charts/${id}`, data),
  remove: (id: number) =>
    request.delete<void, any>(`/api/charts/${id}`)
}
