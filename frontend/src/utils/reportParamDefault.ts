/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */

/**
 * 报表参数默认值录入的纯逻辑。
 *
 * <p>这些判断原本内联在 `Report.vue` 里，导致「手写下拉选项」与「级联字典」两条分支
 * 只能靠人工点界面来验证，换个环境就验不了、也没有回归保护。抽出来之后可以直接单测。</p>
 */

export interface ManualOption {
  value: unknown
  label: string
}

export interface ParamDictMeta {
  /** 级联字典的取值是路径数组，String 字段存不下，因此不支持选默认值 */
  cascaderMode?: boolean
  [key: string]: unknown
}

/**
 * 解析参数的手写下拉选项。
 *
 * <p>后端把 `manualOptions` 存成 JSON 字符串，也可能已被上层解析成数组，
 * 两种形态都要接住；非法 JSON 或非数组一律当作「没有选项」，而不是抛错，
 * 避免一条脏配置把整个参数行渲染打断。</p>
 */
export function parseManualOptions(raw: unknown): ManualOption[] {
  if (!raw) return []
  if (Array.isArray(raw)) return raw as ManualOption[]
  if (typeof raw === 'string') {
    try {
      const parsed = JSON.parse(raw)
      return Array.isArray(parsed) ? (parsed as ManualOption[]) : []
    } catch {
      return []
    }
  }
  return []
}

/** 字典元数据是否就绪：未就绪时不渲染字典控件，避免级联字典先渲染再切回文本。 */
export function isDictMetaReady(meta: ParamDictMeta | null | undefined): boolean {
  return !!meta && typeof meta === 'object'
}

/** 是否为级联字典：级联字典只保留文本录入，不提供默认值下拉。 */
export function isCascaderDictMeta(meta: ParamDictMeta | null | undefined): boolean {
  return !!meta && meta.cascaderMode === true
}

/**
 * 判断参数行的默认值单元格该用哪种控件。
 *
 * <p>`null` 表示走默认的文本输入框。判定顺序即模板中的 v-if 顺序，
 * 抽成函数是为了让「字典/级联/手写选项」三者的优先级有唯一真源。</p>
 */
export function resolveParamDefaultControl(
  row: { paramType?: string; dictCode?: string; manualOptions?: unknown } | null | undefined,
  meta: ParamDictMeta | null | undefined
): 'dict' | 'cascader' | 'manual' | null {
  if (!row || row.paramType !== 'select') return null
  if (row.dictCode) {
    if (!isDictMetaReady(meta)) return null
    return isCascaderDictMeta(meta) ? 'cascader' : 'dict'
  }
  return parseManualOptions(row.manualOptions).length > 0 ? 'manual' : null
}
