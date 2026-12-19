/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
import request from './request'

export interface AuditLog {
  id?: number
  userId?: number
  username?: string
  action?: string
  resourceType?: string
  resourceId?: number
  resourceName?: string
  ip?: string
  userAgent?: string
  requestPayload?: any
  status?: number
  errorMessage?: string
  durationMs?: number
  createdAt?: string
}

export const auditApi = {
  page: (params: { pageNum: number; pageSize: number; username?: string; action?: string; status?: number; resourceType?: string; ip?: string }) =>
    request.get('/api/v1/audit-logs', { params })
}
