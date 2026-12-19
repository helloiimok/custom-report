<!--
  Copyright (C) 2026 CustomReport Authors
  SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
-->
<template>
  <div class="page">
<div class="page-header">
      <div>
        <h2>执行日志</h2>
        <p class="muted">报表执行记录、耗时与结果状态追踪</p>
      </div>
    </div>

        <el-card>
      <div class="toolbar">
        <el-input v-model="filterReportId" placeholder="报表ID" clearable style="width:120px" @change="loadList" />
        <el-select v-model="filterStatus" placeholder="状态" clearable style="width:120px" @change="loadList">
          <el-option label="成功" value="success" />
          <el-option label="失败" value="failed" />
        </el-select>
        <el-button @click="loadList">刷新</el-button>
      </div>
      <TableSkeleton :data="logs" :loading="loading" style="margin-top:12px">
        <el-table-column type="index" label="#" width="50" />
        <el-table-column prop="reportName" label="报表" min-width="140" show-overflow-tooltip />
        <el-table-column prop="status" label="状态" width="80">
          <template #default="{ row }">
            <el-tag :type="row.status === 'success' ? 'success' : 'danger'" size="small">{{ row.status === 'success' ? '成功' : '失败' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="rowCount" label="行数" width="80" />
        <el-table-column prop="durationMs" label="耗时(ms)" width="90" />
        <el-table-column prop="triggerType" label="来源" width="80" />
        <el-table-column prop="username" label="用户" width="90" />
        <el-table-column prop="ip" label="IP" width="110" />
        <el-table-column prop="executedAt" label="执行时间" width="160" />
        <el-table-column label="错误" min-width="200" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="row.errorMsg" style="color:#f56c6c">{{ row.errorMsg }}</span>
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
import { ref, onMounted } from 'vue'
import { executionLogApi, type ExecutionLog } from '@/api/executionLog'
import TableSkeleton from '@/components/TableSkeleton.vue'

const logs = ref<ExecutionLog[]>([])
const loading = ref(false)
const pageNum = ref(1)
const pageSize = ref(20)
const total = ref(0)
const filterReportId = ref('')
const filterStatus = ref('')

async function loadList() {
  loading.value = true
  try {
    const resp: any = await executionLogApi.page(
      pageNum.value, pageSize.value,
      filterReportId.value ? Number(filterReportId.value) : undefined,
      filterStatus.value || undefined
    )
    logs.value = resp.data?.records || []
    total.value = resp.data?.total || 0
  } catch { /* 拦截器已弹错 */ }
  finally { loading.value = false }
}

onMounted(loadList)
</script>

<style scoped>
.page-header { display:flex; align-items:center; justify-content:space-between; margin-bottom:16px; }
.muted { margin:6px 0 0; color:var(--el-text-color-secondary); font-size:13px; }
.toolbar { display: flex; align-items: center; gap: 8px; }
</style>