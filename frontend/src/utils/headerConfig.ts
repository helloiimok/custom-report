/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
// 报表表头显示配置
// 支持两种存储方式：
// 1. 数据库存储（推荐）- 通过 API 读写，支持多人共享
// 2. localStorage 备份 - 离线时使用，作为降级方案

import { headerConfigApi, type ReportHeaderConfigItem } from '@/api/headerConfig'

export interface HeaderNode {
  /** 前端生成的唯一 key（用于树关联，与后端无关） */
  key: string
  /** SQL 结果列名；空表示这是一个纯分组节点（不映射到数据列） */
  columnName: string
  /** 表头显示文字 */
  label: string
  /** 父级节点的 key；空表示顶级 */
  parentKey?: string
  /** 层级，0=顶级 */
  level: number
  /** 是否显示（false=隐藏） */
  isVisible?: boolean
  /** 树形子节点（仅 buildHeaderTree 返回时填充） */
  children?: HeaderNode[]
}

const PREFIX = 'cr_report_header_'

/**
 * 从数据库加载表头配置（推荐方式）
 */
export async function loadHeaderConfigFromDb(reportId: number | string): Promise<HeaderNode[]> {
  if (reportId == null) return []
  try {
    const resp: any = await headerConfigApi.getByReportId(Number(reportId))
    const items: ReportHeaderConfigItem[] = resp.data || []
    if (items.length === 0) return []
    
    // 1. 收集所有唯一的分组名称，构建分组节点
    //    DB 只存叶子节点，分组信息藏在 groupName/parentGroupName 字段
    const groupMap = new Map<string, { key: string; label: string; parentKey?: string }>()
    
    for (const item of items) {
      // 从叶子节点的 groupName 推导出分组节点
      if (item.groupName && !groupMap.has(item.groupName)) {
        const groupKey = `group_${item.groupName}`
        // 防止自引用：parentGroupName 与 groupName 相同时，parentKey 设为 undefined
        const parentGroupName = (item.parentGroupName && item.parentGroupName !== item.groupName) 
          ? item.parentGroupName : undefined
        groupMap.set(item.groupName, {
          key: groupKey,
          label: item.groupName,
          parentKey: parentGroupName ? `group_${parentGroupName}` : undefined
        })
      }
      // parentGroupName 也是一个分组节点（可能是更高层的）
      if (item.parentGroupName && item.parentGroupName !== item.groupName && !groupMap.has(item.parentGroupName)) {
        const parentGroupKey = `group_${item.parentGroupName}`
        groupMap.set(item.parentGroupName, {
          key: parentGroupKey,
          label: item.parentGroupName,
          parentKey: undefined
        })
      }
    }
    
    // 2. 构建完整的 HeaderNode 列表（分组节点 + 叶子节点）
    const groupNodes: HeaderNode[] = Array.from(groupMap.values()).map(g => ({
      key: g.key,
      columnName: '',
      label: g.label,
      parentKey: g.parentKey,
      level: 0,
      isVisible: true
    }))
    
    const leafNodes: HeaderNode[] = items.map((item) => ({
      key: `h_${reportId}_${item.columnName}`,
      columnName: item.columnName,
      label: item.displayLabel || item.columnName,
      parentKey: item.parentGroupName ? `group_${item.parentGroupName}` : 
                 item.groupName ? `group_${item.groupName}` : undefined,
      level: 0,
      isVisible: item.isVisible !== false
    }))
    
    return [...groupNodes, ...leafNodes]
  } catch {
    return []
  }
}

/**
 * 保存表头配置到数据库
 */
export async function saveHeaderConfigToDb(reportId: number | string, nodes: HeaderNode[]): Promise<boolean> {
  if (reportId == null) return false
  try {
    // 将前端 HeaderNode 格式转换为数据库格式
    const items: ReportHeaderConfigItem[] = nodes
      .filter(n => n.columnName) // 只保存叶子节点（有 columnName 的）
      .map((n, index) => ({
        columnName: n.columnName,
        displayLabel: n.label,
        groupName: findGroupName(n, nodes),
        parentGroupName: findParentGroupName(n, nodes),
        isVisible: n.isVisible !== false,
        sortOrder: index
      }))
    
    await headerConfigApi.saveBatch(Number(reportId), items)
    // 同时保存到 localStorage 作为备份
    saveHeaderConfigToLocal(reportId, nodes)
    return true
  } catch {
    return false
  }
}

/**
 * 查找节点所属的分组名称
 */
function findGroupName(node: HeaderNode, allNodes: HeaderNode[]): string | undefined {
  if (!node.parentKey) return undefined
  const parent = allNodes.find(n => n.key === node.parentKey)
  if (parent && !parent.columnName) {
    return parent.label
  }
  return undefined
}

/**
 * 查找节点的父级分组名称（仅用于嵌套分组场景）
 * 顶级分组返回 undefined，嵌套分组返回上层分组的 label
 */
function findParentGroupName(node: HeaderNode, allNodes: HeaderNode[]): string | undefined {
  if (!node.parentKey) return undefined
  const parent = allNodes.find(n => n.key === node.parentKey)
  if (!parent) return undefined
  // 如果父节点是分组节点（无 columnName）
  if (!parent.columnName) {
    // 顶级分组（父分组自己没有 parentKey）→ 不应有 parentGroupName
    if (!parent.parentKey) return undefined
    // 嵌套分组 → 返回祖父分组的 label
    const grandparent = allNodes.find(n => n.key === parent.parentKey)
    if (grandparent && !grandparent.columnName) return grandparent.label
    return undefined
  }
  // 父节点是叶子节点 → 向上查找其所属分组
  return findGroupName(parent, allNodes)
}

// ========== localStorage 备份（降级方案） ==========

export function getHeaderConfig(reportId: number | string): HeaderNode[] {
  if (reportId == null) return []
  try {
    const raw = localStorage.getItem(PREFIX + reportId)
    if (!raw) return []
    const arr = JSON.parse(raw)
    return Array.isArray(arr) ? arr : []
  } catch { return [] }
}

export function saveHeaderConfigToLocal(reportId: number | string, nodes: HeaderNode[]): void {
  if (reportId == null) return
  try {
    localStorage.setItem(PREFIX + reportId, JSON.stringify(nodes))
  } catch { /* 忽略 */ }
}

export function clearHeaderConfig(reportId: number | string): void {
  if (reportId == null) return
  try { localStorage.removeItem(PREFIX + reportId) } catch { /* */ }
}

/** 生成前端唯一 key */
let _seq = 0
export function nextHeaderKey(): string {
  _seq += 1
  return 'h_' + Date.now() + '_' + _seq
}

/**
 * 扁平节点 → 树形结构（带 children）
 * 同时计算每个节点的 level（树的实际深度）
 */
export function buildHeaderTree(flat: HeaderNode[]): HeaderNode[] {
  const map = new Map<string, HeaderNode & { children?: HeaderNode[] }>()
  flat.forEach(n => map.set(n.key, { ...n, children: [] }))
  const roots: (HeaderNode & { children?: HeaderNode[] })[] = []
  for (const n of flat) {
    const node = map.get(n.key)!
    if (n.parentKey && map.has(n.parentKey)) {
      map.get(n.parentKey)!.children!.push(node)
    } else {
      roots.push(node)
    }
  }
  // 计算层级
  const setLevel = (nodes: any[], lvl: number) => {
    for (const n of nodes) {
      n.level = lvl
      if (n.children && n.children.length) setLevel(n.children, lvl + 1)
    }
  }
  setLevel(roots, 0)
  return roots
}

/**
 * 收集所有非空 columnName（即叶子列），按父级→子级顺序，
 * 顶层无 columnName 的分组节点不计入。
 */
export function leafColumns(flat: HeaderNode[]): string[] {
  return flat.filter(n => n.columnName).map(n => n.columnName)
}

/**
 * 根据 headerConfig 过滤并重排 ExecutionResult 的列。
 * - 不在配置中的列：不显示（隐藏）
 * - 在配置中的列：按配置顺序返回
 * - isVisible=false 的列：隐藏
 * - 配置为空：保持原列顺序原样
 */
export function applyHeaderConfig<T extends { key: string; label: string }>(
  columns: T[],
  flat: HeaderNode[]
): T[] {
  if (flat.length === 0) return columns
  const leaves = flat.filter(n => n.columnName)
  if (leaves.length === 0) return columns
  // 用列名 → 新 label 映射
  const colKeyToLabel = new Map<string, string>()
  for (const n of leaves) {
    // 找该列名对应的节点
    const found = columns.find(c => c.key === n.columnName)
    if (found) colKeyToLabel.set(n.columnName, n.label || found.label)
  }
  // 按配置顺序输出（只输出 isVisible !== false 的列）
  const result: T[] = []
  const seen = new Set<string>()
  for (const n of leaves) {
    // 跳过 isVisible === false 的列
    if (n.isVisible === false) continue
    const c = columns.find(x => x.key === n.columnName)
    if (c) {
      result.push({ ...c, label: colKeyToLabel.get(n.columnName) || c.label } as T)
      seen.add(n.columnName)
    }
  }
  // 配置没列名但 SQL 返回了新列？不输出（按"只显示配置里的"语义）
  return result
}
