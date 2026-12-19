/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
import request from './request'

export interface DatasetField {
  id?: number
  datasetId?: number
  fieldName: string
  fieldLabel?: string
  fieldType: string
  isDimension?: boolean
  isMeasure?: boolean
  isFilterable?: boolean
  maskRule?: string
  sortOrder?: number
}

export interface Dataset {
  id?: number
  name: string
  code: string
  datasourceId?: number
  sqlTemplate: string
  description?: string
  ownerId?: number
  status?: number
  versionNo?: number
  createdAt?: string
  updatedAt?: string
  fields?: DatasetField[]
}

export interface Metric {
  id?: number
  datasetId: number
  datasetName?: string
  name: string
  code: string
  expression: string
  aggregation?: string
  formatPattern?: string
  description?: string
  ownerId?: number
  status?: number
  versionNo?: number
  createdAt?: string
  updatedAt?: string
}

export interface DataScopeRule {
  id?: number
  datasetId?: number
  roleId?: number | null
  roleName?: string
  logicOp?: string
  fieldName: string
  operator: string
  valueExpr: string
  description?: string
  createdAt?: string
  updatedAt?: string
}

export const datasetApi = {
  page: (params: { pageNum: number; pageSize: number; keyword?: string; status?: number }) =>
    request.get('/api/datasets', { params }),
  get: (id: number) => request.get(`/api/datasets/${id}`),
  create: (data: Dataset) => request.post('/api/datasets', data),
  update: (id: number, data: Dataset) => request.put(`/api/datasets/${id}`, data),
  remove: (id: number) => request.delete(`/api/datasets/${id}`),
  discoverFields: (id: number) => request.post(`/api/datasets/${id}/discover-fields`),
  // 行级数据权限规则
  listScopeRules: (id: number) => request.get(`/api/datasets/${id}/scope-rules`),
  createScopeRule: (id: number, data: { fieldName: string; operator: string; valueExpr: string; description?: string }) =>
    request.post(`/api/datasets/${id}/scope-rules`, data),
  updateScopeRule: (datasetId: number, ruleId: number, data: { fieldName: string; operator: string; valueExpr: string; description?: string }) =>
    request.put(`/api/datasets/${datasetId}/scope-rules/${ruleId}`, data),
  deleteScopeRule: (datasetId: number, ruleId: number) =>
    request.delete(`/api/datasets/${datasetId}/scope-rules/${ruleId}`),
  previewScope: (id: number) => request.post(`/api/datasets/${id}/scope-rules/preview`)
}

export const metricApi = {
  page: (params: { pageNum: number; pageSize: number; datasetId?: number; keyword?: string; status?: number }) =>
    request.get('/api/metrics', { params }),
  get: (id: number) => request.get(`/api/metrics/${id}`),
  create: (data: Metric) => request.post('/api/metrics', data),
  update: (id: number, data: Metric) => request.put(`/api/metrics/${id}`, data),
  remove: (id: number) => request.delete(`/api/metrics/${id}`)
}
