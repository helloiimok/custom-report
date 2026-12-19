/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
import request from './request'

/** 样式定义 (对应响应 styleDefs 元素) */
export interface CellStyleDef {
  color?: string
  background?: string
  bold?: boolean
}

/** 稀疏列式命中索引: { 列key → [[行下标, styleDefIdx], ...] } */
export type CellStyles = Record<string, number[][]>

/** 条件样式规则 (report_column_style 行) */
export interface ReportColumnStyle {
  id?: number
  reportId?: number
  /** 目标结果列 key (与执行结果列名一致) */
  targetColumn: string
  /** 条件 AST JSON (保存时解析好的统一中间表示) */
  conditionJson: string
  /** 求值顺序, 小者先, 首命中生效 */
  priority?: number
  /** 样式定义 JSON: {color, background, bold} */
  styleJson: string
  enabled?: boolean
  /** 预留: 字典级颜色复用 (本期不做) */
  dictCode?: string
  createdAt?: string
  updatedAt?: string
}

/** 校验请求: mode=expr 文本 / mode=band 单档区间 */
export interface CellStyleValidateRequest {
  mode?: 'expr' | 'band'
  text?: string
  field?: string
  low?: string
  high?: string
}

export interface CellStyleValidateResult {
  ok: boolean
  /** 后端编译出的条件 AST (JSON 字符串, 存 conditionJson 用) */
  ast: string
}

/** 样本行试算请求 (rows 为显示值) */
export interface CellStylePreviewRequest {
  columns: string[]
  rows: any[][]
  rules: Pick<ReportColumnStyle, 'targetColumn' | 'conditionJson' | 'styleJson' | 'enabled'>[]
}

export interface CellStylePreviewResult {
  styleDefs: CellStyleDef[]
  cellStyles: CellStyles
}

export const cellStyleApi = {
  list: (reportId: number) =>
    request.get<ReportColumnStyle[], any>(`/api/reports/${reportId}/cell-styles`),

  create: (reportId: number, rule: ReportColumnStyle) =>
    request.post<ReportColumnStyle, any>(`/api/reports/${reportId}/cell-styles`, rule),

  update: (reportId: number, styleId: number, rule: ReportColumnStyle) =>
    request.put<any, any>(`/api/reports/${reportId}/cell-styles/${styleId}`, rule),

  remove: (reportId: number, styleId: number) =>
    request.delete<any, any>(`/api/reports/${reportId}/cell-styles/${styleId}`),

  /** 语法校验: 失败时拦截器抛错, 错误响应 data.position 携带出错偏移量 */
  validate: (reportId: number, req: CellStyleValidateRequest) =>
    request.post<CellStyleValidateResult, any>(`/api/reports/${reportId}/cell-styles/validate`, req),

  /** 样本行试算: 同一后端引擎, 返回 {styleDefs, cellStyles} */
  preview: (reportId: number, req: CellStylePreviewRequest) =>
    request.post<CellStylePreviewResult, any>(`/api/reports/${reportId}/cell-styles/preview`, req)
}
