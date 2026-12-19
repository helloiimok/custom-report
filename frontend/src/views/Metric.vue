<!--
  Copyright (C) 2026 CustomReport Authors
  SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
-->
<template>
  <div class="page">
    <div class="page-header">
      <div><h2>指标中心</h2><p class="muted">统一维护 Dataset 上的指标口径，供后续报表和看板复用</p></div>
      <el-button type="primary" @click="openCreate">新建指标</el-button>
    </div>
    <el-card shadow="never">
      <el-form inline>
        <el-form-item label="数据集"><el-select v-model="datasetId" clearable placeholder="全部" style="width:220px" @change="load"><el-option v-for="dataset in datasets" :key="dataset.id" :label="dataset.name" :value="dataset.id!" /></el-select></el-form-item>
        <el-form-item label="关键词"><el-input v-model="keyword" clearable placeholder="名称/编码" @keyup.enter="load" /></el-form-item>
        <el-form-item><el-button type="primary" @click="load">查询</el-button><el-button @click="reset">重置</el-button></el-form-item>
      </el-form>
    </el-card>
    <el-card shadow="never">
      <el-table v-loading="loading" :data="rows" stripe>
        <el-table-column prop="name" label="指标名称" min-width="160" />
        <el-table-column prop="code" label="编码" min-width="180" />
        <el-table-column prop="datasetName" label="数据集" min-width="160" />
        <el-table-column prop="expression" label="表达式" min-width="220" show-overflow-tooltip />
        <el-table-column prop="aggregation" label="聚合" width="90" />
        <el-table-column prop="status" label="状态" width="90"><template #default="{ row }"><el-tag :type="row.status === 1 ? 'success' : 'info'">{{ row.status === 1 ? '启用' : '停用' }}</el-tag></template></el-table-column>
        <el-table-column label="操作" width="160" fixed="right"><template #default="{ row }"><el-button link type="primary" @click="openEdit(row.id)">编辑</el-button><el-button link type="danger" @click="remove(row as Metric)">删除</el-button></template></el-table-column>
      </el-table>
      <el-pagination v-model:current-page="pageNum" v-model:page-size="pageSize" :total="total" layout="total, sizes, prev, pager, next" class="pagination" @current-change="load" @size-change="load" />
    </el-card>

    <el-dialog v-model="dialogVisible" :title="form.id ? '编辑指标' : '新建指标'" width="720px" destroy-on-close>
      <el-form label-width="100px">
        <el-form-item label="数据集"><el-select v-model="form.datasetId" style="width:100%"><el-option v-for="dataset in datasets" :key="dataset.id" :label="dataset.name" :value="dataset.id!" /></el-select></el-form-item>
        <el-row :gutter="16"><el-col :span="12"><el-form-item label="名称"><el-input v-model="form.name" /></el-form-item></el-col><el-col :span="12"><el-form-item label="编码"><el-input v-model="form.code" :disabled="Boolean(form.id)" /></el-form-item></el-col></el-row>
        <el-form-item label="表达式"><el-input v-model="form.expression" placeholder="例如 SUM(total_amount)、COUNT(*)" /></el-form-item>
        <el-row :gutter="16"><el-col :span="12"><el-form-item label="聚合"><el-select v-model="form.aggregation" style="width:100%"><el-option v-for="item in aggregations" :key="item" :label="item" :value="item" /></el-select></el-form-item></el-col><el-col :span="12"><el-form-item label="格式"><el-input v-model="form.formatPattern" placeholder="#,##0.00" /></el-form-item></el-col></el-row>
        <el-form-item label="描述"><el-input v-model="form.description" type="textarea" :rows="2" /></el-form-item>
        <el-form-item label="状态"><el-switch v-model="form.status" :active-value="1" :inactive-value="0" /></el-form-item>
      </el-form>
      <template #footer><el-button @click="dialogVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="save">保存</el-button></template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { datasetApi, metricApi, type Dataset, type Metric } from '@/api/dataset'

const route = useRoute()
const router = useRouter()
const rows = ref<Metric[]>([])
const datasets = ref<Dataset[]>([])
const loading = ref(false)
const saving = ref(false)
const dialogVisible = ref(false)
const datasetId = ref<number | undefined>(route.query.datasetId ? Number(route.query.datasetId) : undefined)
const keyword = ref('')
const pageNum = ref(1)
const pageSize = ref(20)
const total = ref(0)
const aggregations = ['none', 'sum', 'count', 'avg', 'min', 'max']
const form = reactive<Metric>({ datasetId: 0, name: '', code: '', expression: '', aggregation: 'none', formatPattern: '', description: '', status: 1 })

function unwrap<T = any>(resp: any): T { return (resp?.data ?? resp) as T }

async function loadDatasets() {
  const result = unwrap<any>(await datasetApi.page({ pageNum: 1, pageSize: 200, status: 1 }))
  datasets.value = result?.records || []
  if (!datasetId.value && datasets.value.length === 1) datasetId.value = datasets.value[0].id
}

async function load() {
  loading.value = true
  try {
    const result = unwrap<any>(await metricApi.page({ pageNum: pageNum.value, pageSize: pageSize.value, datasetId: datasetId.value, keyword: keyword.value || undefined }))
    rows.value = result?.records || []
    total.value = result?.total || 0
  } finally { loading.value = false }
}

function reset() { datasetId.value = undefined; keyword.value = ''; pageNum.value = 1; router.replace({ path: '/metrics' }); load() }
function resetForm() { Object.assign(form, { id: undefined, datasetId: datasetId.value || datasets.value[0]?.id || 0, name: '', code: '', expression: '', aggregation: 'none', formatPattern: '', description: '', status: 1 }) }
function openCreate() { resetForm(); dialogVisible.value = true }

async function openEdit(id?: number) {
  if (!id) return
  Object.assign(form, unwrap<Metric>(await metricApi.get(id)))
  dialogVisible.value = true
}

async function save() {
  if (!form.datasetId || !form.name.trim() || !form.code.trim() || !form.expression.trim()) { ElMessage.warning('数据集、名称、编码和表达式不能为空'); return }
  saving.value = true
  try {
    if (form.id) await metricApi.update(form.id, form)
    else await metricApi.create(form)
    ElMessage.success('指标已保存')
    dialogVisible.value = false
    await load()
  } finally { saving.value = false }
}

async function remove(row: Metric) {
  try {
    await ElMessageBox.confirm(`确定删除指标“${row.name}”吗？`, '删除确认', { type: 'warning' })
    await metricApi.remove(row.id!)
    ElMessage.success('删除成功')
    await load()
  } catch (error: any) { if (error !== 'cancel' && error !== 'close') throw error }
}

onMounted(async () => { await loadDatasets(); await load() })
</script>

<style scoped>
.page { display:flex; flex-direction:column; gap:16px; }
.page-header { display:flex; align-items:center; justify-content:space-between; }
.page-header h2 { margin:0; }
.muted { margin:6px 0 0; color:#909399; font-size:13px; }
.pagination { margin-top:16px; justify-content:flex-end; }
</style>
