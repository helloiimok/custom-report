<!--
  Copyright (C) 2026 CustomReport Authors
  SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
-->
<template>
  <!-- 分组节点（有 children）：仅当有可见子节点时渲染，避免空分组列 -->
  <el-table-column v-if="hasChildren && visibleChildren.length > 0" :label="node.label" :align="'center'">
    <HeaderColumn v-for="c in visibleChildren" :key="c.key" :node="c" :columns="columns" />
  </el-table-column>
  <!-- 叶子节点且可见：渲染 el-table-column 绑定列 -->
  <el-table-column
    v-else-if="leafCol"
    :label="leafCol.label"
    :prop="leafCol.key"
    :min-width="120"
    show-overflow-tooltip
  />
</template>

<script setup lang="ts">
import { computed } from 'vue'
import type { HeaderNode } from '@/utils/headerConfig'

interface ColLike { key: string; label: string }
const props = defineProps<{
  node: HeaderNode
  columns?: ColLike[]
}>()

const hasChildren = computed(() => !!(props.node.children && props.node.children.length))

/**
 * 过滤出可见的子节点：
 * - 叶子节点：isVisible !== false 才显示
 * - 分组节点：始终保留（子节点内部的隐藏由递归 HeaderColumn 处理）
 */
const visibleChildren = computed(() => {
  return (props.node.children || []).filter(c => {
    // 叶子节点且标记为隐藏 → 过滤掉
    if ((!c.children || c.children.length === 0) && c.isVisible === false) return false
    return true
  })
})

const leafCol = computed<ColLike | null>(() => {
  if (hasChildren.value) return null
  if (!props.node.columnName) return null
  if (props.node.isVisible === false) return null
  const col = (props.columns || []).find(c => c.key === props.node.columnName)
  // 优先用配置里的 label（displayLabel），否则用 SQL 结果列的默认 label
  return {
    key: props.node.columnName,
    label: props.node.label || (col ? col.label : props.node.columnName)
  }
})
</script>

<script lang="ts">
// 递归组件必须显式声明 name
export default { name: 'HeaderColumn' }
</script>
