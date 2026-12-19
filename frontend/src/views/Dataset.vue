<!--
  Copyright (C) 2026 CustomReport Authors
  SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
-->
<template>
  <div class="page">
    <div class="page-header">
      <div>
        <h2>数据集</h2>
        <p class="muted">沉淀可复用 SQL、字段语义和筛选元数据，旧报表无需迁移</p>
      </div>
      <el-button type="primary" @click="openCreate">新建数据集</el-button>
    </div>

    <el-card shadow="never">
      <el-form inline>
        <el-form-item label="关键词"><el-input v-model="keyword" clearable placeholder="名称/编码" @keyup.enter="load" /></el-form-item>
        <el-form-item label="状态">
          <el-select v-model="status" clearable placeholder="全部" style="width:120px">
            <el-option label="草稿" :value="0" /><el-option label="已发布" :value="1" /><el-option label="已归档" :value="2" />
          </el-select>
        </el-form-item>
        <el-form-item><el-button type="primary" @click="load">查询</el-button><el-button @click="reset">重置</el-button></el-form-item>
      </el-form>
    </el-card>

    <el-card shadow="never">
      <el-table v-loading="loading" :data="rows" stripe>
        <el-table-column prop="name" label="名称" min-width="180" show-overflow-tooltip />
        <el-table-column prop="code" label="编码" min-width="180" show-overflow-tooltip />
        <el-table-column label="数据源" min-width="120">
          <template #default="{ row }">{{ datasourceName(row.datasourceId) }}</template>
        </el-table-column>
        <el-table-column prop="versionNo" label="版本" width="80" />
        <el-table-column prop="status" label="状态" width="90">
          <template #default="{ row }"><el-tag :type="row.status === 1 ? 'success' : row.status === 2 ? 'danger' : 'info'">{{ row.status === 1 ? '已发布' : row.status === 2 ? '已归档' : '草稿' }}</el-tag></template>
        </el-table-column>
        <el-table-column prop="updatedAt" label="更新时间" width="180" />
        <el-table-column label="操作" width="360" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openEdit(row.id)">编辑</el-button>
            <el-button link type="success" @click="openMetrics(row.id)">指标</el-button>
            <el-button link type="warning" @click="openScopeRules(row.id, row.fields)">数据权限</el-button>
            <el-button v-if="row.status !== 1 && row.status !== 2" link type="primary" @click="publishOne(row as Dataset)">发布</el-button>
            <el-button v-if="row.status === 1" link type="warning" @click="archiveOne(row as Dataset)">归档</el-button>
            <el-button link type="info" @click="openPublishLog(row as Dataset)">发布历史</el-button>
            <el-button link type="danger" @click="remove(row as Dataset)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-pagination v-model:current-page="pageNum" v-model:page-size="pageSize" :total="total" layout="total, sizes, prev, pager, next" class="pagination" @current-change="load" @size-change="load" />
    </el-card>

    <el-dialog v-model="dialogVisible" :title="form.id ? '编辑数据集' : '新建数据集'" width="1000px" destroy-on-close>
      <el-form label-width="100px">
        <el-row :gutter="16">
          <el-col :span="8"><el-form-item label="名称"><el-input v-model="form.name" /></el-form-item></el-col>
          <el-col :span="8"><el-form-item label="编码"><el-input v-model="form.code" :disabled="Boolean(form.id)" /></el-form-item></el-col>
          <el-col :span="8"><el-form-item label="虚拟表引用">
            <template v-if="form.code">
              <code style="margin-right:6px">{ds:{{ form.code }}}</code>
              <el-button size="small" link type="primary" @click="copyDsRef">复制</el-button>
            </template>
            <span v-else style="color:#909399; font-size:12px">填写编码后可在报表 SQL 中用 {ds:编码} 引用</span>
          </el-form-item></el-col>
          <el-col :span="8"><el-form-item label="数据源"><el-select v-model="form.datasourceId" style="width:100%"><el-option v-for="ds in datasources" :key="ds.id" :label="ds.name" :value="ds.id" /></el-select></el-form-item></el-col>
        </el-row>
        <el-form-item label="描述"><el-input v-model="form.description" type="textarea" :rows="2" /></el-form-item>
        <el-form-item label="SQL 模板"><el-input v-model="form.sqlTemplate" type="textarea" :rows="6" placeholder="仅允许 SELECT，例如 SELECT region_code, total_amount FROM orders" /></el-form-item>
        <el-form-item label="状态"><el-switch v-model="form.status" :active-value="1" :inactive-value="0" /></el-form-item>
        <el-divider content-position="left">字段语义</el-divider>
        <el-button v-if="form.id" type="primary" link @click="discoverFields">⚡ 自动发现字段</el-button>
        <el-button type="primary" link @click="addField">添加字段</el-button>
        <el-table :data="form.fields" border size="small" style="margin-top:8px">
          <el-table-column label="字段名" min-width="160"><template #default="{ row }"><el-input v-model="row.fieldName" placeholder="region_code" /></template></el-table-column>
          <el-table-column label="中文名" min-width="140"><template #default="{ row }"><el-input v-model="row.fieldLabel" placeholder="地区编码" /></template></el-table-column>
          <el-table-column label="类型" width="130"><template #default="{ row }"><el-select v-model="row.fieldType"><el-option v-for="type in fieldTypes" :key="type" :label="type" :value="type" /></el-select></template></el-table-column>
          <el-table-column label="维度" width="75"><template #default="{ row }"><el-checkbox v-model="row.isDimension" /></template></el-table-column>
          <el-table-column label="度量" width="75"><template #default="{ row }"><el-checkbox v-model="row.isMeasure" /></template></el-table-column>
          <el-table-column label="可筛选" width="85"><template #default="{ row }"><el-checkbox v-model="row.isFilterable" /></template></el-table-column>
          <el-table-column label="操作" width="70"><template #default="{ $index }"><el-button link type="danger" @click="form.fields?.splice($index, 1)">删除</el-button></template></el-table-column>
        </el-table>
      </el-form>
      <template #footer><el-button @click="dialogVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="save">保存</el-button></template>
    </el-dialog>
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

  <DatasetScopeRules v-if="scopeDatasetId" v-model:visible="scopeVisible" :dataset-id="scopeDatasetId" :dataset-fields="scopeDatasetFields" @close="scopeVisible = false" />
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { datasetApi, type Dataset, type DatasetField } from '@/api/dataset'
import { datasourceApi } from '@/api/datasource'
import { publishApi } from '@/api/publish'
import DatasetScopeRules from '@/components/DatasetScopeRules.vue'

const router = useRouter()
const rows = ref<Dataset[]>([])
const datasources = ref<any[]>([])
const loading = ref(false)
const saving = ref(false)
const dialogVisible = ref(false)
const keyword = ref('')
const status = ref<number | undefined>()
const pageNum = ref(1)
const pageSize = ref(20)
const total = ref(0)
const fieldTypes = ['string', 'number', 'date', 'boolean', 'json']
const scopeVisible = ref(false)
const scopeDatasetId = ref(0)
const scopeDatasetFields = ref<string[]>([])

const form = reactive<Dataset>({ name: '', code: '', datasourceId: undefined, sqlTemplate: '', description: '', status: 1, fields: [] })

function unwrap<T = any>(resp: any): T { return (resp?.data ?? resp) as T }
function datasourceName(id?: number) { return datasources.value.find(item => item.id === id)?.name || `数据源 #${id || '-'}` }
function copyDsRef() {
  navigator.clipboard.writeText(`{ds:${form.code}}`).then(() => ElMessage.success('引用语法已复制'))
}

async function load() {
  loading.value = true
  try {
    const result = unwrap<any>(await datasetApi.page({ pageNum: pageNum.value, pageSize: pageSize.value, keyword: keyword.value || undefined, status: status.value }))
    rows.value = result?.records || []
    total.value = result?.total || 0
  } finally { loading.value = false }
}

async function loadDatasources() {
  try { datasources.value = unwrap<any[]>(await datasourceApi.listAll()) || [] } catch { datasources.value = [] }
}

function reset() { keyword.value = ''; status.value = undefined; pageNum.value = 1; load() }
function resetForm() { Object.assign(form, { id: undefined, name: '', code: '', datasourceId: datasources.value[0]?.id, sqlTemplate: '', description: '', status: 1, fields: [] }) }
function openCreate() { resetForm(); dialogVisible.value = true }

async function openEdit(id?: number) {
  if (!id) return
  const data = unwrap<Dataset>(await datasetApi.get(id))
  Object.assign(form, data, { fields: (data.fields || []).map(field => ({ ...field, isFilterable: field.isFilterable !== false })) })
  dialogVisible.value = true
}

function addField() {
  form.fields?.push({ fieldName: '', fieldLabel: '', fieldType: 'string', isDimension: false, isMeasure: false, isFilterable: true })
}

async function discoverFields() {
  if (!form.id) { ElMessage.warning('请先保存数据集'); return }
  try {
    const resp: any = await datasetApi.discoverFields(form.id)
    const fields = (resp?.data ?? resp) || []
    if (!fields.length) { ElMessage.warning('未发现字段，请检查 SQL'); return }
    form.fields = fields.map((f: any) => ({ ...f, isFilterable: f.isFilterable !== false }))
    ElMessage.success(`发现 ${fields.length} 个字段`)
  } catch { /* 拦截器已弹错 */ }
}

async function save() {
  if (!form.name.trim() || !form.code.trim() || !form.datasourceId || !form.sqlTemplate.trim()) {
    ElMessage.warning('名称、编码、数据源和 SQL 不能为空')
    return
  }
  saving.value = true
  try {
    const payload = { ...form, fields: form.fields || [] }
    if (form.id) await datasetApi.update(form.id, payload)
    else await datasetApi.create(payload)
    ElMessage.success('数据集已保存')
    dialogVisible.value = false
    await load()
  } finally { saving.value = false }
}

function openMetrics(id?: number) { if (id) router.push({ path: '/metrics', query: { datasetId: String(id) } }) }

function openScopeRules(id?: number, fields?: DatasetField[]) {
  if (!id) return
  scopeDatasetId.value = id
  scopeDatasetFields.value = (fields || []).map(f => f.fieldName).filter(Boolean)
  scopeVisible.value = true
}

async function remove(row: Dataset) {
  try {
    await ElMessageBox.confirm(`确定删除数据集“${row.name}”吗？`, '删除确认', { type: 'warning' })
    await datasetApi.remove(row.id!)
    ElMessage.success('删除成功')
    await load()
  } catch (error: any) { if (error !== 'cancel' && error !== 'close') throw error }
}

async function publishOne(row: Dataset) {
  try {
    await publishApi.publishDataset(row.id!)
    ElMessage.success('已发布')
    await load()
  } catch { /* 拦截器已弹错 */ }
}

async function archiveOne(row: Dataset) {
  try {
    await ElMessageBox.confirm(`确定归档数据集“${row.name}”？归档后相关报表可能无法执行。`, '归档确认', { type: 'warning' })
    await publishApi.archiveDataset(row.id!)
    ElMessage.success('已归档')
    await load()
  } catch (e: any) { if (e !== 'cancel' && e !== 'close') throw e }
}

// 发布历史
const publishLogVisible = ref(false)
const publishLogDatasetId = ref(0)
const publishLogs = ref<any[]>([])
const publishLogLoading = ref(false)

async function openPublishLog(row: Dataset) {
  publishLogDatasetId.value = row.id!
  publishLogVisible.value = true
  publishLogLoading.value = true
  try {
    const resp: any = await publishApi.datasetLogs(row.id!)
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
    await publishApi.rollbackDataset(publishLogDatasetId.value, log.id)
    ElMessage.success('已回滚')
    await load()
    publishLogVisible.value = false
  } catch (e: any) {
    if (e !== 'cancel' && e !== 'close') throw e
  }
}

onMounted(async () => { await loadDatasources(); await load() })
</script>

<style scoped>
.page { display:flex; flex-direction:column; gap:16px; }
.page-header { display:flex; align-items:center; justify-content:space-between; }
.muted { margin:6px 0 0; color:#909399; font-size:13px; }
.pagination { margin-top:16px; justify-content:flex-end; }
</style>
