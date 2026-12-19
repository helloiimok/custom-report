/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
import request from './request'
import type { ColumnMaskItem } from './mask'

export interface ReportParam {
  id?: number
  paramName: string
  paramLabel: string
  paramType: string
  isRequired?: boolean
  defaultValue?: string
  dictType?: string
  sortOrder?: number
  validationRegex?: string
  dictCode?: string         // 关联动态字典编码 (M8)
  manualOptions?: string | any[]  // 手动配置下拉 JSON 字符串 (M8)
  allowUrlPreset?: boolean  // M9: 是否允许外部预填
  urlLocked?: boolean       // M9: 外部预填后用户不可改
}

export interface SubReportRef {
  id?: number
  subReportId: number
  subReportName?: string
  subReportCode?: string
  sortOrder?: number
}

export interface Report {
  id?: number
  categoryId?: number
  datasourceId: number
  code?: string
  name: string
  description?: string
  isComposite?: boolean
  sqlTemplate?: string
  status?: number
  params?: ReportParam[]
  subReports?: SubReportRef[]
  subReportIds?: number[]
  masks?: ColumnMaskItem[]
  /** 列转换配置（字典映射 + 日期格式化） */
  columnDicts?: { columnName: string; dictCode?: string; dateFormat?: string }[]
  /** Phase 2c: 数据集模式 */
  datasetId?: number | null
  metricIds?: string
  sourceMode?: string
}

export interface ColumnMeta { key: string; label: string; type: string }
export interface ExecuteResult {
  columns: ColumnMeta[]
  rows: any[][]
  total: number
  durationMs: number
  sql: string
  reportInfo: any
  hasMore?: boolean
  /** 条件样式: 样式定义(去重); 无规则时字段缺省 */
  styleDefs?: import('./cellStyle').CellStyleDef[]
  /** 条件样式: 稀疏列式命中索引 {列key → [[行下标, defIdx], ...]} */
  cellStyles?: import('./cellStyle').CellStyles
}

/** 任务 add-custom-result-filter: 用户自定义筛选单条条件 */
export interface FilterCondition {
  field: string
  /** 允许的操作符: = != LIKE > < IN IS NULL IS NOT NULL */
  op: '=' | '!=' | 'LIKE' | '>' | '<' | 'IN' | 'IS NULL' | 'IS NOT NULL'
  value?: string
}

export const reportApi = {
  page: (params: { pageNum: number; pageSize: number; keyword?: string; categoryId?: number }) =>
    request.get('/api/v1/reports', { params }),
  get: (id: number) => request.get(`/api/reports/${id}`),
  create: (data: Report) => request.post('/api/v1/reports', data),
  update: (id: number, data: Report) => request.put(`/api/reports/${id}`, data),
  remove: (id: number) => request.delete(`/api/reports/${id}`),
  execute: (id: number, params: Record<string, any>, offset?: number, maxRows?: number, filters?: FilterCondition[], filterLogic?: 'AND' | 'OR') =>
    request.post<ExecuteResult, any>(`/api/reports/${id}/execute`, { params, offset, maxRows, filters, filterLogic }),
  listSubReports: (id: number) => request.get<SubReportRef[], any>(`/api/reports/${id}/sub-reports`),
  setSubReports: (id: number, ids: number[]) => request.put<SubReportRef[], any>(`/api/reports/${id}/sub-reports`, ids),
  previewSql: (id: number, params: Record<string, any>) =>
    request.post<any, any>(`/api/reports/${id}/preview-sql`, { params }),
  /** 导出报表定义（JSON） */
  exportDefinition: (id: number) => request.get<any, any>(`/api/reports/${id}/export-definition`),
  /** 导入报表定义（JSON） */
  importDefinition: (data: any) => request.post<any, any>(`/api/reports/import-definition`, data),
  /** 预览导入差异（不实际导入） */
  previewImportDefinition: (data: any) => request.post<any, any>('/api/reports/import-definition/preview', data),
  /** 列转换配置 */
  listColumnDicts: (id: number) => request.get<any, any>(`/api/reports/${id}/column-dicts`),
  saveColumnDicts: (id: number, items: any[]) => request.put<any, any>(`/api/reports/${id}/column-dicts`, items)
}

