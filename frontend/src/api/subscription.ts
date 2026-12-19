/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
import request from './request'

export interface Subscription {
  id?: number
  userId?: number
  reportId: number
  reportName?: string
  reportCode?: string
  name?: string
  frequency: 'daily' | 'weekly' | 'monthly'
  runHour: number
  params?: Record<string, any>
  channels: string  // inbox,email
  email?: string
  attachFormat?: 'xlsx' | 'pdf' | 'none'
  status?: number
  nextRunAt?: string
  lastRunAt?: string
  lastStatus?: string
  lastError?: string
  createdAt?: string
  updatedAt?: string
}

export const subscriptionApi = {
  page: (p: { pageNum: number; pageSize: number; keyword?: string; status?: number }) =>
    request.get<any, any>('/api/subscriptions', { params: p }),
  get: (id: number) => request.get<Subscription, any>(`/api/subscriptions/${id}`),
  create: (s: Subscription) => request.post<number, any>('/api/subscriptions', s),
  update: (id: number, s: Subscription) => request.put<void, any>(`/api/subscriptions/${id}`, s),
  remove: (id: number) => request.delete<void, any>(`/api/subscriptions/${id}`),
  status: (id: number, status: number) =>
    request.put<void, any>(`/api/subscriptions/${id}/status`, null, { params: { status } }),
  trigger: (id: number) => request.post<void, any>(`/api/subscriptions/${id}/trigger`)
}
