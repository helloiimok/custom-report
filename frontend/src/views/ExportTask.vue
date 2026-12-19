<!--
  Copyright (C) 2026 CustomReport Authors
  SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
-->
<template>
  <div class="page">
<div class="page-header">
      <div>
        <h2>导出任务</h2>
        <p class="muted">报表异步导出 Excel / PDF，队列调度与并发控制</p>
      </div>
    </div>

        <el-card>
      <div class="toolbar">
        <el-select v-model="filterStatus" placeholder="状态筛选" clearable style="width:140px" @change="loadList">
          <el-option label="待处理" value="pending" />
          <el-option label="执行中" value="running" />
          <el-option label="成功" value="success" />
          <el-option label="失败" value="failed" />
        </el-select>
        <el-button @click="loadList">刷新</el-button>
        <span v-if="polling" style="color:#909399;font-size:12px;margin-left:8px">有任务执行中，自动刷新中...</span>
      </div>
      <TableSkeleton :data="tasks" :loading="loading" style="margin-top:12px">
        <el-table-column type="index" label="#" width="50" />
        <el-table-column prop="reportName" label="报表" min-width="160" show-overflow-tooltip />
        <el-table-column prop="format" label="格式" width="70">
          <template #default="{ row }">
            <el-tag :type="row.format === 'pdf' ? 'warning' : 'success'" size="small">{{ row.format?.toUpperCase() }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="statusType(row.status)" size="small">{{ statusText(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="进度" width="160">
          <template #default="{ row }">
            <el-progress v-if="row.status === 'running'" :percentage="row.progress || 0" :stroke-width="14" />
            <span v-else-if="row.status === 'success'">{{ row.rowCount ?? 0 }} 行</span>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column prop="fileSize" label="文件大小" width="100">
          <template #default="{ row }">{{ row.fileSize ? formatSize(row.fileSize) : '-' }}</template>
        </el-table-column>
        <el-table-column prop="username" label="发起人" width="90" />
        <el-table-column prop="createdAt" label="创建时间" width="160">
          <template #default="{ row }">
            {{ formatDateTime(row.createdAt) }}
          </template>
        </el-table-column>
        <el-table-column label="操作" width="100" fixed="right">
          <template #default="{ row }">
            <el-button v-if="row.status === 'success'" size="small" type="primary" @click="download(row as any)">下载</el-button>
            <el-tooltip v-else-if="row.status === 'failed'" :content="row.errorMsg || '失败'" placement="top">
              <el-button size="small" type="danger" disabled>失败</el-button>
            </el-tooltip>
            <span v-else>-</span>
          </template>
        </el-table-column>
      </TableSkeleton>
      <el-pagination
        v-model:current-page="pageNum" v-model:page-size="pageSize"
        :total="total" :page-sizes="[20, 50, 100]"
        layout="total, sizes, prev, pager, next" style="margin-top:12px; justify-content:flex-end"
        @current-change="loadList" @size-change="loadList" />
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted, onUnmounted } from 'vue'
import { ElMessage } from 'element-plus'
import { exportTaskApi, type ExportTask } from '@/api/exportTask'
import { storage } from '@/utils/storage'
import { useRoute, useRouter } from 'vue-router'
import TableSkeleton from '@/components/TableSkeleton.vue'

const route = useRoute()
const router = useRouter()

const tasks = ref<ExportTask[]>([])
const loading = ref(false)
const pageNum = ref(1)
const pageSize = ref(20)
const total = ref(0)
const filterStatus = ref('')
const polling = ref(false)
// 使用 localStorage 持久化已下载的 taskId，避免切换菜单后重复触发
function getDownloadedIds(): Set<number> {
  try {
    const raw = localStorage.getItem('export_downloaded_ids') || '[]'
    return new Set(JSON.parse(raw))
  } catch { return new Set() }
}
function saveDownloadedIds(ids: Set<number>) {
  localStorage.setItem('export_downloaded_ids', JSON.stringify([...ids]))
}
const downloadedIds = ref<Set<number>>(getDownloadedIds())
let timer: ReturnType<typeof setInterval> | null = null

async function loadList() {
  loading.value = true
  try {
    const resp: any = await exportTaskApi.page(pageNum.value, pageSize.value, filterStatus.value || undefined)
    tasks.value = resp.data?.records || []
    total.value = resp.data?.total || 0

    // 检查是否有正在观察的任务刚刚完成（自动下载，仅首次）
    const taskId = route.query.taskId ? Number(route.query.taskId) : null
    if (taskId && !downloadedIds.value.has(taskId)) {
      const task = tasks.value.find(t => t.id === taskId)
      if (task?.status === 'success') {
        downloadedIds.value.add(taskId)
        saveDownloadedIds(downloadedIds.value)
        download(task)
        ElMessage.success('导出完成，文件已自动下载')
        // 清除 URL 中的 taskId，避免切换菜单后重复触发
        router.replace({ name: 'export-tasks' })
      }
    }

    // 如果有 pending/running 任务, 开启轮询
    const hasActive = tasks.value.some(t => t.status === 'pending' || t.status === 'running')
    if (hasActive && !polling.value) {
      polling.value = true
      timer = setInterval(loadList, 3000)
    } else if (!hasActive && polling.value) {
      stopPolling()
    }
  } catch { /* 拦截器已弹错 */ }
  finally { loading.value = false }
}

function stopPolling() {
  if (timer) { clearInterval(timer); timer = null }
  polling.value = false
}

function download(row: ExportTask) {
  const token = storage.getToken() || ''
  const url = exportTaskApi.downloadUrl(row.id)
  fetch(url, { headers: { Authorization: `Bearer ${token}` } })
    .then(async (resp) => {
      if (!resp.ok) throw new Error('下载失败')
      const blob = await resp.blob()
      const a = document.createElement('a')
      a.href = URL.createObjectURL(blob)
      a.download = row.fileName || `export_${row.id}.${row.format}`
      a.click()
      URL.revokeObjectURL(a.href)
    })
    .catch((e) => ElMessage.error(e.message))
}

function statusType(s: string): 'info' | 'success' | 'warning' | 'danger' | 'primary' {
  return ({ pending: 'info', running: 'warning', success: 'success', failed: 'danger' } as const)[s] || 'info'
}
function statusText(s: string) {
  return { pending: '待处理', running: '执行中', success: '成功', failed: '失败' }[s] || s
}
function formatSize(bytes: number) {
  if (bytes < 1024) return bytes + ' B'
  if (bytes < 1048576) return (bytes / 1024).toFixed(1) + ' KB'
  return (bytes / 1048576).toFixed(1) + ' MB'
}

function formatDateTime(dateStr: string | number): string {
  if (!dateStr) return '-'
  const date = new Date(typeof dateStr === 'string' ? dateStr : dateStr * 1000)
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`
}

onMounted(() => {
  loadList()
})
onUnmounted(stopPolling)
</script>

<style scoped>
.page-header { display:flex; align-items:center; justify-content:space-between; margin-bottom:16px; }
.muted { margin:6px 0 0; color:var(--el-text-color-secondary); font-size:13px; }
.toolbar { display: flex; align-items: center; gap: 8px; }
</style>
