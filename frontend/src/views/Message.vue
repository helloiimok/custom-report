<!--
  Copyright (C) 2026 CustomReport Authors
  SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
-->
﻿<template>
  <div class="page">
<div class="page-header">
      <div>
        <h2>消息中心</h2>
        <p class="muted">系统通知与业务消息，未读提醒</p>
      </div>
    </div>

        <div class="toolbar">
      <el-select v-model="filter" placeholder="全部" clearable style="width:140px" @change="reload">
        <el-option label="未读" :value="0" />
        <el-option label="已读" :value="1" />
      </el-select>
      <el-button @click="reload">刷新</el-button>
      <el-button type="primary" :disabled="unread === 0" @click="markAll">全部标记已读</el-button>
      <span class="unread-hint" v-if="unread > 0">未读 {{ unread }} 条</span>
    </div>

    <TableSkeleton :data="list" :loading="loading" empty-text="暂无消息">
      <el-table-column prop="id" label="ID" width="60" />
      <el-table-column label="级别" width="80">
        <template #default="{ row }">
          <el-tag v-if="row.level === 'ERROR'" type="danger" size="small">严重</el-tag>
          <el-tag v-else-if="row.level === 'WARN'" type="warning" size="small">警告</el-tag>
          <el-tag v-else type="info" size="small">信息</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="分类" width="100">
        <template #default="{ row }">
          <el-tag size="small" effect="plain">{{ row.category }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="title" label="标题" min-width="220" show-overflow-tooltip>
        <template #default="{ row }">
          <span :class="{ bold: row.isRead === 0 }">{{ row.title }}</span>
        </template>
      </el-table-column>
      <el-table-column prop="content" label="内容" min-width="320" show-overflow-tooltip />
      <el-table-column prop="createdAt" label="时间" width="170" />
      <el-table-column label="状态" width="80">
        <template #default="{ row }">
          <el-tag v-if="row.isRead === 0" type="danger" size="small">未读</el-tag>
          <el-tag v-else type="info" size="small">已读</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="120" fixed="right">
        <template #default="{ row }">
          <el-button v-if="row.isRead === 0" size="small" link @click="markOne(row as SysMessage)">标为已读</el-button>
        </template>
      </el-table-column>
    </TableSkeleton>

    <el-pagination
      style="margin-top:16px; justify-content:flex-end; display:flex"
      v-model:current-page="pageNum"
      v-model:page-size="pageSize"
      :total="total"
      :page-sizes="[10, 20, 50]"
      layout="total, sizes, prev, pager, next"
      @current-change="reload"
      @size-change="reload"
    />
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted, onUnmounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { messageApi, type SysMessage } from '@/api/message'
import TableSkeleton from '@/components/TableSkeleton.vue'

const list = ref<SysMessage[]>([])
const loading = ref(false)
const filter = ref<number | undefined>(undefined)
const pageNum = ref(1)
const pageSize = ref(20)
const total = ref(0)
const unread = ref(0)
let timer: ReturnType<typeof setInterval> | null = null

async function reload() {
  loading.value = true
  try {
    const resp: any = await messageApi.page({
      pageNum: pageNum.value,
      pageSize: pageSize.value,
      isRead: filter.value
    })
    list.value = resp.data.records || []
    total.value = resp.data.total || 0
  } finally { loading.value = false }
}

async function refreshUnread() {
  try {
    const resp: any = await messageApi.unreadCount()
    unread.value = (resp.data?.unread) || 0
  } catch { /* 静默 */ }
}

async function markAll() {
  try {
    await ElMessageBox.confirm('确认标记所有未读消息为已读?', '提示', { type: 'warning' })
  } catch { return }
  await messageApi.readAll()
  ElMessage.success('已全部标记')
  reload()
  refreshUnread()
}

async function markOne(row: SysMessage) {
  await messageApi.readOne(row.id)
  row.isRead = 1
  refreshUnread()
}

onMounted(() => {
  reload()
  refreshUnread()
  // 30s 轮询未读数, 保持铃铛红点最新
  timer = setInterval(refreshUnread, 30000)
})

onUnmounted(() => {
  if (timer) clearInterval(timer)
})
</script>

<style scoped>
.page-header { display:flex; align-items:center; justify-content:space-between; margin-bottom:16px; }
.muted { margin:6px 0 0; color:var(--el-text-color-secondary); font-size:13px; }
.page { padding: 16px; }
.toolbar { margin-bottom: 12px; display: flex; gap: 8px; align-items: center; }
.unread-hint { color: #f56c6c; font-size: 12px; margin-left: 8px; }
.bold { font-weight: 600; color: #303133; }
</style>
