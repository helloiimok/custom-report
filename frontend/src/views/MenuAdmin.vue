<!--
  Copyright (C) 2026 CustomReport Authors
  SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
-->
<template>
  <div class="menu-admin" v-loading="loading">
    <aside class="menu-tree-pane">
      <div class="toolbar">
        <el-button :icon="Plus" title="新增目录" aria-label="新增目录" @click="createDirectory" />
        <el-button :icon="Link" title="新增页面入口" aria-label="新增页面入口" @click="createPage" />
        <el-button :icon="Refresh" title="恢复内置菜单" aria-label="恢复内置菜单" @click="resetDefaults" />
      </div>
      <el-tree
        ref="treeRef"
        :data="tree"
        node-key="id"
        :props="{ label: 'title', children: 'children' }"
        default-expand-all
        highlight-current
        draggable
        :allow-drop="allowDrop"
        @node-click="selectNode"
        @node-drop="moveNode"
      >
        <template #default="{ data }">
          <span class="tree-label">
            <el-icon><component :is="iconFor(data.icon)" /></el-icon>
            <span>{{ data.title }}</span>
            <el-tag v-if="data.category === 'VIP'" size="small" type="warning" effect="plain">VIP</el-tag>
            <el-tag v-if="!data.enabled" size="small" type="info" effect="plain">停用</el-tag>
          </span>
        </template>
      </el-tree>
    </aside>

    <section class="editor-pane">
      <el-empty v-if="!selected && !creating" description="选择菜单项，或新增目录和页面入口" :image-size="88" />
      <template v-else>
        <div class="editor-heading">
          <h2>{{ selected?.id ? '编辑菜单' : '新增菜单' }}</h2>
          <el-button v-if="selected?.id && !selected.builtin" type="danger" plain @click="removeSelected">删除</el-button>
        </div>
        <el-form :model="form" label-width="112px" class="menu-form">
          <el-form-item label="菜单类型">
            <el-radio-group v-model="form.menuType" :disabled="Boolean(selected?.builtin)">
              <el-radio-button value="MENU">页面</el-radio-button>
              <el-radio-button value="DIR">目录</el-radio-button>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="菜单编码">
            <el-input v-model="form.code" :disabled="Boolean(selected?.id)" maxlength="64" />
          </el-form-item>
          <el-form-item label="显示名称">
            <el-input v-model="form.title" maxlength="64" />
          </el-form-item>
          <el-form-item v-if="form.menuType === 'MENU'" label="页面路由">
            <el-select v-model="form.path" filterable :disabled="Boolean(selected?.builtin)" @change="applyRoute">
              <el-option v-for="route in routes" :key="route.path" :label="`${route.title} (${route.path})`" :value="route.path" />
            </el-select>
          </el-form-item>
          <el-form-item label="上级目录">
            <el-select v-model="form.parentId" clearable placeholder="顶级菜单" :disabled="protectedEntry">
              <el-option v-for="item in directories" :key="item.id" :label="item.title" :value="item.id" :disabled="item.id === selected?.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="图标">
            <el-select v-model="form.icon" filterable>
              <el-option v-for="name in iconNames" :key="name" :label="name" :value="name">
                <el-icon><component :is="iconFor(name)" /></el-icon><span class="icon-option">{{ name }}</span>
              </el-option>
            </el-select>
          </el-form-item>
          <el-form-item label="菜单分类">
            <el-radio-group v-model="form.category" :disabled="Boolean(form.featureKey) || form.menuType === 'DIR'">
              <el-radio-button value="COMMON">普通</el-radio-button>
              <el-radio-button value="ADMIN">管理</el-radio-button>
              <el-radio-button value="VIP">VIP</el-radio-button>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="所需角色">
            <el-select v-model="roleCodes" multiple filterable clearable placeholder="不限制角色">
              <el-option v-for="role in roleOptions" :key="role.code" :label="`${role.name} (${role.code})`" :value="role.code" />
            </el-select>
          </el-form-item>
          <el-form-item v-if="form.category === 'VIP'" label="未开通时">
            <el-radio-group v-model="form.lockedBehavior">
              <el-radio-button value="LOCK">显示锁定</el-radio-button>
              <el-radio-button value="HIDE">隐藏</el-radio-button>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="显示状态">
            <el-switch v-model="form.visible" active-text="显示" inactive-text="隐藏" :disabled="protectedEntry" />
          </el-form-item>
          <el-form-item label="启用状态">
            <el-switch v-model="form.enabled" active-text="启用" inactive-text="停用" :disabled="protectedEntry" />
          </el-form-item>
          <el-form-item label="備注">
            <el-input v-model="form.remark" maxlength="200" />
          </el-form-item>
        </el-form>
        <div class="editor-footer">
          <span class="muted">{{ selected?.builtin ? '内置页面的路由、授权级别和平台范围固定' : '页面地址仅能选择系统已注册的路由' }}</span>
          <el-button type="primary" :loading="saving" @click="save">保存</el-button>
        </div>
      </template>
    </section>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type TreeInstance } from 'element-plus'
import { Link, Plus, Refresh, Menu as MenuIcon } from '@element-plus/icons-vue'
import * as Icons from '@element-plus/icons-vue'
import { menuApi, type MenuNode, type MenuPayload, type MenuRouteOption } from '@/api/menu'
import { adminRoleApi, type AdminRole } from '@/api/admin'
import { useMenuStore } from '@/stores/menus'

const menuStore = useMenuStore()
const treeRef = ref<TreeInstance>()
const tree = ref<MenuNode[]>([])
const routes = ref<MenuRouteOption[]>([])
const roleOptions = ref<AdminRole[]>([])
const selected = ref<MenuNode | null>(null)
const creating = ref(false)
const loading = ref(false)
const saving = ref(false)
const roleCodes = ref<string[]>([])
const iconNames = ['Menu', 'HomeFilled', 'DataBoard', 'Tickets', 'Checked', 'Bell', 'Coin', 'Histogram', 'Document', 'Folder', 'Edit', 'User', 'Connection', 'Collection', 'Files', 'Download', 'MagicStick', 'Operation', 'OfficeBuilding', 'Promotion', 'Printer', 'Clock', 'Share', 'Link', 'Odometer', 'DataAnalysis', 'Monitor', 'Setting', 'Star']
const protectedEntry = computed(() => ['home', 'admin-menus'].includes(selected.value?.code || ''))
const directories = computed(() => {
  const result: MenuNode[] = []
  const visit = (nodes: MenuNode[]) => nodes.forEach(node => {
    if (node.menuType === 'DIR') result.push(node)
    visit(node.children || [])
  })
  visit(tree.value)
  return result
})
const form = reactive({
  parentId: null as number | null, code: '', title: '', path: null as string | null,
  icon: 'Menu', category: 'COMMON' as MenuNode['category'], menuType: 'MENU' as MenuNode['menuType'],
  featureKey: null as string | null, requiredRoles: '', platformOnly: false, sortOrder: 0,
  visible: true, enabled: true, lockedBehavior: 'LOCK' as MenuNode['lockedBehavior'], remark: ''
})

function iconFor(name: string) {
  return (Icons as Record<string, unknown>)[name] || MenuIcon
}
function flatten(nodes: MenuNode[]): MenuNode[] {
  return nodes.flatMap(node => [node, ...flatten(node.children || [])])
}
function assign(node: MenuNode | null) {
  creating.value = false
  selected.value = node
  Object.assign(form, node ? {
    parentId: node.parentId, code: node.code, title: node.title, path: node.path,
    icon: node.icon, category: node.category, menuType: node.menuType,
    featureKey: node.featureKey, requiredRoles: node.requiredRoles,
    platformOnly: node.platformOnly, sortOrder: node.sortOrder,
    visible: node.visible, enabled: node.enabled, lockedBehavior: node.lockedBehavior,
    remark: node.remark || ''
  } : {
    parentId: null, code: '', title: '', path: null, icon: 'Menu', category: 'COMMON',
    menuType: 'MENU', featureKey: null, requiredRoles: '', platformOnly: false,
    sortOrder: flatten(tree.value).length * 10, visible: true, enabled: true,
    lockedBehavior: 'LOCK', remark: ''
  })
  roleCodes.value = form.requiredRoles ? form.requiredRoles.split(',').filter(Boolean) : []
}
function selectNode(node: MenuNode) { assign(node) }
async function reload() {
  loading.value = true
  try {
    const [treeResponse, routeResponse, rolesResponse] = await Promise.all([
      menuApi.tree(), menuApi.routes(), adminRoleApi.options()
    ])
    tree.value = treeResponse.data ?? treeResponse
    routes.value = routeResponse.data ?? routeResponse
    roleOptions.value = rolesResponse.data ?? rolesResponse
    if (selected.value?.id) assign(flatten(tree.value).find(item => item.id === selected.value?.id) || null)
  } finally { loading.value = false }
}
function createDirectory() {
  const parent = selected.value?.menuType === 'DIR' ? selected.value.id : null
  assign(null)
  creating.value = true
  form.parentId = parent
  form.menuType = 'DIR'
  form.category = 'COMMON'
}
function createPage() {
  const parent = selected.value?.menuType === 'DIR' ? selected.value.id : null
  assign(null)
  creating.value = true
  form.parentId = parent
  form.menuType = 'MENU'
}
function applyRoute(path: string) {
  const option = routes.value.find(item => item.path === path)
  if (!option) return
  form.featureKey = option.featureKey
  form.category = option.category
  form.platformOnly = option.platformOnly
  form.lockedBehavior = option.lockedBehavior
  form.requiredRoles = option.requiredRoles
  roleCodes.value = option.requiredRoles ? option.requiredRoles.split(',') : []
  if (!selected.value?.id || !selected.value.builtin) {
    const proposed = option.code
    if (!form.code || form.code === selected.value?.code) form.code = proposed
  }
  form.icon = option.icon
}
function payload(): MenuPayload {
  return { ...form, requiredRoles: roleCodes.value.join(','), sortOrder: form.sortOrder }
}
async function save() {
  if (!form.code.trim() || !form.title.trim()) { ElMessage.warning('请填写菜单编码和显示名称'); return }
  if (form.menuType === 'MENU' && !form.path) { ElMessage.warning('请选择已注册的页面路由'); return }
  saving.value = true
  try {
    // 响应拦截器返回完整信封 { code, data }，新增接口的 data 才是新菜单 id
    const response = selected.value?.id
      ? (await menuApi.update(selected.value.id, payload()), null)
      : await menuApi.create(payload())
    const created = response ? (response.data ?? response) : null
    const id = selected.value?.id ?? (typeof created === 'number' ? created : created?.id ?? null)
    ElMessage.success('菜单已保存')
    await reload()
    const saved = flatten(tree.value).find(item => item.id === id)
    if (saved) assign(saved)
    await menuStore.refresh()
  } finally { saving.value = false }
}
async function removeSelected() {
  if (!selected.value?.id || selected.value.builtin) return
  try {
    await ElMessageBox.confirm('删除后无法恢复，是否继续？', '删除菜单', { type: 'warning' })
    await menuApi.remove(selected.value.id)
    assign(null)
    await reload()
    await menuStore.refresh()
  } catch { /* 用户取消 */ }
}
async function resetDefaults() {
  try {
    await ElMessageBox.confirm('恢复所有内置菜单的默认名称、分类和顺序；自定义目录和菜单会保留。继续？', '恢复内置菜单', { type: 'warning' })
    await menuApi.reset()
    assign(null)
    await reload()
    await menuStore.refresh()
    ElMessage.success('内置菜单已恢复')
  } catch { /* 用户取消 */ }
}
function allowDrop(dragging: any, drop: any, type: string) {
  if (dragging.data.builtin && ['home', 'admin-menus'].includes(dragging.data.code)) return false
  if (type === 'inner') return drop.data.menuType === 'DIR'
  return true
}
async function moveNode(dragging: any, drop: any, type: 'before' | 'after' | 'inner') {
  const parentId = type === 'inner' ? drop.data.id : drop.data.parentId ?? null
  const siblings = (parentId == null ? tree.value : flatten(tree.value).find(item => item.id === parentId)?.children || [])
    .filter(item => item.id !== dragging.data.id)
  const targetIndex = siblings.findIndex(item => item.id === drop.data.id)
  const index = type === 'inner' ? siblings.length : Math.max(0, targetIndex + (type === 'after' ? 1 : 0))
  try {
    await menuApi.move(dragging.data.id, parentId, index)
    await reload()
    await menuStore.refresh()
  } catch {
    await reload()
  }
}
onMounted(reload)
</script>

<style scoped>
.menu-admin { display: grid; grid-template-columns: minmax(260px, 34%) minmax(0, 1fr); min-height: calc(100vh - 170px); border: 1px solid #dcdfe6; background: #fff; }
.menu-tree-pane { min-width: 0; padding: 12px; border-right: 1px solid #dcdfe6; }
.toolbar { display: flex; gap: 6px; margin-bottom: 10px; }
.tree-label { display: flex; align-items: center; gap: 8px; min-width: 0; }
.tree-label > span:nth-child(2) { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.editor-pane { min-width: 0; padding: 18px 22px; }
.editor-heading { display: flex; align-items: center; justify-content: space-between; margin-bottom: 18px; }
.editor-heading h2 { margin: 0; font-size: 17px; }
.menu-form { max-width: 720px; }
.menu-form :deep(.el-select) { width: 100%; }
.editor-footer { display: flex; align-items: center; justify-content: space-between; gap: 14px; max-width: 720px; padding-top: 16px; border-top: 1px solid #ebeef5; }
.muted { color: #909399; font-size: 12px; }
.icon-option { margin-left: 8px; }
@media (max-width: 760px) { .menu-admin { grid-template-columns: 1fr; } .menu-tree-pane { border-right: 0; border-bottom: 1px solid #dcdfe6; } .editor-footer { align-items: flex-start; flex-direction: column; } }
</style>
