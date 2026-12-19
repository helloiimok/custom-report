/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
import request from './request'

/** 脱敏类型枚举, 与后端 common/MaskType 保持一致 */
export type MaskType =
  | 'NONE' | 'MOBILE' | 'IDCARD' | 'BANKCARD'
  | 'NAME'  | 'EMAIL'  | 'ALL'     | 'CUSTOM'

export const MASK_TYPE_OPTIONS = [
  { value: 'NONE',     label: '不脱敏' },
  { value: 'MOBILE',   label: '手机号 (138****1234)' },
  { value: 'IDCARD',   label: '身份证 (前 6 后 4)' },
  { value: 'BANKCARD', label: '银行卡 (6222 **** **** 1234)' },
  { value: 'NAME',     label: '姓名 (张*)' },
  { value: 'EMAIL',    label: '邮箱 (a***@x.com)' },
  { value: 'ALL',      label: '全隐藏 (******)' },
  { value: 'CUSTOM',   label: '自定义 (按规则)' }
]

export interface ColumnMaskItem {
  columnName: string
  maskType: string
  maskRule?: string
  sortOrder?: number
}

export const maskApi = {
  list(reportId: number) {
    return request.get('/api/reports/' + reportId + '/masks')
  },
  save(reportId: number, items: ColumnMaskItem[]) {
    return request.put('/api/reports/' + reportId + '/masks', items)
  }
}
