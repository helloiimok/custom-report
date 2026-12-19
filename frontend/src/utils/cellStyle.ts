/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
import type { CellStyleDef, CellStyles } from '@/api/cellStyle'

/**
 * 条件样式前端渲染 (设计决策1: 前端零求值)
 * - 按上下文 key 注册 styleDefs (main/sub-3/widget-7...), 单一 <style> 汇总,
 *   class = cr-cs-{safeKey}-{n} —— 解决 Dashboard 多 widget 不同报表的命名空间冲突
 * - cellStyles O(1) 索引化: {列key → {行下标 → defIdx}}
 * - cell-class-name 查表返回 class; 前端从不求值表达式
 */

const STYLE_TAG_ID = 'cr-cell-styles'
/** context key → defs (注册表, 变更才重绘) */
const registry = new Map<string, CellStyleDef[]>()
let renderedJson = ''

function safeKey(key: string): string {
  return key.replace(/[^a-zA-Z0-9_-]/g, '-')
}

function render() {
  if (typeof document === 'undefined') return
  const json = JSON.stringify([...registry.entries()])
  if (json === renderedJson) return
  renderedJson = json
  let el = document.getElementById(STYLE_TAG_ID) as HTMLStyleElement | null
  if (!el) {
    el = document.createElement('style')
    el.id = STYLE_TAG_ID
    document.head.appendChild(el)
  }
  const rules: string[] = []
  for (const [key, defs] of registry) {
    const sk = safeKey(key)
    defs.forEach((d, i) => {
      const parts: string[] = []
      if (d.color) parts.push(`color:${d.color}`)
      if (d.background) parts.push(`background-color:${d.background}`)
      if (d.bold) parts.push('font-weight:bold')
      if (parts.length) rules.push(`.cr-cs-${sk}-${i}{${parts.join(';')}}`)
    })
  }
  el.textContent = rules.join('\n')
}

/** 注入/刷新某上下文的样式定义 (null/空 → 清除该上下文; 幂等) */
export function applyStyleDefs(key: string, defs?: CellStyleDef[] | null): void {
  const list = defs ?? []
  if (list.length === 0) {
    if (registry.delete(key)) render()
    return
  }
  const prev = registry.get(key)
  if (prev && JSON.stringify(prev) === JSON.stringify(list)) return
  registry.set(key, list)
  render()
}

/** 页面切换/报表重查时清除全部 (可选; 不调用则按 key 覆盖) */
export function clearAllStyleDefs(): void {
  if (registry.size) {
    registry.clear()
    renderedJson = ''
    applyStyleDefs('__empty__', null) // 触发清 tag
    registry.clear()
  }
}

/** 稀疏列式 → O(1) 查表结构 */
export type StyleIndex = Map<string, Map<number, number>>

export function buildStyleIndex(cells?: CellStyles | null): StyleIndex {
  const index: StyleIndex = new Map()
  if (!cells) return index
  for (const [colKey, hits] of Object.entries(cells)) {
    const byRow = new Map<number, number>()
    for (const [row, def] of hits) byRow.set(row, def)
    index.set(colKey, byRow)
  }
  return index
}

/** 取 EP 内部 column 的字段名: 老 Element 血统用 property, 部分路径为 prop */
export function colKeyOf(column: any): string | null {
  return column?.prop ?? column?.property ?? null
}

/** 某格命中的 class, 未命中返回 '' */
export function cellStyleClass(
  key: string,
  index: StyleIndex,
  colKey?: string | null,
  srcRowIdx?: number
): string {
  if (!colKey || srcRowIdx === undefined || srcRowIdx === null || srcRowIdx < 0) return ''
  const def = index.get(colKey)?.get(srcRowIdx)
  return def === undefined ? '' : `cr-cs-${safeKey(key)}-${def}`
}

/**
 * 合并批次样式 (游标分页): 行下标加偏移并入; defs 不一致时按 JSON 匹配重映射/追加。
 * 各批规则相同时 defs 完全一致 (按规则序预构建), 快路径直接偏移。
 */
export function mergeCellStyles(
  current: { defs: CellStyleDef[]; cells: CellStyles } | null,
  incomingDefs: CellStyleDef[] | undefined,
  incomingCells: CellStyles | undefined,
  rowOffset: number
): { defs: CellStyleDef[]; cells: CellStyles } | null {
  if (!incomingDefs && !incomingCells) return current
  const inDefs = incomingDefs ?? []
  const inCells = incomingCells ?? {}

  if (!current) {
    return { defs: inDefs, cells: offsetCells(inCells, rowOffset) }
  }

  if (JSON.stringify(current.defs) === JSON.stringify(inDefs)) {
    const cells: CellStyles = { ...current.cells }
    for (const [col, hits] of Object.entries(inCells)) {
      const list = cells[col] ?? []
      cells[col] = list.concat(hits.map(([r, d]) => [r + rowOffset, d]))
    }
    return { defs: current.defs, cells }
  }

  const base = current.defs
  const remap = inDefs.map(d => {
    const found = base.findIndex(x => JSON.stringify(x) === JSON.stringify(d))
    if (found >= 0) return found
    base.push(d)
    return base.length - 1
  })
  const cells: CellStyles = { ...current.cells }
  for (const [col, hits] of Object.entries(inCells)) {
    const list = cells[col] ?? []
    for (const [r, d] of hits) list.push([r + rowOffset, remap[d] ?? d])
    cells[col] = list
  }
  return { defs: base, cells }
}

function offsetCells(cells: CellStyles, rowOffset: number): CellStyles {
  const out: CellStyles = {}
  for (const [col, hits] of Object.entries(cells)) {
    out[col] = hits.map(([r, d]) => [r + rowOffset, d])
  }
  return out
}
