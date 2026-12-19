<!--
  Copyright (C) 2026 CustomReport Authors
  SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
-->
<template>
  <div class="page">
    <div class="page-header">
      <div>
        <h2>数据看板</h2>
        <p class="muted">组合多个报表和图表，形成可复用的分析看板</p>
      </div>
      <el-button type="primary" @click="router.push('/dashboards/new')">新建看板</el-button>
    </div>

    <el-card shadow="never" class="filter-card">
      <el-form inline>
        <el-form-item label="关键词">
          <el-input v-model="keyword" clearable placeholder="名称/编码" @keyup.enter="load" />
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="status" clearable placeholder="全部" style="width: 120px">
            <el-option label="启用" :value="1" />
            <el-option label="停用" :value="0" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="load">查询</el-button>
          <el-button @click="reset">重置</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card shadow="never">
      <el-table v-loading="loading" :data="rows" stripe>
        <el-table-column prop="name" label="名称" min-width="180" show-overflow-tooltip />
        <el-table-column prop="code" label="编码" min-width="160" show-overflow-tooltip />
        <el-table-column prop="versionNo" label="版本" width="80" />
        <el-table-column prop="status" label="状态" width="90">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'info'">
              {{ row.status === 1 ? '启用' : '停用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="updatedAt" label="更新时间" width="180" />
        <el-table-column label="操作" width="380" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="view(row.id)">查看</el-button>
            <el-button link type="primary" @click="edit(row.id)">编辑</el-button>
            <el-button link type="success" @click="copy(row)">复制</el-button>
            <el-button link type="info" @click="openPublishLog(row)">发布历史</el-button>
            <el-button link type="danger" @click="remove(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
      <div class="pagination">
        <el-pagination
          v-model:current-page="pageNum"
          v-model:page-size="pageSize"
          :total="total"
          layout="total, sizes, prev, pager, next"
          @current-change="load"
          @size-change="load"
        />
      </div>
    </el-card>

    <!-- 发布历史 -->
    <el-dialog v-model="publishLogVisible" title="发布历史" width="760px">
      <el-table :data="publishLogs" size="small" border v-loading="publishLogLoading">
        <el-table-column prop="action" label="动作" width="90" />
        <el-table-column label="状态变更" width="180">
          <template #default="{ row }">
            <el-tag size="small" type="info">{{ row.fromStatusLabel }}</el-tag>
            <span style="margin:0 4px">-></span>
            <el-tag size="small" :type="row.toStatus === 1 ? 'success' : 'danger'">{{ row.toStatusLabel }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="createdByName" label="操作人" width="100" />
        <el-table-column prop="createdAt" label="时间" width="160" />
        <el-table-column prop="remark" label="备注" show-overflow-tooltip />
        <el-table-column label="操作" width="80" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="rollbackPublish(row)">回滚</el-button>
          </template>
        </el-table-column>
      </el-table>
      <template #footer>
        <el-button @click="publishLogVisible = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { dashboardApi, type Dashboard } from '@/api/dashboard'
import { publishApi } from '@/api/publish'

const router = useRouter()
const loading = ref(false)
const rows = ref<Dashboard[]>([])
const keyword = ref('')
const status = ref<number | undefined>(undefined)
const pageNum = ref(1)
const pageSize = ref(20)
const total = ref(0)

function unwrap<T = any>(resp: any): T {
  return (resp?.data ?? resp) as T
}

async function load() {
  loading.value = true
  try {
    const resp: any = await dashboardApi.page({
      pageNum: pageNum.value,
      pageSize: pageSize.value,
      keyword: keyword.value || undefined,
      status: status.value
    })
    const result = unwrap<any>(resp)
    rows.value = result?.records || []
    total.value = result?.total || 0
  } finally {
    loading.value = false
  }
}

function reset() {
  keyword.value = ''
  status.value = undefined
  pageNum.value = 1
  load()
}

function view(id?: number) {
  if (id) router.push(`/dashboards/view/${id}`)
}

function edit(id?: number) {
  if (id) router.push(`/dashboards/edit/${id}`)
}

async function copy(row: any) {
  try {
    const name = `${row.name} - 副本`
    const resp: any = await dashboardApi.copy(row.id!, { name })
    const id = unwrap<number>(resp)
    ElMessage.success('看板已复制')
    await load()
    if (id) router.push(`/dashboards/edit/${id}`)
  } catch { /* request interceptor displays error */ }
}

async function remove(row: any) {
  try {
    await ElMessageBox.confirm(`确定删除看板“${row.name}”吗？`, '删除确认', { type: 'warning' })
    await dashboardApi.remove(row.id!)
    ElMessage.success('删除成功')
    await load()
  } catch (error: any) {
    if (error !== 'cancel' && error !== 'close') throw error
  }
}

// 发布历史
const publishLogVisible = ref(false)
const publishLogDashboardId = ref(0)
const publishLogs = ref<any[]>([])
const publishLogLoading = ref(false)

async function openPublishLog(row: any) {
  publishLogDashboardId.value = row.id!
  publishLogVisible.value = true
  publishLogLoading.value = true
  try {
    const resp: any = await publishApi.dashboardLogs(row.id!)
    publishLogs.value = resp.data || []
  } catch {
    publishLogs.value = []
  } finally {
    publishLogLoading.value = false
  }
}

async function rollbackPublish(log: any) {
  try {
    await ElMessageBox.confirm(`确定回滚到「${log.toStatusLabel}」状态？`, '回滚确认', { type: 'warning' })
    await publishApi.rollbackDashboard(publishLogDashboardId.value, log.id)
    ElMessage.success('已回滚')
    await load()
    publishLogVisible.value = false
  } catch (e: any) {
    if (e !== 'cancel' && e !== 'close') throw e
  }
}

onMounted(load)
</script>

<style scoped>
.page { display: flex; flex-direction: column; gap: 16px; }
.page-header { display: flex; align-items: center; justify-content: space-between; }
h2 { margin: 0 0 6px; }
.muted { margin: 0; color: #909399; font-size: 13px; }
.filter-card :deep(.el-card__body) { padding-bottom: 2px; }
.pagination { display: flex; justify-content: flex-end; margin-top: 16px; }
</style>
