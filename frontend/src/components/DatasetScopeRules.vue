<!--
  Copyright (C) 2026 CustomReport Authors
  SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
-->
<template>
  <el-dialog v-model="visible" title="数据权限规则" width="750px" @open="loadRules" @close="emit('close')">
    <div v-loading="loading">
      <div v-if="rules.length === 0 && !loading">
        <el-empty description="暂未配置数据权限规则" />
        <p style="color:#909399; font-size:13px; text-align:center">
          配置后，该 Dataset 的报表执行时将自动追加 WHERE 条件，实现行级数据过滤。
          支持 <code>=</code>、<code>IN</code>、<code>LIKE</code> 操作符，
          变量支持 <code>#{userId}</code>、<code>#{deptId}</code>、<code>#{roleCode}</code>。
        </p>
      </div>

      <el-table v-else :data="rules" size="small" border>
        <el-table-column label="连接符" width="70">
          <template #default="{ row, $index }">
            <el-tag v-if="$index > 0" :type="row.logicOp === 'OR' ? 'warning' : 'info'" size="small">
              {{ row.logicOp || 'AND' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="fieldName" label="字段名" min-width="110" />
        <el-table-column prop="operator" label="操作符" width="80">
          <template #default="{ row }">
            <el-tag :type="opTagType(row.operator)" size="small">{{ row.operator }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="valueExpr" label="取值" min-width="130">
          <template #default="{ row }">
            <code>{{ row.valueExpr }}</code>
          </template>
        </el-table-column>
        <el-table-column label="角色" width="140">
          <template #default="{ row }">
            <span v-if="row.roleName">{{ row.roleName }}</span>
            <el-tag v-else type="success" size="small">全局</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="description" label="说明" min-width="110" show-overflow-tooltip />
        <el-table-column label="操作" width="100">
          <template #default="{ row }">
            <el-button link size="small" @click="editRule(row as any)">编辑</el-button>
            <el-button link type="danger" size="small" @click="removeRule(row as any)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-divider />
      <el-button type="primary" @click="showAddForm = true" :disabled="showAddForm">+ 添加规则</el-button>

      <el-form v-if="showAddForm" label-width="100px" style="margin-top:12px">
        <el-row :gutter="12">
          <el-col :span="8">
            <el-form-item label="字段名">
              <el-select v-model="form.fieldName" filterable allow-create style="width:100%" placeholder="输入或选择字段">
                <el-option v-for="f in datasetFields" :key="f" :label="f" :value="f" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="5">
            <el-form-item label="操作符">
              <el-select v-model="form.operator" style="width:100%">
                <el-option label="=" value="=" />
                <el-option label="IN" value="IN" />
                <el-option label="LIKE" value="LIKE" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="7">
            <el-form-item label="取值">
              <el-select v-model="form.valueExpr" filterable allow-create style="width:100%" placeholder="变量或固定值">
                <el-option label="当前用户 ID (#{userId})" value="#{userId}" />
                <el-option label="当前部门 ID (#{deptId})" value="#{deptId}" />
                <el-option label="当前角色编码 (#{roleCode})" value="#{roleCode}" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="4">
            <el-form-item label="逻辑">
              <el-select v-model="form.logicOp" style="width:100%" :disabled="isFirstRule">
                <el-option label="AND" value="AND" />
                <el-option label="OR" value="OR" />
              </el-select>
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="12">
          <el-col :span="8">
            <el-form-item label="绑定角色">
              <el-select v-model="form.roleId" clearable placeholder="全局（所有角色）" style="width:100%">
                <el-option v-for="r in roleOptions" :key="r.id" :label="`${r.name} (${r.code})`" :value="r.id" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="说明">
              <el-input v-model="form.description" placeholder="规则说明（可选）" />
            </el-form-item>
          </el-col>
          <el-col :span="4" style="display:flex; align-items:flex-start; gap:4px; padding-top:2px">
            <el-button type="primary" :disabled="!canSave" @click="saveRule">{{ editingRule ? '更新' : '添加' }}</el-button>
            <el-button @click="cancelForm">取消</el-button>
          </el-col>
        </el-row>
      </el-form>

      <div v-if="previewResult" style="margin-top:16px">
        <el-divider content-position="left">预览（前10行）</el-divider>
        <el-table :data="previewResult.rows || []" size="small" border max-height="300" v-if="(previewResult.columns?.length || 0) > 0">
          <el-table-column v-for="col in previewResult.columns" :key="col.name" :prop="col.name" :label="col.label || col.name" min-width="120" show-overflow-tooltip />
        </el-table>
        <el-empty v-else description="预览无数据" />
        <p style="margin-top:8px; color:#909399; font-size:12px">
          SQL: <code style="word-break:break-all">{{ previewResult.sql }}</code>
        </p>
      </div>
    </div>

    <template #footer>
      <el-button @click="preview">预览效果</el-button>
      <el-button type="primary" @click="visible = false">关闭</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { datasetApi, type DataScopeRule } from '@/api/dataset'
import { roleApi, type RoleInfo } from '@/api/user'

const props = defineProps<{
  datasetId: number
  datasetFields?: string[]
}>()

const emit = defineEmits<{
  (e: 'close'): void
}>()

const visible = defineModel<boolean>('visible', { default: false })
const loading = ref(false)
const rules = ref<DataScopeRule[]>([])
const showAddForm = ref(false)
const editingRule = ref<DataScopeRule | null>(null)
const previewResult = ref<any>(null)
const roleOptions = ref<RoleInfo[]>([])

const form = ref({ fieldName: '', operator: '=', valueExpr: '#{userId}', description: '', roleId: null as number | null, logicOp: 'AND' })

const isFirstRule = computed(() => rules.value.length === 0 || (editingRule.value?.id === rules.value[0]?.id))
const canSave = computed(() => form.value.fieldName.trim() && form.value.valueExpr.trim())

function opTagType(op: string) {
  return op === '=' ? 'primary' : op === 'IN' ? 'warning' : 'success'
}

function resetForm() {
  form.value = { fieldName: '', operator: '=', valueExpr: '#{userId}', description: '', roleId: null, logicOp: 'AND' }
  editingRule.value = null
  showAddForm.value = false
}

function editRule(rule: DataScopeRule) {
  editingRule.value = rule
  form.value = {
    fieldName: rule.fieldName,
    operator: rule.operator,
    valueExpr: rule.valueExpr,
    description: rule.description || '',
    roleId: rule.roleId ?? null,
    logicOp: rule.logicOp || 'AND'
  }
  showAddForm.value = true
}

function cancelForm() { resetForm() }

async function loadRules() {
  loading.value = true
  previewResult.value = null
  // 首次加载角色列表
  if (roleOptions.value.length === 0) {
    try {
      const resp: any = await roleApi.list()
      roleOptions.value = (resp?.data ?? resp) || []
    } catch { roleOptions.value = [] }
  }
  try {
    const resp: any = await datasetApi.listScopeRules(props.datasetId)
    rules.value = (resp?.data ?? resp) || []
  } catch {
    rules.value = []
  } finally {
    loading.value = false
  }
}

async function saveRule() {
  loading.value = true
  try {
    const data = {
      fieldName: form.value.fieldName.trim(),
      operator: form.value.operator,
      valueExpr: form.value.valueExpr.trim(),
      description: form.value.description.trim() || undefined,
      roleId: form.value.roleId || undefined,
      logicOp: form.value.logicOp
    }
    if (editingRule.value?.id) {
      await datasetApi.updateScopeRule(props.datasetId, editingRule.value.id, data)
      ElMessage.success('规则已更新')
    } else {
      await datasetApi.createScopeRule(props.datasetId, data)
      ElMessage.success('规则已添加')
    }
    resetForm()
    await loadRules()
  } catch {
    // interceptor 已弹错
  } finally {
    loading.value = false
  }
}

async function removeRule(rule: DataScopeRule) {
  try {
    await ElMessageBox.confirm('确定删除此数据权限规则？', '删除确认', { type: 'warning' })
    loading.value = true
    await datasetApi.deleteScopeRule(props.datasetId, rule.id!)
    ElMessage.success('规则已删除')
    await loadRules()
  } catch (e: any) {
    if (e !== 'cancel' && e !== 'close') throw e
  } finally {
    loading.value = false
  }
}

async function preview() {
  loading.value = true
  try {
    const resp: any = await datasetApi.previewScope(props.datasetId)
    previewResult.value = resp?.data ?? resp
  } catch {
    previewResult.value = null
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
code { background: #f5f7fa; padding: 1px 6px; border-radius: 3px; font-size: 12px; }
.el-row { margin-bottom: 0; }
</style>