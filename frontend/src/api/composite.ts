/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
import request from './request'
import type { ColumnMeta, ReportParam } from './report'

export interface SubReportResult {
  subReportId: number
  subReportName: string
  subReportCode: string
  success: boolean
  errorMessage?: string
  data?: {
    columns: ColumnMeta[]
    rows: any[][]
    total: number
    durationMs: number
    sql: string
  }
}

export interface ChartSeries {
  name: string
  code: string
  data: any[]
}

export interface CompareChartResult {
  xLabels: string[]
  series: ChartSeries[]
  columns?: Array<{ key: string; label: string }>
  aggregation: string
  chartType: string
}

export interface CompareChartRequest {
  params?: Record<string, any>
  xColumn: string
  yColumn: string
  aggregation?: string
  chartType?: string
}

export const compositeApi = {
  mergedParams(compositeId: number) {
    return request.get<ReportParam[]>(`/api/composite-reports/${compositeId}/merged-params`)
  },
  executeSub(compositeId: number, subReportId: number, params: Record<string, any>, maxRows?: number) {
    return request.post<SubReportResult>(`/api/composite-reports/${compositeId}/sub/${subReportId}/execute`, {
      params, maxRows
    })
  },
  executeAll(compositeId: number, params: Record<string, any>, maxRows?: number) {
    return request.post<SubReportResult[]>(`/api/composite-reports/${compositeId}/execute-all`, {
      params, maxRows
    })
  },
  compareChart(compositeId: number, req: CompareChartRequest) {
    return request.post<CompareChartResult>(`/api/composite-reports/${compositeId}/compare-chart`, req)
  }
}
