<!--
  Copyright (C) 2026 CustomReport Authors
  SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
-->
<template>
  <div class="page">
<div class="page-header">
      <div>
        <h2>动态字典</h2>
        <p class="muted">SQL / 手动 / API 三种模式的下拉与级联数据源</p>
      </div>
    </div>

        <el-card>
      <div class="toolbar">
        <el-input v-model="keyword" placeholder="搜索编码/名称" clearable style="width:240px" @change="loadList" />
        <el-button @click="loadList">搜索</el-button>
        <el-button type="primary" @click="openEdit()">新增字典</el-button>
      </div>
      <TableSkeleton :data="list" :loading="loading" style="margin-top:12px">
        <el-table-column type="index" label="#" width="50" />
        <el-table-column prop="code" label="编码" width="160" />
        <el-table-column prop="name" label="名称" width="160" />
        <el-table-column prop="sourceType" label="数据源" width="80">
          <template #default="{ row }">
            <el-tag :type="row.sourceType === 'sql' ? 'success' : 'info'" size="small">{{ row.sourceType?.toUpperCase() }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="treeMode" label="树形" width="70">
          <template #default="{ row }">
            <el-tag v-if="row.treeMode" type="warning" size="small">是</el-tag>
            <span v-else>-</span>
          </template>
        </el-table-column>        <el-table-column prop="cascaderMode" label="级联" width="70">
          <template #default="{ row }">
            <el-tag v-if="row.cascaderMode" type="warning" size="small">是</el-tag>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column prop="remoteSearch" label="远程搜索" width="90">
          <template #default="{ row }">
            <el-tag v-if="row.remoteSearch" type="warning" size="small">是</el-tag>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column prop="cacheSeconds" label="缓存(秒)" width="100" />
        <el-table-column prop="status" label="状态" width="80">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'info'" size="small">{{ row.status === 1 ? '启用' : '禁用' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="remark" label="备注" min-width="160" show-overflow-tooltip />
        <el-table-column label="操作" width="160" fixed="right">
          <template #default="{ row }">
            <el-button size="small" link @click="testDict(row as any)">测试</el-button>
            <el-button size="small" link @click="openEdit(row as any)">编辑</el-button>
            <el-button size="small" link type="danger" @click="del(row as any)">删除</el-button>
          </template>
        </el-table-column>
      </TableSkeleton>
      <el-pagination
        v-model:current-page="pageNum" v-model:page-size="pageSize"
        :total="total" :page-sizes="[20, 50, 100]"
        layout="total, sizes, prev, pager, next" style="margin-top:12px; justify-content:flex-end"
        @current-change="loadList" @size-change="loadList" />
    </el-card>

    <el-dialog v-model="editVisible" :title="form.id ? '编辑字典' : '新增字典'" width="800px" destroy-on-close>
      <el-form :model="form" label-width="120px" :rules="rules" ref="formRef">
        <el-form-item label="编码" prop="code"><el-input v-model="form.code" placeholder="唯一标识, 如 region" /></el-form-item>
        <el-form-item label="名称" prop="name"><el-input v-model="form.name" placeholder="如 行政区划" /></el-form-item>
        <el-form-item label="数据源类型" prop="sourceType">
          <el-radio-group v-model="form.sourceType">
            <el-radio value="sql">SQL 取数</el-radio>
            <el-radio value="manual">手动配置</el-radio>
            <el-radio value="api">API 调用</el-radio>
          </el-radio-group>
        </el-form-item>
        <template v-if="form.sourceType === 'sql'">
          <el-form-item label="数据源" prop="datasourceId">
            <el-select v-model="form.datasourceId" placeholder="选择数据源" style="width:100%">
              <el-option v-for="d in datasources" :key="d.id" :label="d.name" :value="d.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="SQL 模板" prop="sqlTemplate">
            <el-input v-model="form.sqlTemplate" type="textarea" :rows="6"
              placeholder="支持 ${user.regionCode} ${user.id} ${keyword} 等变量, 例:&#10;SELECT id AS value, name AS label FROM region WHERE parent_id = ${parentId} ORDER BY id" />
          </el-form-item>
          <el-row :gutter="12">
            <el-col :span="8">
              <el-form-item label="远程搜索"><el-switch v-model="form.remoteSearch" /></el-form-item>
            </el-col>
            <el-col :span="8">
              <el-form-item label="树形模式"><el-switch v-model="form.treeMode" /></el-form-item>
              <el-form-item label="级联模式"><el-switch v-model="form.cascaderMode" /></el-form-item>
            </el-col>
            <el-col :span="8">
              <el-form-item label="缓存(秒)"><el-input-number v-model="form.cacheSeconds" :min="0" :max="86400" style="width:100%" /></el-form-item>
            </el-col>
          </el-row>
          <el-row v-if="form.remoteSearch" :gutter="12">
            <el-col :span="8">
              <el-form-item label="关键字参数名"><el-input v-model="form.keywordParam" placeholder="默认 keyword" /></el-form-item>
            </el-col>
          </el-row>
          <el-row v-if="form.treeMode" :gutter="12">
            <el-col :span="8">
              <el-form-item label="树ID列"><el-input v-model="form.treeIdCol" placeholder="默认 id" /></el-form-item>
            </el-col>
            <el-col :span="8">
              <el-form-item label="树父ID列"><el-input v-model="form.treeParentCol" placeholder="默认 parent_id" /></el-form-item>
            </el-col>
            <el-col :span="8">
              <el-form-item label="树显示列"><el-input v-model="form.treeLabelCol" placeholder="默认 name" /></el-form-item>
            </el-col>
          </el-row>
          <el-row v-if="form.treeMode" :gutter="12">
            <el-col :span="8">
              <el-form-item label="根节点值"><el-input v-model="form.treeRootValue" placeholder="默认 0" /></el-form-item>
            </el-col>
            <el-col :span="8">
              <el-form-item label="懒加载阈值"><el-input-number v-model="form.lazyThreshold" :min="0" :max="100000" style="width:100%" /></el-form-item>
            </el-col>
          </el-row>
        </template>
        <template v-else-if="form.sourceType === 'api'">
          <el-form-item label="API URL" prop="apiUrl">
            <el-input v-model="form.apiUrl" type="textarea" :rows="3"
              placeholder="相对路径或完整 URL, 支持 ${xxx} 变量&#10;例: /api/custom/region-tree?code=${AAR008}" />
            <div style="color:#909399;font-size:12px;margin-top:4px">返回格式: [{value, label, children?, hasChildren?}] 或 R&lt;List&gt; 信封</div>
          </el-form-item>
        </template>
        <template v-else>
          <el-form-item label="手动选项">
            <el-input v-model="manualOptionsText" type="textarea" :rows="8"
              placeholder='JSON 数组, 例: [{"value":"1","label":"男"},{"value":"2","label":"女"}]' />
            <div style="color:#909399;font-size:12px;margin-top:4px">每项需含 value 和 label 字段</div>
          </el-form-item>
        </template>
        <el-form-item label="状态"><el-switch v-model="form.status" :active-value="1" :inactive-value="0" /></el-form-item>
        <el-form-item label="备注"><el-input v-model="form.remark" type="textarea" :rows="2" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" @click="save">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="testVisible" title="字典测试" width="600px">
      <el-form label-width="100px">
        <el-form-item label="参数 keyword">
          <el-input v-model="testKeyword" placeholder="远程搜索关键字" />
        </el-form-item>
      </el-form>
      <el-button type="primary" @click="runTest">执行测试</el-button>
      <pre class="result">{{ testResult }}</pre>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { dynamicDictApi, type DynamicDict, type DictOption } from '@/api/dynamicDict'
import { datasourceApi } from '@/api/datasource'
import TableSkeleton from '@/components/TableSkeleton.vue'

const list = ref<DynamicDict[]>([])
const loading = ref(false)
const pageNum = ref(1)
const pageSize = ref(20)
const total = ref(0)
const keyword = ref('')
const datasources = ref<any[]>([])

const editVisible = ref(false)
const formRef = ref()
const form = reactive<DynamicDict>({
  code: '', name: '', sourceType: 'sql',
  cacheSeconds: 300, remoteSearch: false, keywordParam: 'keyword',
  treeMode: false, treeIdCol: 'id', treeParentCol: 'parent_id',
  treeLabelCol: 'name', treeRootValue: '0', lazyThreshold: 500, cascaderMode: false, status: 1
})
const manualOptionsText = ref('')
const rules = {
  code: [{ required: true, message: '请输入编码', trigger: 'blur' }],
  name: [{ required: true, message: '请输入名称', trigger: 'blur' }],
  sourceType: [{ required: true, message: '请选择数据源类型', trigger: 'change' }]
}

const testVisible = ref(false)
const testKeyword = ref('')
const testResult = ref('')
const testingCode = ref('')

async function loadList() {
  loading.value = true
  try {
    const resp: any = await dynamicDictApi.page(pageNum.value, pageSize.value, keyword.value || undefined)
    list.value = resp.data?.records || []
    total.value = resp.data?.total || 0
  } finally { loading.value = false }
}

async function loadDatasources() {
  const resp: any = await datasourceApi.page({ pageNum: 1, pageSize: 100 })
  datasources.value = resp.data?.records || []
}

function openEdit(row?: DynamicDict) {
  if (row) {
    Object.assign(form, row)
    if (row.manualOptions) {
      try { manualOptionsText.value = JSON.stringify(typeof row.manualOptions === 'string' ? JSON.parse(row.manualOptions) : row.manualOptions, null, 2) }
      catch { manualOptionsText.value = row.manualOptions as any }
    }
  } else {
    Object.assign(form, { id: undefined, code: '', name: '', sourceType: 'sql', datasourceId: undefined, sqlTemplate: '', manualOptions: '', cacheSeconds: 300, remoteSearch: false, keywordParam: 'keyword', treeMode: false, treeIdCol: 'id', treeParentCol: 'parent_id', treeLabelCol: 'name', treeRootValue: '0', lazyThreshold: 500, cascaderMode: false, apiUrl: '', status: 1, remark: '' })
    manualOptionsText.value = ''
  }
  editVisible.value = true
}

async function save() {
  await formRef.value.validate()
  if (form.sourceType === 'manual' && manualOptionsText.value) {
    try { JSON.parse(manualOptionsText.value) }
    catch { ElMessage.error('手动选项 JSON 格式错误'); return }
    form.manualOptions = manualOptionsText.value
  } else if (form.sourceType === 'sql') {
    form.manualOptions = null as any
  }
  if (form.id) {
    await dynamicDictApi.update(form.id, form)
    ElMessage.success('已更新')
  } else {
    await dynamicDictApi.create(form)
    ElMessage.success('已创建')
  }
  editVisible.value = false
  loadList()
}

async function del(row: DynamicDict) {
  await ElMessageBox.confirm(`确定删除字典 "${row.name}"?`, '提示', { type: 'warning' })
  await dynamicDictApi.delete(row.id!)
  ElMessage.success('已删除')
  loadList()
}

function testDict(row: DynamicDict) {
  testingCode.value = row.code
  testKeyword.value = ''
  testResult.value = ''
  testVisible.value = true
}

async function runTest() {
  try {
    const resp: any = await dynamicDictApi.options(testingCode.value, undefined, testKeyword.value || undefined)
    testResult.value = JSON.stringify(resp.data, null, 2)
  } catch (e: any) {
    testResult.value = '错误: ' + (e.message || '执行失败')
  }
}

onMounted(() => { loadList(); loadDatasources() })
</script>

<style scoped>
.page-header { display:flex; align-items:center; justify-content:space-between; margin-bottom:16px; }
.muted { margin:6px 0 0; color:var(--el-text-color-secondary); font-size:13px; }
.toolbar { display: flex; align-items: center; gap: 8px; }
.result { background: #f5f7fa; padding: 12px; border-radius: 4px; font-size: 12px; max-height: 400px; overflow: auto; margin-top: 12px; }
</style>