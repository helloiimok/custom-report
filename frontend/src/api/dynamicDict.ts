/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
import request from './request'

export interface DynamicDict {
  id?: number
  code: string
  name: string
  sourceType: 'sql' | 'manual' | 'api'
  datasourceId?: number | null
  sqlTemplate?: string
  manualOptions?: string | any[]  // JSON 字符串 或 对象数组
  cacheSeconds: number
  remoteSearch: boolean
  keywordParam: string
  treeMode: boolean
  treeIdCol: string
  treeParentCol: string
  treeLabelCol: string
  treeRootValue: string
  lazyThreshold: number
  cascaderMode: boolean   // M8 增强: true=el-cascader 级联
  apiUrl?: string         // API 模式 URL 模板
  status: number
  remark?: string
  createdAt?: string
  updatedAt?: string
}

export interface DictOption {
  value: any
  label: string
  children?: DictOption[]
  hasChildren?: boolean
  [key: string]: any
}

export const dynamicDictApi = {
  page: (pageNum = 1, pageSize = 20, keyword?: string) =>
    request.get<any, any>('/api/v1/dynamic-dicts', { params: { pageNum, pageSize, keyword } }),
  get: (id: number) => request.get<DynamicDict, any>(`/api/dynamic-dicts/${id}`),
  getByCode: (code: string) => request.get<DynamicDict, any>(`/api/dynamic-dicts/by-code/${code}`),
  create: (data: DynamicDict) => request.post<number, any>('/api/v1/dynamic-dicts', data),
  update: (id: number, data: DynamicDict) => request.put<void, any>(`/api/dynamic-dicts/${id}`, data),
  delete: (id: number) => request.delete<void, any>(`/api/dynamic-dicts/${id}`),
  options: (code: string, parentId?: any, keyword?: string, context?: string) =>
    request.get<DictOption[], any>(`/api/dynamic-dicts/${code}/options`, { params: { parentId, keyword, context } }),
  children: (code: string, parentId: any, context?: string) =>
    request.get<DictOption[], any>(`/api/dynamic-dicts/${code}/children`, { params: { parentId, context } }),
  label: (code: string, value: any, context?: string) =>
    request.get<{ value: any, label: string, fullPath?: string }, any>(`/api/dynamic-dicts/${code}/label`, { params: { value, context } })
}