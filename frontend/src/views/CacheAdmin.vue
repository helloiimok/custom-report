<!--
  Copyright (C) 2026 CustomReport Authors
  SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
-->
<template>
  <div class="page">
    <div class="page-header">
      <div>
        <h2>查询缓存</h2>
        <p class="muted">Caffeine 本地缓存，5 分钟 TTL，最多 500 项</p>
      </div>
      <el-button type="danger" plain @click="clearAll">清空缓存</el-button>
    </div>

    <el-row :gutter="16">
      <el-col :span="6">
        <el-card shadow="never">
          <div class="stat-value">{{ stats.size ?? '-' }}</div>
          <div class="stat-label">当前缓存数</div>
        </el-card>
      </el-col>
      <el-col :span="6">
        <el-card shadow="never">
          <div class="stat-value">{{ stats.requestCount ?? '-' }}</div>
          <div class="stat-label">总请求数</div>
        </el-card>
      </el-col>
      <el-col :span="6">
        <el-card shadow="never">
          <div class="stat-value">{{ formatRate(stats.hitRate) }}</div>
          <div class="stat-label">命中率</div>
        </el-card>
      </el-col>
      <el-col :span="6">
        <el-card shadow="never">
          <div class="stat-value">{{ stats.evictionCount ?? '-' }}</div>
          <div class="stat-label">淘汰数</div>
        </el-card>
      </el-col>
    </el-row>

    <el-card shadow="never" style="margin-top:16px">
      <template #header><span>精细清缓存</span></template>
      <el-select v-model="selectedDatasourceId" filterable placeholder="选择数据源" style="width:300px">
        <el-option v-for="ds in datasources" :key="ds.id" :label="ds.name" :value="ds.id!" />
      </el-select>
      <el-button type="warning" plain style="margin-left:12px" @click="clearByDatasource">按数据源清缓存</el-button>
      <p class="muted" style="margin-top:8px">数据源结构变更或报表定义修改后，可按数据源精细清除相关缓存，避免全清影响其他报表。</p>
    </el-card>

    <el-card shadow="never" style="margin-top:16px">
      <template #header>
        <span>缓存 Key 列表</span>
        <el-button link type="primary" style="margin-left:12px" size="small" @click="loadKeys">刷新</el-button>
      </template>
      <div v-if="loading">加载中...</div>
      <div v-else-if="keys.length === 0">
        <el-empty description="暂无缓存" />
      </div>
      <div v-else>
        <div v-for="key in keys" :key="key" class="cache-key-row">
          <code style="font-size:12px;word-break:break-all">{{ key }}</code>
        </div>
      </div>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { cacheApi, type CacheStats } from '@/api/cache'
import { datasourceApi, type Datasource } from '@/api/datasource'

const loading = ref(false)
const stats = ref<CacheStats>({} as CacheStats)
const keys = ref<string[]>([])
const datasources = ref<Datasource[]>([])
const selectedDatasourceId = ref<number | undefined>()

async function loadDatasources() {
  try {
    const resp: any = await datasourceApi.listAll()
    datasources.value = (resp?.data ?? resp) || []
  } catch { datasources.value = [] }
}

async function clearByDatasource() {
  if (!selectedDatasourceId.value) { ElMessage.warning('请选择数据源'); return }
  try {
    await ElMessageBox.confirm('确定清空该数据源的所有查询缓存？', '确认', { type: 'warning' })
    await cacheApi.clearByDatasource(selectedDatasourceId.value)
    ElMessage.success('已清空该数据源缓存')
    await loadStats()
    await loadKeys()
  } catch (e: any) {
    if (e !== 'cancel' && e !== 'close') throw e
  }
}

function formatRate(rate?: number) {
  if (rate == null) return '-'
  return (rate * 100).toFixed(1) + '%'
}

async function loadStats() {
  try {
    const resp: any = await cacheApi.stats()
    stats.value = (resp?.data ?? resp) || {}
  } catch { stats.value = {} as CacheStats }
}

async function loadKeys() {
  loading.value = true
  try {
    const resp: any = await cacheApi.keys()
    keys.value = (resp?.data ?? resp) || []
  } catch { keys.value = [] }
  finally { loading.value = false }
}

async function clearAll() {
  try {
    await ElMessageBox.confirm('确定清空所有查询缓存？', '清空确认', { type: 'warning' })
    await cacheApi.clear()
    ElMessage.success('缓存已清空')
    await loadStats()
    await loadKeys()
  } catch (e: any) {
    if (e !== 'cancel' && e !== 'close') throw e
  }
}

onMounted(() => { loadStats(); loadKeys(); loadDatasources() })
</script>

<style scoped>
.page { display:flex; flex-direction:column; gap:12px; }
.page-header { display:flex; align-items:center; justify-content:space-between; }
h2 { margin:0 0 4px; }
.muted { margin:0; color:#909399; font-size:13px; }
.stat-value { font-size:28px; font-weight:700; color:#409eff; text-align:center; padding:8px 0 4px; }
.stat-label { text-align:center; color:#909399; font-size:13px; padding-bottom:12px; }
.cache-key-row { padding:6px 0; border-bottom:1px solid #f0f0f0; }
.cache-key-row:last-child { border-bottom:none; }
</style>