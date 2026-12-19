<!--
  Copyright (C) 2026 CustomReport Authors
  SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
-->
<template>
  <div class="page sql-builder">
    <div class="header-bar">
      <span class="title">可视化 SQL 构造器</span>
      <el-button @click="$router.back()">返回</el-button>
      <el-button :loading="previewLoading" :disabled="!canApply" @click="openPreview">试运行</el-button>
      <el-button type="primary" :disabled="!canApply" @click="apply">应用到报表</el-button>
    </div>

    <div class="layout">
      <!-- 左: 数据源 + 表/列树 -->
      <el-card class="col-left" header="数据源">
        <el-select v-model="datasourceId" placeholder="选择数据源" filterable style="width:100%"
                   @change="onDatasourceChange">
          <el-option v-for="d in datasources" :key="d.id" :label="`${d.name} (${d.dbType})`" :value="d.id!" />
        </el-select>
        <el-input v-model="tableKeyword" placeholder="搜索表名 (按 Enter / 等待 300ms 自动搜索)" clearable style="margin-top:8px" @input="onTableKeywordInput" @clear="onTableKeywordInput">`r`n            <template #prefix><el-icon><Search /></el-icon></template>`r`n          </el-input>
        <el-scrollbar style="height: calc(100vh - 280px); margin-top: 8px">
          <div v-for="t in tables" :key="t.name" class="table-block">
            <div class="table-name" @click="loadColumns(t.name)">
              <el-icon style="margin-right:4px"><component :is="t.type === 'VIEW' ? 'View' : 'Grid'" /></el-icon>
              <span>{{ t.name }}</span>
              <el-tag v-if="t.remark" size="small" type="info" effect="plain" style="margin-left:6px">
                {{ t.remark }}
              </el-tag>
            </div>
            <div v-if="expandedTable === t.name" class="col-list">
              <div v-for="c in columnsCache[t.name] || []" :key="c.name" class="col-item"
                   @click="onColumnClick(t.name, c)">
                <span class="col-name">{{ c.name }}</span>
                <el-tag v-if="c.remark" size="small" type="info" effect="plain" style="margin-left:6px">
                  {{ c.remark }}
                </el-tag>
              </div>
            </div>
          </div>
          <el-empty v-if="!tables.length && !tableLoading" :description="datasourceId ? '未匹配到表' : '请选择数据源'" :image-size="60" />
        </el-scrollbar>
      </el-card>

      <!-- 中: SELECT / WHERE / GROUP BY / ORDER BY / LIMIT -->
      <el-card class="col-mid">
        <el-tabs v-model="activeTab">
          <el-tab-pane label="SELECT" name="select">
            <el-button size="small" type="primary" plain @click="activeTab = 'select'" :disabled="!selects.length">SELECT</el-button>
            <el-table :data="selects" size="small" border>
              <el-table-column label="表" width="120">
                <template #default="{ row }">
                  <el-tag size="small">{{ row.table }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="字段" width="160">
                <template #default="{ row }">
                  <el-tag size="small" type="info">{{ row.column }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="聚合" width="100">
                <template #default="{ row }">
                  <el-select v-model="row.aggregate" size="small" placeholder="" clearable style="width:90px">
                    <el-option label="" value="" />
                    <el-option label="COUNT" value="COUNT" />
                    <el-option label="SUM" value="SUM" />
                    <el-option label="AVG" value="AVG" />
                    <el-option label="MIN" value="MIN" />
                    <el-option label="MAX" value="MAX" />
                  </el-select>
                </template>
              </el-table-column>
              <el-table-column label="别名 (AS)">
                <template #default="{ row }">
                  <el-input v-model="row.alias" size="small" placeholder="可选" />
                </template>
              </el-table-column>
              <el-table-column label="" width="60">
                <template #default="{ $index }">
                  <el-button link type="danger" size="small" @click="selects.splice($index, 1)">删</el-button>
                </template>
              </el-table-column>
            </el-table>
            <el-empty v-if="!selects.length" description="点左侧字段 → 加为 SELECT" :image-size="60" />
          </el-tab-pane>

          <el-tab-pane label="WHERE" name="where">
            <el-table :data="wheres" size="small" border>
              <el-table-column label="连接" width="80">
                <template #default="{ row }">
                  <el-select v-model="row.connector" size="small" style="width:64px">
                    <el-option label="AND" value="AND" />
                    <el-option label="OR" value="OR" />
                  </el-select>
                </template>
              </el-table-column>
              <el-table-column label="字段" width="160">
                <template #default="{ row }">
                  <el-tag size="small" type="info">{{ row.table }}.{{ row.column }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="运算符" width="120">
                <template #default="{ row }">
                  <el-select v-model="row.op" size="small">
                    <el-option v-for="o in WHERE_OPS" :key="o" :label="o" :value="o" />
                  </el-select>
                </template>
              </el-table-column>
              <el-table-column label="值 (用 #{name} 表示参数)">
                <template #default="{ row }">
                  <el-input v-model="row.value" size="small" placeholder="值 / #{paramName}" />
                </template>
              </el-table-column>
              <el-table-column label="" width="60">
                <template #default="{ $index }">
                  <el-button link type="danger" size="small" @click="wheres.splice($index, 1)">删</el-button>
                </template>
              </el-table-column>
            </el-table>
            <el-empty v-if="!wheres.length" description="点左侧字段 → 加为 WHERE" :image-size="60" />
          </el-tab-pane>

          <el-tab-pane label="GROUP BY" name="group">
            <el-table :data="groups" size="small" border>
              <el-table-column label="表" width="120">
                <template #default="{ row }">
                  <el-tag size="small">{{ row.table }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="字段">
                <template #default="{ row }">
                  <el-tag size="small" type="info">{{ row.column }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="" width="60">
                <template #default="{ $index }">
                  <el-button link type="danger" size="small" @click="groups.splice($index, 1)">删</el-button>
                </template>
              </el-table-column>
            </el-table>
            <el-empty v-if="!groups.length" description="点左侧字段 → 加为 GROUP BY" :image-size="60" />
          </el-tab-pane>

          <el-tab-pane label="ORDER BY" name="order">
            <el-table :data="orders" size="small" border>
              <el-table-column label="表" width="120">
                <template #default="{ row }">
                  <el-tag size="small">{{ row.table }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="字段" width="160">
                <template #default="{ row }">
                  <el-tag size="small" type="info">{{ row.column }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="方向" width="100">
                <template #default="{ row }">
                  <el-select v-model="row.dir" size="small" style="width:80px">
                    <el-option label="ASC" value="ASC" />
                    <el-option label="DESC" value="DESC" />
                  </el-select>
                </template>
              </el-table-column>
              <el-table-column label="" width="60">
                <template #default="{ $index }">
                  <el-button link type="danger" size="small" @click="orders.splice($index, 1)">删</el-button>
                </template>
              </el-table-column>
            </el-table>
            <el-empty v-if="!orders.length" description="点左侧字段 → 加为 ORDER BY" :image-size="60" />
          </el-tab-pane>
        </el-tabs>

        <el-card shadow="never" class="limit-card">
          <el-form inline>
            <el-form-item :label="isOracle ? '起始行' : 'OFFSET'">
              <el-input-number v-model="offset" :min="0" :max="999999" :step="10" />
            </el-form-item>
            <el-form-item :label="isOracle ? '结束行' : 'LIMIT'">
              <el-input-number v-model="limit" :min="0" :max="100000" :step="10" />
            </el-form-item><el-form-item label="主表 FROM">
              <el-select v-model="fromTable" placeholder="主表" clearable filterable style="width:200px">
                <el-option v-for="t in tables" :key="t.name" :label="t.name" :value="t.name" />
              </el-select>
            </el-form-item>
          </el-form>
        </el-card>
      </el-card>

      <!-- 右: SQL 预览 -->
      <el-card class="col-right" header="SQL 预览">
        <pre class="sql">{{ generatedSql || '— 暂无可生成的 SQL —' }}</pre>
        <el-divider />
        <h4>将自动创建参数</h4>
        <el-table :data="extractedParams" size="small" border>
          <el-table-column prop="paramName" label="参数名" width="120" />
          <el-table-column label="类型" width="100">
            <template #default="{ row }">
              <el-select v-model="row.paramType" size="small" style="width:90px">
                <el-option label="string" value="string" />
                <el-option label="number" value="number" />
                <el-option label="integer" value="integer" />
                <el-option label="date" value="date" />
                <el-option label="datetime" value="datetime" />
              </el-select>
            </template>
          </el-table-column>
          <el-table-column label="必填" width="60">
            <template #default="{ row }">
              <el-switch v-model="row.isRequired" />
            </template>
          </el-table-column>
          <el-table-column label="标签">
            <template #default="{ row }">
              <el-input v-model="row.paramLabel" size="small" placeholder="展示名" />
            </template>
          </el-table-column>
        </el-table>
      </el-card>
    </div>

    <el-dialog v-model="previewVisible" title="试运行结果" width="80%" top="6vh" destroy-on-close>
      <el-form v-if="previewParamNames.length" inline class="preview-params">
        <el-form-item v-for="name in previewParamNames" :key="name" :label="name">
          <el-input v-model="previewParamValues[name]" size="small" style="width:160px" placeholder="参数值" />
        </el-form-item>
        <el-form-item>
          <el-button size="small" type="primary" :loading="previewLoading" @click="runPreview">执行</el-button>
        </el-form-item>
      </el-form>
      <div v-if="previewResult" class="preview-meta">
        共 {{ previewResult.rows.length }} 行，耗时 {{ previewResult.durationMs }} ms
      </div>
      <el-table v-if="previewResult" :data="previewRows" size="small" border height="420">
        <el-table-column v-for="(c, i) in previewResult.columns" :key="c.key" :label="c.label" :prop="String(i)" min-width="120" show-overflow-tooltip />
      </el-table>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, computed, onMounted, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Grid, View, Search } from '@element-plus/icons-vue'
import { datasourceApi, type Datasource } from '@/api/datasource'
import { sqlBuilderApi, type TableInfo, type ColumnInfo, type SelectItem, type WhereItem, type GroupItem, type OrderItem, type WhereOp, type SqlPreviewResult } from '@/api/sqlBuilder'
import { useReportBuilderStore, type DraftParam } from '@/stores/reportBuilder'

const router = useRouter()
const builder = useReportBuilderStore()

const datasources = ref<Datasource[]>([])
const datasourceId = ref<number | undefined>()
const tables = ref<TableInfo[]>([])
const tableKeyword = ref('')
  const tableLoading = ref(false)
  let searchTimer: number | null = null
const expandedTable = ref<string>('')
const columnsCache = reactive<Record<string, ColumnInfo[]>>({})

const activeTab = ref('select')
const selects = ref<SelectItem[]>([])
const wheres = ref<WhereItem[]>([])
const groups = ref<GroupItem[]>([])
const orders = ref<OrderItem[]>([])
const fromTable = ref<string>('')
const limit = ref<number>(100)
  const offset = ref<number>(0)

  const isOracle = computed(() => {
    const ds = datasources.value.find(d => d.id === datasourceId.value)
    return ds?.dbType === 'oracle'
  })

const WHERE_OPS: WhereOp[] = ['=', '!=', '>', '<', '>=', '<=', 'LIKE', 'NOT LIKE', 'IN', 'NOT IN', 'IS NULL', 'IS NOT NULL']

// 远程搜索: 表列表由 loadTables 按 keyword 加载, 不再本地过滤


const dbType = computed(() => datasources.value.find(d => d.id === datasourceId.value)?.dbType || '')

// 标识符引用: PG 会把未加引号的大写名折叠成小写, 采集表是大写名, 必须加引号才能命中
function quoteIdent(name: string): string {
  if (!name) return name
  const simple = /^[A-Za-z_][A-Za-z0-9_]*$/.test(name)
  const t = dbType.value
  if (t === 'postgresql') {
    return simple && name === name.toLowerCase() ? name : '"' + name.replace(/"/g, '""') + '"'
  }
  if (t === 'oracle') {
    return simple && name === name.toUpperCase() ? name : '"' + name.replace(/"/g, '""') + '"'
  }
  if (t === 'mysql') {
    return simple ? name : '`' + name.replace(/`/g, '``') + '`'
  }
  return simple ? name : '"' + name.replace(/"/g, '""') + '"'
}

const colRef = (table: string, column: string) => `${quoteIdent(table)}.${quoteIdent(column)}`
const quoteAlias = quoteIdent

const generatedSql = computed(() => {
  if (!selects.value.length) return ''
  const cols = selects.value.map(s => {
    let expr = s.aggregate ? `${s.aggregate}(${colRef(s.table, s.column)})` : colRef(s.table, s.column)
    return s.alias ? `${expr} AS ${quoteAlias(s.alias)}` : expr
  })
  const parts: string[] = []
  parts.push('SELECT ' + cols.join(', '))
  if (fromTable.value) parts.push('FROM ' + quoteIdent(fromTable.value))
  if (wheres.value.length) {
    const cond = wheres.value.map((w, i) => {
      const prefix = i === 0 ? '' : ` ${w.connector || 'AND'} `
      let right = w.value
      if (w.op === 'IS NULL' || w.op === 'IS NOT NULL') right = ''
      return `${prefix}${colRef(w.table, w.column)} ${w.op} ${right}`.trim()
    }).join('')
    parts.push('WHERE ' + cond)
  }
  if (groups.value.length) {
    parts.push('GROUP BY ' + groups.value.map(g => colRef(g.table, g.column)).join(', '))
  }
  if (orders.value.length) {
    parts.push('ORDER BY ' + orders.value.map(o => `${colRef(o.table, o.column)} ${o.dir}`).join(', '))
  }
      if (limit.value && limit.value > 0) {
      if (isOracle.value) {
        // Oracle 11g 不支持 LIMIT/OFFSET, 用 ROWNUM 嵌套子查询
        // start=0: 简化为单层 ROWNUM <= n
        // start>0: SELECT * FROM (原SQL, ROWNUM rn) WHERE rn > start AND rn <= start+limit
        if (offset.value <= 0) {
          const rownumCond = `ROWNUM <= ${limit.value}`
          const whereIdx = parts.findIndex(p => p.startsWith('WHERE '))
          if (whereIdx >= 0) parts[whereIdx] = parts[whereIdx] + ' AND ' + rownumCond
          else parts.push('WHERE ' + rownumCond)
        } else {
          const endRow = offset.value + limit.value
          const inner = parts.join('\n')
          return `SELECT * FROM (\n  SELECT t.*, ROWNUM rn FROM (\n    ${inner}\n  ) t WHERE ROWNUM <= ${endRow}\n) WHERE rn > ${offset.value}`
        }
      } else {
        // MySQL/PostgreSQL: LIMIT n OFFSET m
        parts.push(`LIMIT ${limit.value} OFFSET ${offset.value || 0}`)
      }
    }
  return parts.join('\n')
})

const extractedParams = computed<DraftParam[]>(() => {
  // 从 WHERE 的 value 字段提取 #{name}
  const names = new Set<string>()
  wheres.value.forEach(w => {
    const m = w.value?.match(/#\{([a-zA-Z_][a-zA-Z0-9_]*)\}/g)
    m?.forEach(x => names.add(x.slice(2, -1)))
  })
  const existing = new Set(builder.draft?.params?.map(p => p.paramName) || [])
  const list: DraftParam[] = Array.from(names).map(n => {
    const old = builder.draft?.params?.find(p => p.paramName === n)
    return old || {
      paramName: n,
      paramLabel: n,
      paramType: 'string',
      isRequired: true,
      sortOrder: 0
    }
  })
  // 保留已存在但本次没引用的参数 (用户可能想保留)
  builder.draft?.params?.forEach(p => {
    if (!names.has(p.paramName) && !existing.has(p.paramName)) list.push(p)
  })
  return list
})

const canApply = computed(() => !!generatedSql.value && !!fromTable.value)

const previewVisible = ref(false)
const previewLoading = ref(false)
const previewResult = ref<SqlPreviewResult | null>(null)
const previewParamValues = reactive<Record<string, string>>({})
const previewParamNames = computed(() => extractedParams.value.map(p => p.paramName))
const previewRows = computed(() =>
  (previewResult.value?.rows || []).map((r, idx) => {
    const row: Record<string, unknown> = { _idx: idx }
    r.forEach((v, i) => { row[String(i)] = v })
    return row
  })
)

function openPreview() {
  previewResult.value = null
  previewVisible.value = true
  runPreview()
}

async function runPreview() {
  if (!datasourceId.value || !generatedSql.value) return
  const params: Record<string, unknown> = {}
  previewParamNames.value.forEach(n => {
    const v = previewParamValues[n]
    if (v !== undefined && v !== '') params[n] = v
  })
  previewLoading.value = true
  try {
    const resp: any = await sqlBuilderApi.preview(datasourceId.value, generatedSql.value, params, limit.value || 100)
    previewResult.value = resp.data
  } finally {
    previewLoading.value = false
  }
}

let _id = 0
const newId = () => ++_id

async function loadDatasources() {
  const resp: any = await datasourceApi.listAll()
  datasources.value = (resp.data || []).filter((d: Datasource) => d.status === 1)
}

async function onDatasourceChange(id: number | undefined) {
    tableKeyword.value = ''
    columnsCache && Object.keys(columnsCache).forEach(k => delete columnsCache[k])
    if (!id) { tables.value = []; return }
    await loadTables(id, '')
  }

async function loadTables(dsId: number, keyword: string = '') {
    if (!dsId) { tables.value = []; return }
    tableLoading.value = true
    try {
      const resp: any = await sqlBuilderApi.listTables(dsId, keyword)
      tables.value = resp.data || []
    } finally {
      tableLoading.value = false
    }
  }

  function onTableKeywordInput() {
    if (searchTimer) window.clearTimeout(searchTimer)
    searchTimer = window.setTimeout(() => {
      if (datasourceId.value) loadTables(datasourceId.value, tableKeyword.value.trim())
    }, 300)
  }

async function loadColumns(tableName: string) {
  if (expandedTable.value === tableName) { expandedTable.value = ''; return }
  expandedTable.value = tableName
  if (!datasourceId.value) return
  if (columnsCache[tableName]) return
  const resp: any = await sqlBuilderApi.listColumns(datasourceId.value, tableName)
  columnsCache[tableName] = resp.data || []
}

function onColumnClick(table: string, col: ColumnInfo) {
  // 默认加到当前激活的 tab
  if (activeTab.value === 'select') {
    selects.value.push({ id: newId().toString(), table, column: col.name, alias: col.remark || '', aggregate: '' })
  } else if (activeTab.value === 'where') {
    wheres.value.push({
      id: newId().toString(), table, column: col.name,
      op: '=', value: '#{' + col.name + '}',
      connector: wheres.value.length ? 'AND' : 'AND'
    })
  } else if (activeTab.value === 'group') {
    groups.value.push({ id: newId().toString(), table, column: col.name })
  } else if (activeTab.value === 'order') {
    orders.value.push({ id: newId().toString(), table, column: col.name, dir: 'ASC' })
  }
}

function apply() {
  if (!canApply.value) { ElMessage.warning('请至少选择 SELECT 字段和主表'); return }
  builder.setDraft({
    sql: generatedSql.value,
    params: extractedParams.value,
    datasourceId: datasourceId.value
  })
  // 返回原页面 (或新建页)
  const ret = router.options.history.state.back as string | null
  if (ret && ret.startsWith('/reports')) {
    router.push(ret)
  } else {
    router.push('/reports')
  }
}

  // 主表未显式选时, 自动从 SELECT/WHERE/GROUP/ORDER 字段中取首个出现的表名
  watch([selects, wheres, groups, orders], () => {
    if (fromTable.value) return
    const first = selects.value[0]?.table
      || wheres.value[0]?.table
      || groups.value[0]?.table
      || orders.value[0]?.table
    if (first) fromTable.value = first
  }, { deep: true })

onMounted(async () => {
  await loadDatasources()
  // 如果有 draft (从 Report 页跳转过来), 恢复
  if (builder.draft) {
    datasourceId.value = builder.draft.datasourceId
    if (datasourceId.value) {
        await loadTables(datasourceId.value, '')
      }
    // 自动展开主表
    if (builder.draft.sql) {
      fromTable.value = extractFromTable(builder.draft.sql)
    }
  }
})

function extractFromTable(sql: string): string {
  const m = sql.match(/FROM\s+"?([a-zA-Z_][a-zA-Z0-9_]*)"?/i)
  return m ? m[1] : ''
}
</script>

<style scoped>
.sql-builder { padding: 12px; }
.header-bar { display: flex; align-items: center; gap: 12px; margin-bottom: 12px; }
.header-bar .title { font-size: 18px; font-weight: 600; flex: 1; }
.layout { display: grid; grid-template-columns: 280px 1fr 360px; gap: 12px; min-height: calc(100vh - 140px); }
.col-left, .col-mid, .col-right { height: calc(100vh - 140px); overflow: hidden; }
.col-left :deep(.el-card__body) { padding: 12px; }
.table-block { margin-bottom: 4px; }
.table-name { padding: 6px 8px; cursor: pointer; border-radius: 4px; font-weight: 500; display: flex; align-items: center; }
.table-name:hover { background: #f5f7fa; }
.col-list { padding: 4px 0 4px 18px; }
.col-item { padding: 4px 8px; cursor: pointer; border-radius: 4px; display: flex; align-items: center; gap: 6px; font-size: 12px; }
.col-item:hover { background: #ecf5ff; }
.col-name { font-weight: 500; }
.col-type { color: #909399; font-size: 11px; }
.limit-card { margin-top: 12px; }
.sql { background: #1e1e1e; color: #d4d4d4; padding: 12px; border-radius: 4px; font-family: 'Consolas', monospace; font-size: 12px; line-height: 1.6; white-space: pre-wrap; word-break: break-all; max-height: 280px; overflow: auto; }
h4 { margin: 12px 0 8px; font-size: 13px; color: #303133; }
.preview-params { margin-bottom: 4px; }
.preview-meta { margin-bottom: 8px; font-size: 12px; color: #606266; }
</style>
