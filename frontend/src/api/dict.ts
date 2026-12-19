/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
import request from './request'

export interface DictType { id?: number; typeCode: string; typeName: string }
export interface DictItem { id?: number; typeCode: string; code: string; label: string; sortOrder?: number; status?: number }

export const dictApi = {
  listTypes: () => request.get<DictType[], any>('/api/v1/dict/types'),
  createType: (t: DictType) => request.post<number, any>('/api/v1/dict/types', t),
  updateType: (id: number, t: DictType) => request.put<void, any>(`/api/dict/types/${id}`, t),
  deleteType: (id: number) => request.delete<void, any>(`/api/dict/types/${id}`),
  listItems: (typeCode: string) => request.get<DictItem[], any>('/api/v1/dict/items', { params: { typeCode } }),
  createItem: (d: DictItem) => request.post<number, any>('/api/v1/dict/items', d),
  updateItem: (id: number, d: DictItem) => request.put<void, any>(`/api/dict/items/${id}`, d),
  deleteItem: (id: number) => request.delete<void, any>(`/api/dict/items/${id}`),
  active: (typeCode: string) => request.get<{ code: string; label: string }[], any>('/api/v1/dict/active', { params: { typeCode } })
}
