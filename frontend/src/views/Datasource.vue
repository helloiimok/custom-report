<!--
  Copyright (C) 2026 CustomReport Authors
  SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
-->
<template>
  <div class="page">
<div class="page-header">
      <div>
        <h2>数据源</h2>
        <p class="muted">管理 MySQL / Oracle / PostgreSQL 等多类型数据库连接与凭据</p>
      </div>
    </div>

        <div class="toolbar">
      <el-input v-model="keyword" placeholder="搜索名称" style="width:200px" clearable @keyup.enter="reload" />
      <el-button @click="reload">搜索</el-button>
      <el-button type="primary" @click="openCreate">+ 新增数据源</el-button>
    </div>

    <TableSkeleton :data="list" :loading="loading">
      <el-table-column prop="id" label="ID" width="60" />
      <el-table-column prop="name" label="名称" min-width="140" />
      <el-table-column prop="dbType" label="类型" width="100">
        <template #default="{ row }">
          <el-tag>{{ row.dbType }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="jdbcUrl" label="JDBC URL" min-width="280" show-overflow-tooltip />
      <el-table-column prop="username" label="用户名" width="120" />
      <el-table-column label="凭据" width="130">
        <template #default="{ row }">
          <el-tag v-if="row.credentialStatus === 'REENTER_REQUIRED'" type="danger">
            需重新录入
          </el-tag>
          <el-tag v-else type="success">可用</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="status" label="状态" width="80">
        <template #default="{ row }">
          <el-tag :type="row.status === 1 ? 'success' : 'info'">
            {{ row.status === 1 ? '启用' : '禁用' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="280" fixed="right">
        <template #default="{ row }">
          <el-button v-if="row.credentialStatus === 'REENTER_REQUIRED'"
            size="small" type="danger" plain @click="openEdit(row as Datasource)">
            重录凭据
          </el-button>
          <el-button size="small" @click="testOne(row as Datasource)">测试</el-button>
          <el-button size="small" @click="openEdit(row as Datasource)">编辑</el-button>
          <el-button size="small" type="danger" @click="removeOne(row as Datasource)">删除</el-button>
        </template>
      </el-table-column>
    </TableSkeleton>

    <el-pagination
      v-model:current-page="pageNum"
      v-model:page-size="pageSize"
      :total="total"
      :page-sizes="[10, 20, 50]"
      layout="total, sizes, prev, pager, next"
      style="margin-top:12px; justify-content:flex-end"
      @current-change="reload"
      @size-change="reload"
    />

    <!-- 新增/编辑弹窗 -->
    <el-dialog v-model="dlgVisible" :title="form.id ? '编辑数据源' : '新增数据源'" width="640px"
      @closed="clearPasswordValidation">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="100px">
        <el-alert v-if="editingCredentialStatus === 'REENTER_REQUIRED'"
          title="当前保存的密码无法由现有密钥解密。请重新输入数据库密码并保存，系统会使用当前密钥重新加密。"
          type="error" :closable="false" show-icon class="credential-alert" />
        <el-form-item label="名称" prop="name">
          <el-input v-model="form.name" />
        </el-form-item>
        <el-form-item label="数据库类型" prop="dbType">
          <el-select v-model="form.dbType" style="width:100%">
            <el-option label="MySQL" value="mysql" />
            <el-option label="PostgreSQL" value="postgresql" />
            <el-option label="Oracle" value="oracle" />
          </el-select>
        </el-form-item>
        <el-form-item label="JDBC URL" prop="jdbcUrl">
          <el-input v-model="form.jdbcUrl" :placeholder="urlHint" />
        </el-form-item>
        <el-form-item label="用户名" prop="username">
          <el-input v-model="form.username" />
        </el-form-item>
        <el-form-item label="密码" prop="password">
          <el-input v-model="form.password" type="password" show-password
            :placeholder="passwordPlaceholder" @input="clearPasswordValidation" />
        </el-form-item>
        <el-form-item label="最大连接数">
          <el-input-number v-model="form.maxPoolSize" :min="1" :max="100" />
        </el-form-item>
        <el-form-item label="测试 SQL">
          <el-input v-model="form.testQuery" placeholder="如 SELECT 1（可选）" />
        </el-form-item>
        <el-form-item label="状态">
          <el-switch v-model="form.status" :active-value="1" :inactive-value="0" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" />
        </el-form-item>
        <el-form-item>
          <el-button @click="testNew">测试连接</el-button>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dlgVisible = false">取消</el-button>
        <el-button type="primary" @click="submit">保存</el-button>
      </template>
    </el-dialog>

    <!-- 删除被引用数据源：迁移引用后删除 -->
    <el-dialog v-model="migrateVisible" title="数据源被引用" width="680px">
      <el-alert
        type="warning"
        :closable="false"
        show-icon
        :title="`该数据源被 ${references?.datasetCount || 0} 个数据集、${references?.reportCount || 0} 个报表、${references?.dictCount || 0} 个动态字典引用`"
      />
      <div v-if="references?.datasets?.length" class="ref-block">
        <div class="ref-title">数据集</div>
        <div class="ref-tags"><el-tag v-for="item in references.datasets" :key="item.id" size="small" effect="plain">{{ item.name }}</el-tag></div>
      </div>
      <div v-if="references?.reports?.length" class="ref-block">
        <div class="ref-title">报表</div>
        <div class="ref-tags"><el-tag v-for="item in references.reports" :key="item.id" size="small" type="success" effect="plain">{{ item.name }}</el-tag></div>
      </div>
      <div v-if="references?.dicts?.length" class="ref-block">
        <div class="ref-title">动态字典</div>
        <div class="ref-tags"><el-tag v-for="item in references.dicts" :key="item.id" size="small" type="warning" effect="plain">{{ item.name }}</el-tag></div>
      </div>

      <el-form label-width="100px" style="margin-top:16px">
        <el-form-item label="迁移到">
          <el-select v-model="migrateTargetId" placeholder="选择目标数据源" style="width:100%">
            <el-option
              v-for="d in list.filter(x => x.id !== migrateSource?.id)"
              :key="d.id"
              :label="`${d.name}（${d.dbType}）`"
              :value="d.id!"
            />
          </el-select>
        </el-form-item>
        <el-form-item v-if="targetUrlDiff" label=" ">
          <el-checkbox v-model="forceMigrate">目标连接地址不同，仍强制迁移</el-checkbox>
        </el-form-item>
      </el-form>
      <el-alert
        v-if="targetUrlDiff"
        type="error"
        :closable="false"
        show-icon
        title="目标数据源与源数据源的 JDBC URL 不同，迁移后报表可能无法执行，请确认。"
      />
      <template #footer>
        <el-button @click="migrateVisible = false">取消</el-button>
        <el-button type="primary" :loading="migrating" :disabled="!migrateTargetId || (targetUrlDiff && !forceMigrate)" @click="confirmMigrate">
          迁移并删除
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, computed, nextTick, onMounted } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { datasourceApi, type Datasource, type DatasourceReferences } from '@/api/datasource'
import TableSkeleton from '@/components/TableSkeleton.vue'

const keyword = ref('')
const list = ref<Datasource[]>([])
const total = ref(0)
const pageNum = ref(1)
const pageSize = ref(20)
const loading = ref(false)

const dlgVisible = ref(false)
const editingCredentialStatus = ref<Datasource['credentialStatus']>()
const formRef = ref<FormInstance>()
const form = reactive<Datasource>({
  name: '', dbType: 'postgresql', jdbcUrl: '', username: '',
  password: '', maxPoolSize: 10, testQuery: '', status: 1, remark: ''
})
const rules: FormRules = {
  name: [{ required: true, message: '请输入名称' }],
  dbType: [{ required: true, message: '请选择类型' }],
  jdbcUrl: [{ required: true, message: '请输入 JDBC URL' }],
  username: [{ required: true, message: '请输入用户名' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }]
}

const urlHint = computed(() => {
  switch (form.dbType) {
    case 'mysql': return 'jdbc:mysql://host:3306/dbname?useSSL=false&serverTimezone=Asia/Shanghai'
    case 'postgresql': return 'jdbc:postgresql://host:5432/dbname'
    case 'oracle': return 'jdbc:oracle:thin:@host:1521:SID'
    default: return ''
  }
})
const passwordPlaceholder = computed(() =>
  editingCredentialStatus.value === 'REENTER_REQUIRED'
    ? '必须重新输入数据库密码'
    : form.id ? '留空表示不修改' : '数据库密码')

async function reload() {
  loading.value = true
  try {
    const resp: any = await datasourceApi.page({ pageNum: pageNum.value, pageSize: pageSize.value, keyword: keyword.value || undefined })
    list.value = resp.data.records
    total.value = resp.data.total
  } finally { loading.value = false }
}

function openCreate() {
  Object.assign(form, { id: undefined, name: '', dbType: 'postgresql', jdbcUrl: '', username: '', password: '', maxPoolSize: 10, testQuery: '', status: 1, remark: '' })
  editingCredentialStatus.value = undefined
  clearPasswordValidation()
  dlgVisible.value = true
}

async function openEdit(row: Datasource) {
  const resp: any = await datasourceApi.get(row.id!)
  Object.assign(form, resp.data, { password: '' })
  editingCredentialStatus.value = resp.data.credentialStatus
  clearPasswordValidation()
  dlgVisible.value = true
}

async function submit() {
  if (!formRef.value) return
  if (editingCredentialStatus.value === 'REENTER_REQUIRED' && !form.password?.trim()) {
    ElMessage.warning('当前凭据无法解密，请重新输入数据库密码')
    return
  }
  const fields = form.id && editingCredentialStatus.value !== 'REENTER_REQUIRED'
    ? ['name', 'dbType', 'jdbcUrl', 'username']
    : ['name', 'dbType', 'jdbcUrl', 'username', 'password']
  const valid = await formRef.value.validateField(fields).then(() => true).catch(() => false)
  if (!valid) return
  try {
    if (form.id) {
      await datasourceApi.update(form.id, form)
      ElMessage.success('更新成功')
    } else {
      await datasourceApi.create(form)
      ElMessage.success('创建成功')
    }
    dlgVisible.value = false
    reload()
  } catch { /* 拦截器已弹错 */ }
}

function clearPasswordValidation() {
  nextTick(() => formRef.value?.clearValidate())
}

async function testOne(row: Datasource) {
  try {
    const resp: any = await datasourceApi.test(row.id!)
    if (resp.data.success) ElMessage.success('连接成功')
    else ElMessage.error('连接失败')
  } catch (e: any) {
    ElMessage.error(e?.response?.data?.message || '连接失败')
  }
}

async function testNew() {
  if (!form.jdbcUrl || !form.username) {
    ElMessage.warning('请先填 JDBC URL 和用户名')
    return
  }
  try {
    const resp: any = await datasourceApi.testNew(form)
    if (resp.data.success) ElMessage.success('连接成功')
    else ElMessage.error('连接失败')
  } catch (e: any) {
    ElMessage.error(e?.response?.data?.message || '连接失败')
  }
}

const migrateVisible = ref(false)
const migrateSource = ref<Datasource | null>(null)
const migrateTargetId = ref<number | undefined>(undefined)
const references = ref<DatasourceReferences | null>(null)
const forceMigrate = ref(false)
const migrating = ref(false)

const targetUrlDiff = computed(() => {
  const target = list.value.find(d => d.id === migrateTargetId.value)
  return Boolean(target && migrateSource.value && target.jdbcUrl !== migrateSource.value.jdbcUrl)
})

async function removeOne(row: Datasource) {
  try {
    await ElMessageBox.confirm(`确定删除「${row.name}」？`, '提示', { type: 'warning' })
    await datasourceApi.remove(row.id!)
    ElMessage.success('已删除')
    reload()
  } catch (e: any) {
    if (e === 'cancel' || e === 'close') return
    const payload = e?.response?.data || e
    const refs = payload?.data?.references || payload?.details?.references
    if ((payload?.code === 409 || e?.response?.status === 409) && refs) {
      references.value = refs
      migrateSource.value = row
      migrateTargetId.value = undefined
      forceMigrate.value = false
      migrateVisible.value = true
    }
  }
}

async function confirmMigrate() {
  if (!migrateSource.value?.id || !migrateTargetId.value) return
  migrating.value = true
  try {
    const resp: any = await datasourceApi.migrateAndDelete(migrateSource.value.id, migrateTargetId.value, forceMigrate.value)
    const result = resp?.data ?? resp
    ElMessage.success(`已迁移 ${result?.datasets ?? 0} 个数据集、${result?.reports ?? 0} 个报表并删除数据源`)
    migrateVisible.value = false
    reload()
  } finally {
    migrating.value = false
  }
}

onMounted(reload)
</script>

<style scoped>
.page-header { display:flex; align-items:center; justify-content:space-between; margin-bottom:16px; }
.muted { margin:6px 0 0; color:var(--el-text-color-secondary); font-size:13px; }
.toolbar { margin-bottom: 12px; display: flex; gap: 8px; }
.credential-alert { margin-bottom: 16px; }
.ref-block { margin-top: 12px; }
.ref-title { font-size: 12px; color: #909399; margin-bottom: 6px; }
.ref-tags { display: flex; flex-wrap: wrap; gap: 6px; max-height: 96px; overflow: auto; }
</style>

