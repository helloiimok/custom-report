<!--
  Copyright (C) 2026 CustomReport Authors
  SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
-->
<template>
  <div class="page">
<div class="page-header">
      <div>
        <h2>审计日志</h2>
        <p class="muted">关键操作留痕，满足等保与合规要求</p>
      </div>
    </div>

        <div class="toolbar">
      <el-input v-model="filter.username" placeholder="用户名" style="width:140px" clearable @keyup.enter="reload" />
      <el-select v-model="filter.action" placeholder="操作类型" style="width:160px" clearable>
        <el-option label="报表执行" value="EXECUTE_REPORT" />
        <el-option label="登录" value="LOGIN" />
      </el-select>
      <el-select v-model="filter.status" placeholder="状态" style="width:120px" clearable>
        <el-option label="成功" :value="1" />
        <el-option label="失败" :value="0" />
      </el-select>
      <el-input v-model="filter.ip" placeholder="IP" style="width:160px" clearable @keyup.enter="reload" />
      <el-button @click="reload">查询</el-button>
    </div>

    <TableSkeleton :data="list" :loading="loading">
      <el-table-column prop="id" label="ID" width="60" />
      <el-table-column prop="username" label="用户" width="120" />
      <el-table-column prop="action" label="操作" width="140" />
      <el-table-column prop="resourceName" label="资源" min-width="180" show-overflow-tooltip />
      <el-table-column prop="ip" label="IP" width="140" />
      <el-table-column prop="durationMs" label="耗时(ms)" width="100" />
      <el-table-column label="状态" width="80">
        <template #default="{ row }">
          <el-tag :type="row.status === 1 ? 'success' : 'danger'">
            {{ row.status === 1 ? '成功' : '失败' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="createdAt" label="时间" width="160" >
        <template #default="{ row }">
          {{ formatDateTime(row.createdAt) }}
        </template>
      </el-table-column>
      <el-table-column label="请求" width="80">
        <template #default="{ row }">
          <el-button v-if="row.requestPayload" link size="small" @click="showPayload(row)">查看</el-button>
        </template>
      </el-table-column>
      <el-table-column label="错误" min-width="160" show-overflow-tooltip>
        <template #default="{ row }">
          <span v-if="row.errorMessage" style="color:#f56c6c">{{ row.errorMessage }}</span>
        </template>
      </el-table-column>
    </TableSkeleton>

    <el-pagination
      v-model:current-page="pageNum" v-model:page-size="pageSize"
      :total="total" :page-sizes="[20, 50, 100]"
      layout="total, sizes, prev, pager, next"
      style="margin-top:12px; justify-content:flex-end"
      @current-change="reload" @size-change="reload"
    />

    <el-dialog v-model="dlgVisible" title="请求详情" width="640px">
      <pre class="payload-box">{{ payloadText }}</pre>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted } from 'vue'
import { auditApi, type AuditLog } from '@/api/audit'
import TableSkeleton from '@/components/TableSkeleton.vue'

const filter = reactive({ username: '', action: '', status: undefined as number | undefined, ip: '' })
const list = ref<AuditLog[]>([])
const total = ref(0)
const pageNum = ref(1)
const pageSize = ref(20)
const loading = ref(false)
const dlgVisible = ref(false)
const payloadText = ref('')

function formatDateTime(dateStr: string | number): string {
  if (!dateStr) return '-'
  const date = new Date(typeof dateStr === 'string' ? dateStr : dateStr * 1000)
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`
}
async function reload() {
  loading.value = true
  try {
    const resp: any = await auditApi.page({
      pageNum: pageNum.value, pageSize: pageSize.value,
      username: filter.username || undefined,
      action: filter.action || undefined,
      status: filter.status,
      ip: filter.ip || undefined
    })
    list.value = resp.data.records
    total.value = resp.data.total
  } finally { loading.value = false }
}

function showPayload(row: AuditLog) {
  payloadText.value = JSON.stringify(row.requestPayload, null, 2)
  dlgVisible.value = true
}

onMounted(reload)
</script>

<style scoped>
.page-header { display:flex; align-items:center; justify-content:space-between; margin-bottom:16px; }
.muted { margin:6px 0 0; color:var(--el-text-color-secondary); font-size:13px; }
.toolbar { margin-bottom: 12px; display: flex; gap: 8px; }
.payload-box { background: #f5f7fa; padding: 12px; border-radius: 4px; font-size: 12px; max-height: 400px; overflow: auto; }
</style>
