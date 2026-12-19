/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
import request from './request'

export interface ReportHeaderConfigItem {
  id?: number
  reportId?: number
  columnName: string
  displayLabel?: string
  groupName?: string
  parentGroupName?: string
  isVisible?: boolean
  sortOrder?: number
}

export const headerConfigApi = {
  /** 获取报表的表头配置 */
  getByReportId: (reportId: number) =>
    request.get<ReportHeaderConfigItem[], any>(`/api/v1/report-header-configs/report/${reportId}`),
  
  /** 批量保存表头配置 */
  saveBatch: (reportId: number, configs: ReportHeaderConfigItem[]) =>
    request.post<any, any>(`/api/v1/report-header-configs/report/${reportId}`, configs),
  
  /** 删除报表的表头配置 */
  deleteByReportId: (reportId: number) =>
    request.delete<any, any>(`/api/v1/report-header-configs/report/${reportId}`)
}
