<!--
  Copyright (C) 2026 CustomReport Authors
  SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
-->
<template>
  <!-- 级联模式 -->
  <el-cascader
    v-if="meta.cascaderMode"
    v-model="internalValue"
    :options="options"
    :props="cascaderProps"
    :placeholder="placeholder"
    :clearable="clearable"
    :multiple="multiple"
    style="width: 100%"
    @change="onChange"
    @expand-change="onCascaderExpand"
  />

  <!-- 树形模式 -->
  <div v-else-if="meta.treeMode" class="tree-select-wrapper">
    <el-tree-select
      v-if="treeReady"
      v-model="internalValue"
      :data="treeCache.rootNodes"
      :props="treeProps"
      node-key="value"
      lazy
      :load="onTreeLazyLoad"
      check-strictly
      :placeholder="placeholder"
      :clearable="clearable"
      :multiple="multiple"
      style="width: 100%"
      :ref="(el: any) => { if (el) treeSelectRef = el }"
      @change="onChange"
      @visible-change="onTreeVisibleChange"
    >
      <template #default="{ data }">
        <span>{{ data.label }}</span>
      </template>
    </el-tree-select>
    <el-input v-else model-value="" placeholder="加载中..." readonly style="width: 100%" />
    <!-- 显示选中值的完整路径 -->
    <div v-if="internalValue && treeReady" class="tree-select-overlay">
      {{ selectedLabel }}
    </div>
  </div>

  <!-- 平铺模式（含远程搜索） -->
  <el-select
    v-else
    v-model="internalValue"
    :loading="loading"
    :remote="meta.remoteSearch"
    :filterable="meta.remoteSearch || true"
    :remote-method="onRemoteSearch"
    :placeholder="placeholder"
    :clearable="clearable"
    :multiple="multiple"
    style="width: 100%"
    @change="onChange"
  >
    <el-option
      v-for="opt in options"
      :key="String(opt.value)"
      :label="opt.label"
      :value="opt.value"
    />
    <el-option
      v-if="!options.length && !loading"
      label="-- 暂未配置字典 --"
      value=""
      disabled
    />
  </el-select>
</template>

<script setup lang="ts">
import { ref, watch, onMounted, computed } from 'vue'
import { dynamicDictApi, type DynamicDict, type DictOption } from '@/api/dynamicDict'

const props = withDefaults(defineProps<{
  modelValue: any
  dictCode: string
  placeholder?: string
  clearable?: boolean
  multiple?: boolean
  /** 只允许访问该节点及其下级（树形模式下生效，用于嵌入场景的范围限制） */
  scopeRootValue?: string
  /** 范围根节点展示名（可选，缺省用字典 label API 查询） */
  scopeRootLabel?: string
}>(), {
  placeholder: '请选择',
  clearable: true,
  multiple: false,
})

const emit = defineEmits<{
  'update:modelValue': [value: any]
}>()

// ===== 状态 =====
const dictMeta = ref<DynamicDict | null>(null)
const options = ref<DictOption[]>([])
const loading = ref(false)

// 树形模式状态
const treeCache = ref<{ rootNodes: DictOption[]; byValue: Record<string, DictOption> }>({
  rootNodes: [],
  byValue: {},
})
const loadedChildren = ref<Record<string, DictOption[]>>({})
const treePaths = ref<Record<string, string>>({})
const treeValueChains = ref<Record<string, string[]>>({})
const treeReady = ref(false)
const treeSelectRef = ref<any>(null)
const treeProps = { value: 'value', label: 'label', children: 'children' }

// ===== 计算属性 =====
const meta = computed(() => ({
  treeMode: !!dictMeta.value?.treeMode,
  cascaderMode: !!dictMeta.value?.cascaderMode,
  remoteSearch: !!dictMeta.value?.remoteSearch,
}))

const cascaderProps = computed(() => ({
  lazy: true,
  lazyLoad: onCascaderLazyLoad,
  value: 'value' as const,
  label: 'label' as const,
  children: 'children' as const,
}))

// 选中值的显示文本（树形模式下显示完整路径）
const selectedLabel = computed(() => {
  const val = internalValue.value
  if (val == null || val === '') return ''
  const path = treePaths.value[String(val)]
  return path || String(val)
})

// ===== 内部 v-model =====
const internalValue = ref(props.modelValue)

watch(() => props.modelValue, (v) => {
  internalValue.value = v
})

watch(() => [props.scopeRootValue, props.scopeRootLabel], ([nextValue, nextLabel], [prevValue]) => {
  if (!nextValue || !meta.value.treeMode) return
  if (String(nextValue) !== String(prevValue)) {
    loadScopedRootNodes()
    return
  }
  applyScopeRootLabel()
})

function onChange(val: any) {
  emit('update:modelValue', val)
}

// ===== 生命周期 =====
onMounted(async () => {
  await loadDictMeta()
  if (meta.value.treeMode) {
    await loadTreeRootNodes()
    treeReady.value = true
    await ensureTreePath()
  } else if (meta.value.cascaderMode) {
    // el-cascader lazy 模式自动处理加载
  } else {
    await loadFlatOptions()
  }
})

// ===== 字典元数据 =====
async function loadDictMeta() {
  if (!props.dictCode) return
  try {
    const resp: any = await dynamicDictApi.getByCode(props.dictCode)
    dictMeta.value = resp.data as DynamicDict
  } catch {
    dictMeta.value = null
  }
}

// ===== 平铺模式 =====
async function loadFlatOptions(parentId?: any, keyword?: string) {
  loading.value = true
  try {
    const resp: any = await dynamicDictApi.options(props.dictCode, parentId, keyword)
    options.value = (resp.data || []) as DictOption[]
  } catch {
    options.value = []
  } finally {
    loading.value = false
  }
}

async function onRemoteSearch(keyword: string) {
  if (!meta.value.remoteSearch) return
  await loadFlatOptions(undefined, keyword)
}

// ===== 树形模式 =====
async function loadTreeRootNodes() {
  loading.value = true
  try {
    if (props.scopeRootValue) {
      await loadScopedRootNodes()
      return
    }
    const rootValue = dictMeta.value?.treeRootValue || '0'
    const resp: any = await dynamicDictApi.options(props.dictCode, rootValue)
    const raw = (resp.data || []) as DictOption[]
    treeCache.value.rootNodes = raw.map((n: DictOption) => {
      const copy: any = { ...n }
      delete copy.children
      copy._fullPath = n.label || String(n.value)
      return copy
    })
    treeCache.value.byValue = {}
    for (const n of treeCache.value.rootNodes) {
      if (n.value != null) {
        treeCache.value.byValue[String(n.value)] = n
        treePaths.value[String(n.value)] = n._fullPath
      }
    }
  } catch {
    treeCache.value.rootNodes = []
  } finally {
    loading.value = false
  }
}

// 范围模式：树根固定为 scopeRootValue，只展示该节点及其下级
async function loadScopedRootNodes() {
  const rootValue = props.scopeRootValue!
  let label = props.scopeRootLabel || String(rootValue)
  if (!props.scopeRootLabel) {
    try {
      const lr: any = await dynamicDictApi.label(props.dictCode, rootValue)
      if (lr.data?.fullPath || lr.data?.label) label = lr.data.fullPath || lr.data.label
    } catch { /* 静默, 回退原始值 */ }
  }
  const resp: any = await dynamicDictApi.options(props.dictCode, rootValue)
  const children = ((resp.data || []) as DictOption[]).map((n: DictOption) => {
    const copy: any = { value: n.value, label: n.label, hasChildren: n.hasChildren }
    return copy
  })
  const scopeNode: any = { value: rootValue, label, hasChildren: children.length > 0, _fullPath: label }
  treeCache.value.rootNodes = [scopeNode]
  treeCache.value.byValue = { [String(rootValue)]: scopeNode }
  loadedChildren.value[String(rootValue)] = children
  treePaths.value[String(rootValue)] = label
  for (const c of children) {
    treePaths.value[String(c.value)] = label + ' / ' + c.label
  }
}

function applyScopeRootLabel() {
  const rootValue = props.scopeRootValue
  if (!rootValue) return
  const key = String(rootValue)
  const label = props.scopeRootLabel || String(rootValue)
  const rootNode = treeCache.value.rootNodes.find((n: any) => String(n.value) === key)
  if (rootNode) {
    rootNode.label = label
    rootNode._fullPath = label
  }
  if (treeCache.value.byValue[key]) {
    treeCache.value.byValue[key].label = label
    treeCache.value.byValue[key]._fullPath = label
  }
  treePaths.value[key] = label
  for (const child of loadedChildren.value[key] || []) {
    treePaths.value[String(child.value)] = label + ' / ' + child.label
  }
}

// 懒加载树节点
async function onTreeLazyLoad(node: any, resolve: (data: any[]) => void) {
  try {
    const realValue = node.data ? node.data.value : node.value
    if ((node.level === 0 && !node.data) || realValue == null || realValue === '') {
      resolve(treeCache.value.rootNodes)
      return
    }
    const key = String(realValue)
    if (loadedChildren.value[key]) {
      resolve(loadedChildren.value[key])
      return
    }
    const resp: any = await dynamicDictApi.children(props.dictCode, realValue)
    const raw = (resp.data || []) as DictOption[]
    const parentPath = treePaths.value[key] || String(realValue)
    const clean = raw.map((child: DictOption) => {
      const copy: any = { ...child }
      delete copy.children
      const childValue = String(child.value)
      if (!treePaths.value[childValue]) {
        treePaths.value[childValue] = parentPath + '-' + (child.label || childValue)
      }
      return copy
    })
    loadedChildren.value[key] = clean
    for (const c of clean) {
      if (c.value != null) treeCache.value.byValue[String(c.value)] = c
    }
    resolve(clean)
  } catch {
    resolve([])
  }
}

// 树形下拉显示时自动展开到选中节点
async function onTreeVisibleChange(visible: boolean) {
  if (!visible || !internalValue.value) return
  await expandTreeToSelected()
}

// 展开到当前选中节点
async function expandTreeToSelected() {
  const treeRef = treeSelectRef.value?.treeRef || treeSelectRef.value
  if (!treeRef || !internalValue.value) return
  const chain = treeValueChains.value[String(internalValue.value)]
  if (!chain || chain.length < 2) return

  await new Promise(r => setTimeout(r, 100))

  // 逐级展开祖先节点
  for (const ancestorValue of chain) {
    try {
      const node = await waitForTreeNode(treeRef, ancestorValue)
      if (node && !node.expanded) {
        if (typeof node.expand === 'function' && node.shouldLoadData?.()) {
          await new Promise<void>((resolve) => node.expand(() => resolve()))
          await new Promise(r => setTimeout(r, 150))
        } else {
          node.expanded = true
          await new Promise(r => setTimeout(r, 80))
        }
      }
    } catch { /* ignore */ }
  }

  try {
    treeRef.setCurrentKey?.(String(internalValue.value))
  } catch { /* ignore */ }
}

async function waitForTreeNode(tree: any, key: string, maxRetries = 15): Promise<any> {
  for (let i = 0; i < maxRetries; i++) {
    try {
      const node = tree.getNode?.(key)
      if (node) return node
    } catch { /* ignore */ }
    await new Promise(r => setTimeout(r, 60))
  }
  return null
}

// 加载选中值的路径信息
async function ensureTreePath() {
  const val = internalValue.value
  if (val == null || String(val) === '') return
  const key = String(val)
  if (treePaths.value[key] && treeValueChains.value[key]) return
  try {
    const resp: any = await dynamicDictApi.label(props.dictCode, val)
    if (resp.data?.fullPath) {
      treePaths.value[key] = resp.data.fullPath
    }
    if (resp.data?.parentValues && Array.isArray(resp.data.parentValues)) {
      treeValueChains.value[key] = resp.data.parentValues.map(String)
    }
  } catch { /* silent */ }
}

// ===== 级联模式 =====
async function onCascaderLazyLoad(node: any, resolve: (data: any[]) => void) {
  // node.root 为 true 表示顶层, 加载根节点
  const parentId = node.root ? undefined : node.data?.value
  try {
    const resp: any = await dynamicDictApi.options(props.dictCode, parentId)
    const items = (resp.data || []) as DictOption[]
    // el-cascader 需要节点有 leaf 属性来表示是否叶子节点; 没有 children 或有 hasChildren=true 时不是叶子
    const result = items.map((item: any) => ({
      ...item,
      leaf: !item.hasChildren && !item.children,
    }))
    resolve(result)
  } catch {
    resolve([])
  }
}

// 级联展开时加载子节点（预填充缓存，已由 lazyLoad 处理）
function onCascaderExpand(nodeValue: any) {
  // el-cascader 的 lazy 模式自动处理加载
}
</script>

<style scoped>
.tree-select-wrapper {
  position: relative;
  width: 100%;
}
.tree-select-overlay {
  position: absolute;
  top: 0;
  left: 0;
  right: 0;
  bottom: 0;
  padding: 0 12px;
  background: #fff;
  border: 1px solid #dcdfe6;
  border-radius: 4px;
  display: flex;
  align-items: center;
  color: #606266;
  font-size: 14px;
  pointer-events: none;
  z-index: 1;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}
</style>
