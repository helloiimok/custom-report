<!--
  Copyright (C) 2026 CustomReport Authors
  SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
-->
<template>
  <div class="page">
    <div class="toolbar">
      <el-button type="primary" @click="openTypeCreate">+ 新增字典类型</el-button>
    </div>

    <div class="layout">
      <div class="left">
        <el-table :data="types" v-loading="loadingType" highlight-current-row @row-click="selectType" border stripe>
          <el-table-column prop="id" label="ID" width="60" />
          <el-table-column prop="typeCode" label="类型编码" min-width="120" />
          <el-table-column prop="typeName" label="类型名称" min-width="140" />
          <el-table-column label="操作" width="100">
            <template #default="{ row }">
              <el-button size="small" link type="danger" @click.stop="deleteType(row as any)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
      </div>
      <div class="right">
        <div class="right-toolbar">
          <span v-if="currentType">字典项: <b>{{ currentType.typeName }}</b> ({{ currentType.typeCode }})</span>
          <el-button v-if="currentType" size="small" type="primary" @click="openItemCreate">+ 新增字典项</el-button>
        </div>
        <el-table :data="items" v-loading="loadingItem" border stripe>
          <el-table-column prop="id" label="ID" width="60" />
          <el-table-column prop="code" label="编码" min-width="120" />
          <el-table-column prop="label" label="标签" min-width="160" />
          <el-table-column prop="sortOrder" label="排序" width="80" />
          <el-table-column label="状态" width="80">
            <template #default="{ row }">
              <el-tag :type="row.status === 1 ? 'success' : 'info'">
                {{ row.status === 1 ? '启用' : '禁用' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="140">
            <template #default="{ row }">
              <el-button size="small" @click="openItemEdit(row as any)">编辑</el-button>
              <el-button size="small" type="danger" @click="deleteItem(row as any)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </div>

    <el-dialog v-model="typeDlg" :title="typeForm.id ? '编辑字典类型' : '新增字典类型'" width="500px">
      <el-form :model="typeForm" label-width="100px">
        <el-form-item label="类型编码"><el-input v-model="typeForm.typeCode" :disabled="!!typeForm.id" /></el-form-item>
        <el-form-item label="类型名称"><el-input v-model="typeForm.typeName" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="typeDlg = false">取消</el-button>
        <el-button type="primary" @click="saveType">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="itemDlg" :title="itemForm.id ? '编辑字典项' : '新增字典项'" width="500px">
      <el-form :model="itemForm" label-width="100px">
        <el-form-item label="编码"><el-input v-model="itemForm.code" :disabled="!!itemForm.id" /></el-form-item>
        <el-form-item label="标签"><el-input v-model="itemForm.label" /></el-form-item>
        <el-form-item label="排序"><el-input-number v-model="itemForm.sortOrder" :min="0" /></el-form-item>
        <el-form-item label="状态">
          <el-switch v-model="itemForm.status" :active-value="1" :inactive-value="0" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="itemDlg = false">取消</el-button>
        <el-button type="primary" @click="saveItem">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { dictApi, type DictType, type DictItem } from '@/api/dict'

const types = ref<DictType[]>([])
const items = ref<DictItem[]>([])
const currentType = ref<DictType | null>(null)
const loadingType = ref(false)
const loadingItem = ref(false)

const typeDlg = ref(false)
const typeForm = reactive<DictType>({ typeCode: '', typeName: '' })

const itemDlg = ref(false)
const itemForm = reactive<DictItem>({ typeCode: '', code: '', label: '', sortOrder: 0, status: 1 })

async function loadTypes() {
  loadingType.value = true
  try { types.value = (await dictApi.listTypes()).data }
  finally { loadingType.value = false }
}

async function selectType(row: any) {
  currentType.value = row
  await loadItems()
}

async function loadItems() {
  if (!currentType.value) { items.value = []; return }
  loadingItem.value = true
  try { items.value = (await dictApi.listItems(currentType.value.typeCode)).data }
  finally { loadingItem.value = false }
}

function openTypeCreate() {
  Object.assign(typeForm, { id: undefined, typeCode: '', typeName: '' })
  typeDlg.value = true
}
async function saveType() {
  if (!typeForm.typeCode || !typeForm.typeName) { ElMessage.warning('编码和名称不能为空'); return }
  try {
    if (typeForm.id) {
      await dictApi.updateType(typeForm.id, typeForm)
    } else {
      await dictApi.createType(typeForm)
    }
    ElMessage.success('保存成功')
    typeDlg.value = false
    loadTypes()
  } catch { /* 拦截器已弹错 */ }
}
async function deleteType(row: any) {
  await ElMessageBox.confirm(`确定删除字典类型「${row.typeName}」？将同时删除该类型下所有字典项。`, '提示', { type: 'warning' })
  try {
    await dictApi.deleteType(row.id!)
    ElMessage.success('已删除')
    if (currentType.value?.id === row.id) currentType.value = null
    loadTypes()
  } catch { /* 拦截器已弹错 */ }
}

function openItemCreate() {
  if (!currentType.value) { ElMessage.warning('请先选择左侧字典类型'); return }
  Object.assign(itemForm, { id: undefined, typeCode: currentType.value.typeCode, code: '', label: '', sortOrder: 0, status: 1 })
  itemDlg.value = true
}
function openItemEdit(row: any) {
  Object.assign(itemForm, row)
  itemDlg.value = true
}
async function saveItem() {
  if (!itemForm.code || !itemForm.label) { ElMessage.warning('编码和标签不能为空'); return }
  try {
    if (itemForm.id) {
      await dictApi.updateItem(itemForm.id, itemForm)
    } else {
      await dictApi.createItem(itemForm)
    }
    ElMessage.success('保存成功')
    itemDlg.value = false
    loadItems()
  } catch { /* 拦截器已弹错 */ }
}
async function deleteItem(row: any) {
  await ElMessageBox.confirm(`确定删除字典项「${row.label}」？`, '提示', { type: 'warning' })
  try {
    await dictApi.deleteItem(row.id!)
    ElMessage.success('已删除')
    loadItems()
  } catch { /* 拦截器已弹错 */ }
}

onMounted(loadTypes)
</script>

<style scoped>
.toolbar { margin-bottom: 12px; }
.layout { display: flex; gap: 12px; }
.left { flex: 0 0 400px; }
.right { flex: 1; }
.right-toolbar { margin-bottom: 12px; display: flex; align-items: center; gap: 12px; }
</style>
