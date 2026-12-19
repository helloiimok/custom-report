<!--
  Copyright (C) 2026 CustomReport Authors
  SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
-->
<template>
  <div class="page">
    <div class="toolbar">
      <el-input v-model="keyword" placeholder="搜索报表名称/编码" clearable style="width:260px" @input="onSearch" @clear="onSearch" />
      <el-button @click="reload">刷新</el-button>
      <el-button link @click="expandAll = !expandAll; toggleExpandAll()">{{ expandAll ? '全部折叠' : '全部展开' }}</el-button>
    </div>

    <el-alert type="info" :closable="false" style="margin-bottom:12px">
      按分类浏览你有权访问的报表，点击报表节点直接执行。灰色为已禁用报表。
    </el-alert>

    <el-card v-loading="loading">
      <el-tree
        ref="treeRef"
        :data="treeData"
        :props="{ label: 'name', children: 'children' }"
        node-key="key"
        :default-expand-all="expandAll"
        :filter-node-method="filterNode"
        empty-text="暂无可访问的报表"
        @node-click="onNodeClick"
      >
        <template #default="{ node, data }">
          <span class="tree-row" :class="{ disabled: data.type === 'report' && data.status === 0 }">
            <el-icon v-if="data.type !== 'report'" class="ico-folder"><Folder /></el-icon>
            <el-icon v-else class="ico-file"><Document /></el-icon>
            <span class="label">{{ node.label }}</span>
            <el-tag v-if="data.type !== 'report' && data.totalReportCount" size="small" type="info" effect="plain" style="margin-left:6px">
              {{ data.totalReportCount }}
            </el-tag>
            <el-tag v-if="data.type === 'report' && data.status === 0" size="small" type="info" effect="plain" style="margin-left:6px">禁用</el-tag>
            <el-tooltip v-if="data.type === 'report' && data.description" :content="data.description" placement="top">
              <el-icon class="ico-info"><InfoFilled /></el-icon>
            </el-tooltip>
          </span>
        </template>
      </el-tree>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted, nextTick } from 'vue'
import { useRouter } from 'vue-router'
import { Folder, Document, InfoFilled } from '@element-plus/icons-vue'
import { categoryApi, type CategoryNode } from '@/api/category'

const router = useRouter()
const treeRef = ref()
const loading = ref(false)
const keyword = ref('')
const expandAll = ref(true)

interface TreeNode {
  key: string
  name: string
  type: 'category' | 'ungrouped' | 'report'
  reportId?: number
  status?: number
  description?: string
  totalReportCount?: number
  children?: TreeNode[]
}

const treeData = ref<TreeNode[]>([])

function buildTree(nodes: CategoryNode[]): TreeNode[] {
  return nodes.map(n => {
    const children: TreeNode[] = []
    // 报表叶子排在分类子节点之前，或之后都行；这里分类在前、报表在后
    if (n.children && n.children.length) {
      children.push(...buildTree(n.children))
    }
    if (n.reports && n.reports.length) {
      for (const r of n.reports) {
        children.push({
          key: 'r-' + r.id,
          name: r.name + (r.code ? ` (${r.code})` : ''),
          type: 'report',
          reportId: r.id,
          status: r.status,
          description: r.description
        })
      }
    }
    return {
      key: 'c-' + n.id,
      name: n.name,
      type: n.type === 'ungrouped' ? 'ungrouped' : 'category',
      totalReportCount: n.totalReportCount,
      children: children.length ? children : undefined
    }
  })
}

async function reload() {
  loading.value = true
  try {
    const resp: any = await categoryApi.tree(true)
    treeData.value = buildTree(resp.data || [])
    await nextTick()
    treeRef.value?.filter(keyword.value)
  } finally { loading.value = false }
}

function onNodeClick(data: TreeNode) {
  if (data.type === 'report') {
    if (data.status === 0) return  // 禁用报表不跳转
    router.push('/reports/execute/' + data.reportId)
  }
  // 分类节点：el-tree 默认点击文本会展开/折叠，无需额外处理
}

function onSearch() {
  treeRef.value?.filter(keyword.value)
}

function filterNode(value: any, data: any) {
  if (!value) return true
  // 命中的报表节点保留，其父路径由 el-tree 自动保留（默认过滤会保留匹配节点的祖先）
  return (data.name || '').toLowerCase().includes(String(value).toLowerCase())
}

function toggleExpandAll() {
  const tree = treeRef.value
  if (!tree) return
  // 遍历所有节点展开/折叠
  const expand = expandAll.value
  const walk = (nodes: TreeNode[]) => {
    for (const n of nodes) {
      if (n.children && n.children.length) {
        const node = tree.getNode(n.key)
        if (node) node.expanded = expand
        walk(n.children)
      }
    }
  }
  walk(treeData.value)
}

onMounted(reload)
</script>

<style scoped>
.toolbar { margin-bottom: 12px; display: flex; gap: 8px; align-items: center; }
.tree-row { display: inline-flex; align-items: center; gap: 4px; }
.tree-row .label { margin-right: 4px; }
.tree-row.disabled .label { color: #c0c4cc; }
.ico-folder { color: #e6a23c; }
.ico-file { color: #409eff; }
.ico-info { color: #909399; margin-left: 2px; }
</style>
