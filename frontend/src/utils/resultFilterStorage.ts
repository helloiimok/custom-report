/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
/**
 * 报表结果集自定义筛选的 sessionStorage 持久化工具 (任务 add-custom-result-filter 3.1)
 *
 * <p>约束:
 * <ul>
 *   <li>sessionStorage (而非 localStorage) — 关标签即清,符合"仅当前 session"</li>
 *   <li>按报表 id 隔离:key = {@code report_<reportId>_filter}</li>
 *   <li>损坏 JSON 自动返回 null 而非抛错 (防御性)</li>
 *   <li>序列化/反序列化字节稳定 (数字保留为 JSON 数字而非字符串)</li>
 * </ul>
 */
import type { FilterCondition } from '@/api/report'

/** 单个报表的筛选值字典 */
export interface ReportFilterPayload {
  filters: FilterCondition[]
  filterLogic: 'AND' | 'OR'
}

const keyFor = (reportId: number | string | undefined | null): string | null => {
  if (reportId === undefined || reportId === null || reportId === '') return null
  return `report_${reportId}_filter`
}

function safeSession(): Storage | null {
  try {
    return typeof window !== 'undefined' ? window.sessionStorage : null
  } catch {
    return null
  }
}

/** 读取指定报表上次保存的筛选条件;不存在/损坏返回 null
 */
export function loadFilter(reportId: number | string | undefined | null): ReportFilterPayload | null {
  const k = keyFor(reportId)
  if (!k) return null
  const ss = safeSession()
  if (!ss) return null
  try {
    const raw = ss.getItem(k)
    if (!raw) return null
    const parsed = JSON.parse(raw) as ReportFilterPayload
    // 基础完整性检查:filters 应是数组,filterLogic 应是 AND/OR
    if (!parsed || !Array.isArray(parsed.filters)) return null
    if (parsed.filterLogic !== 'AND' && parsed.filterLogic !== 'OR') return null
    return parsed
  } catch {
    return null
  }
}

/** 保存筛选条件到 sessionStorage
 */
export function saveFilter(reportId: number | string | undefined | null, payload: ReportFilterPayload): void {
  const k = keyFor(reportId)
  if (!k) return
  const ss = safeSession()
  if (!ss) return
  try {
    ss.setItem(k, JSON.stringify(payload))
  } catch {
    // 配额超限等场景静默:不应阻塞主流程
  }
}

/** 清除指定报表的筛选条件
 */
export function clearFilter(reportId: number | string | undefined | null): void {
  const k = keyFor(reportId)
  if (!k) return
  const ss = safeSession()
  if (!ss) return
  try {
    ss.removeItem(k)
  } catch {
    // 静默
  }
}