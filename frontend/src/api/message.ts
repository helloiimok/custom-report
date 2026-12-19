/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
import request from './request'

export interface SysMessage {
  id: number
  userId: number
  title: string
  content: string
  level: 'INFO' | 'WARN' | 'ERROR' | string
  category: 'SYSTEM' | 'SCHEDULE' | 'DATASOURCE' | 'REPORT' | string
  refType?: string
  refId?: number
  isRead: 0 | 1
  readAt?: string
  createdAt: string
}

export interface PageResp<T> {
  records: T[]
  total: number
  pageNum: number
  pageSize: number
}

export const messageApi = {
  page: (p: { pageNum: number; pageSize: number; isRead?: number }) =>
    request.get<PageResp<SysMessage>, any>('/api/v1/messages', { params: p }),
  unreadCount: () =>
    request.get<{ unread: number }, any>('/api/v1/messages/unread-count'),
  readAll: () => request.put<void, any>('/api/v1/messages/read-all'),
  readOne: (id: number) => request.put<void, any>(`/api/messages/${id}/read`)
}
