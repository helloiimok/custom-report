/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
import request from './request'

export interface ExportTask {
  id: number
  reportId: number
  reportName: string
  userId: number
  username: string
  format: string
  status: string
  rowCount: number | null
  fileName: string | null
  fileSize: number | null
  errorMsg: string | null
  progress: number
  createdAt: string
  finishedAt: string | null
}

export const exportTaskApi = {
  submit: (reportId: number, format: string, params?: Record<string, any>) =>
    request.post<any, any>(`/api/export-tasks/reports/${reportId}`, { format, params }),
  /** 支持传入自定义表头配置（多级表头/列隐藏） */
  submitBody: (reportId: number, body: { format: string; params?: Record<string, any>; headerConfig?: string }) =>
    request.post<any, any>(`/api/export-tasks/reports/${reportId}`, body),
  get: (id: number) =>
    request.get<ExportTask, any>(`/api/export-tasks/${id}`),
  page: (pageNum = 1, pageSize = 20, status?: string) =>
    request.get<any, any>('/api/v1/export-tasks', { params: { pageNum, pageSize, status } }),
  downloadUrl: (id: number) => `/api/export-tasks/${id}/download`
}