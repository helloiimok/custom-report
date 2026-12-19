/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
import request from './request'

export interface Datasource {
  id?: number
  name: string
  dbType: string       // mysql / postgresql / oracle
  jdbcUrl: string
  username: string
  password?: string    // 创建/更新时传
  maxPoolSize?: number
  testQuery?: string
  status?: number
  remark?: string
  credentialStatus?: 'READY' | 'REENTER_REQUIRED'
}

export interface DatasourceReferenceItem {
  id: number
  name: string
  code?: string
}

export interface DatasourceReferences {
  datasourceId: number
  datasetCount: number
  reportCount: number
  dictCount: number
  datasets: DatasourceReferenceItem[]
  reports: DatasourceReferenceItem[]
  dicts: DatasourceReferenceItem[]
}

export const datasourceApi = {
  page: (params: { pageNum: number; pageSize: number; keyword?: string }) =>
    request.get('/api/v1/datasources', { params }),
  listAll: () => request.get('/api/v1/datasources/all'),
  get: (id: number) => request.get(`/api/datasources/${id}`),
  create: (data: Datasource) => request.post('/api/v1/datasources', data),
  update: (id: number, data: Datasource) => request.put(`/api/datasources/${id}`, data),
  remove: (id: number) => request.delete(`/api/datasources/${id}`),
  test: (id: number) => request.post(`/api/datasources/${id}/test`),
  testNew: (data: Datasource) => request.post('/api/v1/datasources/test', data),
  references: (id: number) => request.get<DatasourceReferences, any>(`/api/datasources/${id}/references`),
  migrateAndDelete: (id: number, targetId: number, force = false) =>
    request.post<any, any>(`/api/datasources/${id}/migrate-delete`, null, { params: { targetId, force } })
}
