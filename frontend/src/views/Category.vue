<!--
  Copyright (C) 2026 CustomReport Authors
  SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
-->
﻿<template>
  <div class="page">
    <div class="toolbar">
      <el-button type="primary" @click="openCreate(null)">+ 新增顶级分类</el-button>
      <el-button @click="reload">刷新</el-button>
      <span class="tip">提示: 可拖拽节点改变父级或排序</span>
    </div>

    <el-card>
      <el-tree
        ref="treeRef"
        :data="tree"
        :props="{ label: 'name', children: 'children' }"
        node-key="id"
        default-expand-all
        :draggable="true"
        :allow-drop="allowDrop"
        :allow-drag="allowDrag"
        @node-drop="onDrop"
        empty-text="暂无分类"
      >
        <template #default="{ node, data }">
          <span class="tree-row">
            <span class="label">
              <el-icon style="margin-right:4px; color:#909399"><Folder /></el-icon>
              <span>{{ node.label }}</span>
              <el-tag v-if="data.totalReportCount" size="small" type="info" effect="plain" style="margin-left:8px">
                {{ data.totalReportCount }} 报表
              </el-tag>
            </span>
            <span class="ops">
              <el-button link type="primary" size="small" @click="openCreate(data)">+ 子分类</el-button>
              <el-button link type="primary" size="small" @click="openEdit(data)">编辑</el-button>
              <el-button link type="danger"  size="small" @click="remove(data)">删除</el-button>
              <el-button link type="warning" size="small" @click="openPermission(data)">权限</el-button>
            </span>
          </span>
        </template>
      </el-tree>
    </el-card>

    <el-dialog v-model="dlgVisible" :title="form.id ? '编辑分类' : '新增分类'" width="480px">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="100px">
        <el-form-item label="父分类">
          <el-tree-select
            v-model="form.parentId"
            :data="parentOptions"
            :props="treeProps"
            node-key="id"
            check-strictly
            clearable
            placeholder="顶级分类"
            style="width:100%"
          />
        </el-form-item>
        <el-form-item label="名称" prop="name">
          <el-input v-model="form.name" />
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="form.sortOrder" :min="0" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dlgVisible = false">取消</el-button>
        <el-button type="primary" @click="submit">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="permDlgVisible" :title="`分类权限 - ${permCategoryName}`" width="520px">
      <el-alert type="info" :closable="false" style="margin-bottom:12px">
        勾选哪些角色可以查看此分类下的报表。SUPER_ADMIN 始终拥有所有权限。
      </el-alert>
      <el-checkbox-group v-model="permGrantedRoleIds">
        <div v-for="r in permRoles" :key="r.id" class="role-row">
          <el-checkbox :value="r.id" :disabled="r.code === 'SUPER_ADMIN'">
            <span>{{ r.name }} <el-tag size="small" effect="plain">{{ r.code }}</el-tag></span>
          </el-checkbox>
        </div>
      </el-checkbox-group>
      <template #footer>
        <el-button @click="permDlgVisible = false">取消</el-button>
        <el-button type="primary" @click="savePermission">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, computed, onMounted } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Folder } from '@element-plus/icons-vue'
import { categoryApi, type Category, type CategoryNode } from '@/api/category'
import { categoryPermissionApi, type RoleWithGranted } from '@/api/categoryPermission'

const tree = ref<CategoryNode[]>([])
const treeRef = ref()
const dlgVisible = ref(false)
const formRef = ref<FormInstance>()
const form = reactive<Category>({ parentId: 0, name: '', sortOrder: 0 })
const rules: FormRules = {
  name: [{ required: true, message: '请输入名称' }]
}

// 权限对话框 (M7-D)
const permDlgVisible = ref(false)
const permCategoryId = ref<number | null>(null)
const permCategoryName = ref('')
const permRoles = ref<RoleWithGranted[]>([])
const permGrantedRoleIds = ref<number[]>([])

const treeProps = { value: 'id', label: 'name', children: 'children' } as any
const parentOptions = computed(() => {
  const opts: any[] = [{ id: 0, name: '顶级分类', children: tree.value } as any]
  return opts
})

async function reload() {
  const resp: any = await categoryApi.tree()
  tree.value = resp.data
}

function openCreate(parent: CategoryNode | null) {
  Object.assign(form, { id: undefined, parentId: parent ? parent.id : 0, name: '', sortOrder: 0 })
  dlgVisible.value = true
}

function openEdit(row: CategoryNode) {
  Object.assign(form, { id: row.id, parentId: row.parentId, name: row.name, sortOrder: row.sortOrder })
  dlgVisible.value = true
}

async function submit() {
  if (!formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  try {
    if (form.id) {
      await categoryApi.update(form.id, form)
      ElMessage.success('更新成功')
    } else {
      await categoryApi.create(form)
      ElMessage.success('创建成功')
    }
    dlgVisible.value = false
    reload()
  } catch { /* 拦截器已弹错 */ }
}

async function remove(row: CategoryNode) {
  await ElMessageBox.confirm(
    `确定删除「${row.name}」？${row.children?.length ? '（含子分类将被一起处理）' : ''}`,
    '提示', { type: 'warning' })
  await categoryApi.remove(row.id)
  ElMessage.success('已删除')
  reload()
}

// --- 权限 (M7-D) ---
async function openPermission(row: CategoryNode) {
  permCategoryId.value = row.id
  permCategoryName.value = row.name
  const resp: any = await categoryPermissionApi.rolesOfCategory(row.id)
  permRoles.value = resp.data || []
  permGrantedRoleIds.value = permRoles.value
    .filter((r: RoleWithGranted) => r.granted)
    .map((r: RoleWithGranted) => r.id)
  permDlgVisible.value = true
}

async function savePermission() {
  if (!permCategoryId.value) return
  try {
    await categoryPermissionApi.setRoles(permCategoryId.value, permGrantedRoleIds.value)
    ElMessage.success('权限已保存')
    permDlgVisible.value = false
  } catch { /* 拦截器已弹错 */ }
}

// --- 拖拽 ---
function allowDrag(node: any) {
  return !node.data?.isVirtual
}

function allowDrop(draggingNode: any, dropNode: any, type: string) {
  // 不允许成为自身的子节点
  if (dropNode.data?.id === draggingNode.data?.id) return false
  // 不允许放到内部（inner）以外的层级以防意外结构
  if (type !== 'inner' && type !== 'prev' && type !== 'next') return false
  // 拖到顶级 (parentId=0) 允许
  if (dropNode.data?.id === 0) return true
  return true
}

async function onDrop(draggingNode: any, dropNode: any, dropType: string, event: any) {
  try {
    let newParentId: number
    let newSortOrder: number
    const draggedId = draggingNode.data.id
    if (dropType === 'inner') {
      // 成为 dropNode 的子节点
      newParentId = dropNode.data.id === 0 ? 0 : dropNode.data.id
      const siblings = getSiblings(tree.value, newParentId)
      newSortOrder = siblings.length
    } else {
      // prev/next: 保持原 parent, 插入到 dropNode 旁边
      newParentId = draggingNode.data.parentId ?? 0
      const siblings = getSiblings(tree.value, newParentId)
      const dropIdx = siblings.findIndex(s => s.id === dropNode.data.id)
      newSortOrder = dropType === 'before' ? dropIdx : dropIdx + 1
      // 重新编号
      siblings.forEach((s, i) => { s.sortOrder = i })
    }
    await categoryApi.move(draggedId, newParentId, newSortOrder)
    ElMessage.success('已调整')
    reload()
  } catch (e: any) {
    ElMessage.error(e?.message || '移动失败')
    reload()
  }
}

function getSiblings(nodes: CategoryNode[], parentId: number): CategoryNode[] {
  if (parentId === 0) return nodes
  function find(arr: CategoryNode[]): CategoryNode[] | null {
    for (const n of arr) {
      if (n.id === parentId) return n.children
      const r = find(n.children || [])
      if (r) return r
    }
    return null
  }
  return find(nodes) || []
}

onMounted(reload)
</script>

<style scoped>
.toolbar { margin-bottom: 12px; display: flex; gap: 8px; align-items: center; }
.tip { color: #909399; font-size: 12px; margin-left: auto; }
.tree-row {
  flex: 1; display: flex; justify-content: space-between; align-items: center;
  padding-right: 8px; min-width: 0;
}
.label { display: flex; align-items: center; min-width: 0; }
.label > span { white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.ops { visibility: hidden; flex-shrink: 0; }
.role-row { padding: 6px 0; }
.el-tree-node__content:hover .ops { visibility: visible; }
</style>