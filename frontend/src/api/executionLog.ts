/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
import request from './request'

export interface ExecutionLog {
  id: number
  reportId: number
  reportName: string | null
  userId: number | null
  username: string | null
  triggerType: string
  params: string | null
  sqlTemplate: string | null
  rowCount: number | null
  durationMs: number | null
  status: string
  errorMsg: string | null
  ip: string | null
  executedAt: string
}

export const executionLogApi = {
  page: (pageNum = 1, pageSize = 20, reportId?: number, status?: string) =>
    request.get<any, any>('/api/v1/execution-logs', { params: { pageNum, pageSize, reportId, status } })
}