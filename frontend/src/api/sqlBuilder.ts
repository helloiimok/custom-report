/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
import request from './request'

export interface TableInfo {
  name: string
  schema?: string
  type: 'TABLE' | 'VIEW' | string
  remark?: string
}

export interface ColumnInfo {
  name: string
  type: string
  size?: number
  nullable?: boolean
  remark?: string
  isPrimaryKey?: boolean
  defaultValue?: string
}

/** 可视化构造的中间结构 - 提交到 Report 时会拼成 SQL */
export interface SelectItem {
  id: string
  table: string
  column: string
  alias?: string
  aggregate?: '' | 'COUNT' | 'SUM' | 'AVG' | 'MIN' | 'MAX'
}
export type WhereOp = '=' | '!=' | '>' | '<' | '>=' | '<=' | 'LIKE' | 'NOT LIKE' | 'IN' | 'NOT IN' | 'IS NULL' | 'IS NOT NULL'
export interface WhereItem {
  id: string
  table: string
  column: string
  op: WhereOp
  value: string  // 如果以 #{} 包裹则视为参数, 自动加入 params
  connector?: 'AND' | 'OR'
}
export interface GroupItem {
  id: string
  table: string
  column: string
}
export interface OrderItem {
  id: string
  table: string
  column: string
  dir: 'ASC' | 'DESC'
}

export const sqlBuilderApi = {
  listTables: (dsId: number, keyword?: string) =>
    request.get<TableInfo[], any>(`/api/datasources/${dsId}/metadata/tables`, { params: { keyword } }),
  listColumns: (dsId: number, table: string) =>
    request.get<ColumnInfo[], any>(`/api/datasources/${dsId}/metadata/columns`, { params: { table } }),
  preview: (dsId: number, sql: string, params: Record<string, unknown> = {}, maxRows = 100) =>
    request.post<SqlPreviewResult, any>(`/api/datasources/${dsId}/sql-preview`, { sql, params, maxRows })
}

export interface SqlPreviewResult {
  columns: { key: string; label: string; type: string }[]
  rows: unknown[][]
  total: number
  durationMs: number
}
