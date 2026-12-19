<!--
  Copyright (C) 2026 CustomReport Authors
  SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
-->
<template>
  <div class="page">
    <div class="page-header">
      <div>
        <h2>{{ dashboard?.name || '数据看板' }}</h2>
        <p class="muted">{{ dashboard?.description || '组合报表分析结果' }}</p>
      </div>
      <div class="actions">
        <el-button @click="router.push('/dashboards')">返回列表</el-button>
        <el-button v-if="dashboard" :loading="exporting" @click="exportPdf">导出 PDF</el-button>
        <el-button v-if="dashboard" plain @click="shareVisible = true">分享</el-button>
        <el-button v-if="dashboard" type="primary" plain @click="router.push(`/dashboards/edit/${dashboard.id}`)">编辑看板</el-button>
      </div>
    </div>

    <ShareDialog v-if="dashboard" v-model:visible="shareVisible" :target-id="dashboard.id!" @close="shareVisible = false" />

    <el-card v-if="dashboard?.filters?.length" shadow="never">
      <el-form inline label-width="80px">
        <el-form-item v-for="filter in dashboard.filters" :key="filter.id || filter.fieldName" :label="filter.fieldName">
          <DictFilterControl
            v-if="dictCodeFor(filter)"
            v-model="filterValues[filter.fieldName]"
            :dict-code="dictCodeFor(filter)"
            :placeholder="filter.required ? '必填' : '可选'"
            :multiple="filter.filterType === 'multi'"
            style="width: 200px"
          />
          <el-date-picker
            v-else-if="filter.filterType === 'date'"
            v-model="filterValues[filter.fieldName]"
            type="date"
            value-format="YYYY-MM-DD"
            :shortcuts="dateShortcuts"
            placeholder="选择日期"
            style="width: 200px"
          />
          <el-input
            v-else-if="filter.filterType !== 'number'"
            v-model="filterValues[filter.fieldName]"
            :placeholder="filter.required ? '必填' : '可选'"
            clearable
            style="width: 200px"
          />
          <el-input-number v-else v-model="filterValues[filter.fieldName]" controls-position="right" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="loading" @click="runAll">查询</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-alert v-if="loadError" type="error" :closable="false" show-icon :title="loadError" />

    <div v-if="loading && !dashboard" class="loading"><el-skeleton :rows="6" animated /></div>
    <el-empty v-else-if="!dashboard" description="看板不存在或无权访问" />
    <el-empty v-else-if="!dashboard.widgets?.length" description="看板暂未配置组件" />
    <div v-else class="dashboard-grid" ref="dashboardGridRef">
      <el-card
        v-for="(widget, index) in dashboard.widgets"
        :key="widgetKey(widget, index)"
        class="widget-card"
        shadow="hover"
        :style="widgetStyle(widget)"
      >
        <template #header v-if="showTitleFor(widget)">
          <div class="widget-header">
            <span>{{ widget.title || reportNames[widget.reportId || 0] || `报表 #${widget.reportId || '-'}` }}</span>
            <div style="display:flex; gap:4px; align-items:center">
              <el-button v-if="widget.reportId" link type="primary" :loading="isWidgetLoading(widget)" @click="refreshWidget(widget)">↻ 刷新</el-button>
              <el-button v-if="widget.reportId" link type="primary" @click="router.push(`/reports/execute/${widget.reportId}`)">查看报表</el-button>
            </div>
          </div>
        </template>

        <el-skeleton v-if="isWidgetLoading(widget)" :rows="4" animated />
        <el-alert v-else-if="widgetErrors[widgetKey(widget, index)]" type="warning" :closable="false" :title="widgetErrors[widgetKey(widget, index)]" />
        <template v-else>
          <div v-if="isCompositeWidget(widget)" class="composite-widget">
            <el-alert
              title="合订报表已按子报表结果展示"
              type="info"
              :closable="false"
              show-icon
            />
            <div v-if="widget.widgetType === 'metric'" class="metric-value">
              {{ compositeTotal(widget) }}
              <span>行</span>
            </div>
            <el-card
              v-for="result in compositeResultsFor(widget)"
              :key="result.subReportId"
              class="composite-sub-result"
              shadow="never"
            >
              <template #header>{{ result.subReportName || `子报表 #${result.subReportId}` }}</template>
              <el-alert
                v-if="!result.success"
                type="warning"
                :closable="false"
                :title="result.errorMessage || '子报表执行失败'"
              />
              <template v-else>
                <div class="sub-result-meta">
                  共 {{ result.data?.total || 0 }} 条，耗时 {{ result.data?.durationMs || 0 }}ms
                </div>
                <el-table
                  v-if="widget.widgetType !== 'metric'"
                  :data="compositeTableRows(result)"
                  :cell-class-name="dashCellClass(dashSubKey(result.subReportId))"
                  size="small"
                  stripe
                  max-height="260"
                >
                  <el-table-column
                    v-for="column in (result.data?.columns || [])"
                    :key="column.key"
                    :prop="column.key"
                    :label="column.label || column.key"
                    min-width="120"
                    show-overflow-tooltip
                  />
                </el-table>
              </template>
            </el-card>
            <el-empty v-if="compositeResultsFor(widget).length === 0" description="合订报表暂无子报表结果" :image-size="60" />
          </div>
          <div v-else-if="widget.widgetType === 'metric'" class="metric-value">
            {{ resultFor(widget)?.total ?? 0 }}
            <span>行</span>
          </div>
          <el-table v-else-if="widget.widgetType === 'table'" :data="tableRows(resultFor(widget))" :cell-class-name="dashCellClass(dashKey(widget.reportId || 0))" size="small" stripe max-height="360">
            <el-table-column
              v-for="column in (resultFor(widget)?.columns || [])"
              :key="column.key"
              :prop="column.key"
              :label="column.label || column.key"
              min-width="120"
              show-overflow-tooltip
            />
          </el-table>
          <ReportChart
            v-else-if="chartFor(widget) && resultFor(widget)"
            :config="chartFor(widget)!"
            :result="resultFor(widget)!"
            :height="Math.max(220, (widget.gridH || 3) * 75)"
            @click="onChartClick(widget, $event)"
          />
          <el-empty v-else description="图表组件需要绑定图表配置" :image-size="70" />
        </template>
      </el-card>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { dashboardApi, type Dashboard, type DashboardWidget, type DashboardWidgetDrillConfig } from '@/api/dashboard'
import { reportApi, type ExecuteResult, type Report, type ReportParam } from '@/api/report'
import { compositeApi, type SubReportResult as CompositeSubReportResult } from '@/api/composite'
import { chartApi, type ChartConfig } from '@/api/chart'
import { applyStyleDefs, buildStyleIndex, cellStyleClass, colKeyOf, type StyleIndex } from '@/utils/cellStyle'
import type { CellStyleDef, CellStyles } from '@/api/cellStyle'
import ReportChart from '@/components/ReportChart.vue'
import DictFilterControl from '@/components/DictFilterControl.vue'
import ShareDialog from '@/components/ShareDialog.vue'
import html2canvas from 'html2canvas'
import jsPDF from 'jspdf'
import { ElMessage } from 'element-plus'

const route = useRoute()
const router = useRouter()
const dashboard = ref<Dashboard | null>(null)
const loading = ref(false)
const loadError = ref('')
const filterValues = reactive<Record<string, any>>({})

// 日期筛选器快捷选项（相对时间）
const dateShortcuts = [
  { text: '今天', value: new Date() },
  { text: '昨天', value: () => { const d = new Date(); d.setDate(d.getDate() - 1); return d } },
  { text: '前7天', value: () => { const d = new Date(); d.setDate(d.getDate() - 7); return d } },
  { text: '前30天', value: () => { const d = new Date(); d.setDate(d.getDate() - 30); return d } },
  { text: '本月月初', value: () => new Date(new Date().getFullYear(), new Date().getMonth(), 1) },
  { text: '上月月初', value: () => new Date(new Date().getFullYear(), new Date().getMonth() - 1, 1) }
]
const resultsByReport = reactive<Record<number, ExecuteResult | null>>({})

// ===== 条件样式 (任务6.2): 按报表/子报表独立 key —— Dashboard 多 widget 命名空间互不冲突 =====
const dashStyleIndexes = reactive<Record<string, StyleIndex>>({})
function dashKey(reportId: number) { return `dash-${reportId}` }
function dashSubKey(subReportId: number) { return `dash-sub-${subReportId}` }
function registerDashStyles(key: string, d: any) {
  const defs: CellStyleDef[] | null | undefined = d?.styleDefs
  const cells: CellStyles | null | undefined = d?.cellStyles
  dashStyleIndexes[key] = buildStyleIndex(cells ?? null)
  applyStyleDefs(key, defs ?? null)
}
function dashCellClass(key: string) {
  return ({ row, column }: { row: any; column: any }) =>
    cellStyleClass(key, dashStyleIndexes[key] ?? new Map(), colKeyOf(column), row?.__idx)
}
const compositeResultsByReport = reactive<Record<number, CompositeSubReportResult[]>>({})
const reportNames = reactive<Record<number, string>>({})
const reportIsComposite = reactive<Record<number, boolean>>({})
const chartConfigs = reactive<Record<number, ChartConfig | null>>({})
const widgetErrors = reactive<Record<string, string>>({})
const pendingReports = reactive<Record<number, boolean>>({})
const shareVisible = ref(false)
const exporting = ref(false)
const dashboardGridRef = ref<HTMLElement | null>(null)

function unwrap<T = any>(resp: any): T {
  return (resp?.data ?? resp) as T
}

function widgetKey(widget: DashboardWidget, index: number) {
  return String(widget.id || `${widget.reportId || 'widget'}-${index}`)
}

function widgetStyle(widget: DashboardWidget) {
  const x = Math.max(0, widget.gridX || 0) + 1
  const y = Math.max(0, widget.gridY || 0) + 1
  const w = Math.min(12, Math.max(1, widget.gridW || 6))
  const h = Math.max(1, widget.gridH || 3)
  return { gridColumn: `${x} / span ${w}`, gridRow: `${y} / span ${h}` }
}

function resultFor(widget: DashboardWidget) {
  return widget.reportId ? resultsByReport[widget.reportId] : null
}

function isCompositeWidget(widget: DashboardWidget) {
  return widget.reportId ? reportIsComposite[widget.reportId] === true : false
}

function compositeResultsFor(widget: DashboardWidget) {
  return widget.reportId ? compositeResultsByReport[widget.reportId] || [] : []
}

function compositeTotal(widget: DashboardWidget) {
  return compositeResultsFor(widget)
    .filter(result => result.success)
    .reduce((total, result) => total + (result.data?.total || 0), 0)
}

function compositeTableRows(result: CompositeSubReportResult) {
  if (!result.data?.columns || !result.data.rows) return []
  return result.data.rows.map((row, idx) => {
    const item: Record<string, any> = {}
    result.data!.columns.forEach((column, index) => { item[column.key] = row[index] })
    item.__idx = idx
    return item
  })
}

function normalizeParamKey(value: string | undefined) {
  return (value || '').trim().toLowerCase().replace(/[\s_\-（）()]/g, '')
}

function executionParams(params: ReportParam[]) {
  const result: Record<string, any> = { ...filterValues }
  for (const param of params) {
    const paramKey = normalizeParamKey(param.paramName)
    const labelKey = normalizeParamKey(param.paramLabel)
    if (!paramKey && !labelKey) continue
    const matched = Object.entries(filterValues).find(([fieldName]) => {
      const fieldKey = normalizeParamKey(fieldName)
      if (!fieldKey) return false
      return fieldKey === paramKey
        || fieldKey === labelKey
        || (labelKey.length > fieldKey.length && labelKey.startsWith(fieldKey))
        || (paramKey.length > fieldKey.length && paramKey.startsWith(fieldKey))
    })
    if (matched) result[param.paramName] = matched[1]
  }
  return result
}

function chartFor(widget: DashboardWidget) {
  return widget.id ? chartConfigs[widget.id] : null
}

function parseConfigJson(json: any): Record<string, any> {
  if (!json) return {}
  if (typeof json === 'string') {
    try { return JSON.parse(json) } catch { return {} }
  }
  return typeof json === 'object' ? json : {}
}

function dictCodeFor(filter: any): string {
  const cfg = parseConfigJson(filter.configJson)
  return cfg.dictCode || ''
}

function drillConfigFor(widget: DashboardWidget): DashboardWidgetDrillConfig | null {
  const cfg = parseConfigJson(widget.configJson)
  return cfg.drillConfig ?? null
}

function showTitleFor(widget: DashboardWidget): boolean {
  return parseConfigJson(widget.configJson).showTitle !== false
}

async function exportPdf() {
  const target = dashboardGridRef.value
  if (!target) return
  exporting.value = true
  try {
    const canvas = await html2canvas(target, { scale: 2, useCORS: true, backgroundColor: '#fff' })
    const img = canvas.toDataURL('image/png')
    const pdf = new jsPDF('p', 'mm', 'a4')
    const pageW = pdf.internal.pageSize.getWidth()
    const pageH = pdf.internal.pageSize.getHeight()
    const imgW = pageW
    const imgH = (canvas.height * imgW) / canvas.width
    if (imgH <= pageH) {
      pdf.addImage(img, 'PNG', 0, 0, imgW, imgH)
    } else {
      let position = 0
      let remaining = imgH
      while (remaining > 0) {
        pdf.addImage(img, 'PNG', 0, position, imgW, imgH)
        remaining -= pageH
        position -= pageH
        if (remaining > 0) pdf.addPage()
      }
    }
    pdf.save(`${dashboard.value?.name || '看板'}.pdf`)
    ElMessage.success('已导出 PDF')
  } catch (e: any) {
    ElMessage.error('导出失败: ' + (e?.message || e))
  } finally {
    exporting.value = false
  }
}

function onChartClick(widget: DashboardWidget, payload: { column: string; value: string; seriesName?: string }) {
  const drill = drillConfigFor(widget)
  if (!drill || !drill.enabled || !drill.targetReportId) return
  const targetReportId = drill.targetReportId
  const query: Record<string, string> = {}
  // 1. 按 drill 参数映射构建查询参数
  for (const mapping of drill.params || []) {
    if (!mapping.paramName) continue
    let paramValue: string | undefined
    if (mapping.source === 'x') {
      paramValue = payload.value
    } else if (mapping.source === 'series') {
      paramValue = payload.seriesName || payload.value
    }
    if (paramValue) {
      query[mapping.paramName] = paramValue
    }
  }
  // 2. 携带当前 Dashboard 筛选器值（未在 drill 中覆盖的）
  for (const [key, val] of Object.entries(filterValues)) {
    if (val != null && val !== '' && !(key in query)) {
      query[key] = String(val)
    }
  }
  if (Object.keys(query).length > 0) {
    const params = new URLSearchParams(query).toString()
    router.push(`/reports/execute/${targetReportId}?${params}`)
  } else {
    router.push(`/reports/execute/${targetReportId}`)
  }
}

function isWidgetLoading(widget: DashboardWidget) {
  return widget.reportId ? pendingReports[widget.reportId] : false
}

function tableRows(result: ExecuteResult | null) {
  if (!result?.columns || !result.rows) return []
  return result.rows.map((row, idx) => {
    const item: Record<string, any> = {}
    result.columns.forEach((column, index) => { item[column.key] = row[index] })
    item.__idx = idx
    return item
  })
}

function defaultFilters() {
  for (const filter of dashboard.value?.filters || []) {
    const value = filter.defaultValue
    if (value == null) filterValues[filter.fieldName] = ''
    else if (typeof value === 'string') {
      try { filterValues[filter.fieldName] = JSON.parse(value) } catch { filterValues[filter.fieldName] = value }
    } else filterValues[filter.fieldName] = value
  }
}

async function loadChart(widget: DashboardWidget) {
  if (!widget.id || !widget.reportId || !widget.chartConfigId) return
  const resp: any = await chartApi.list(widget.reportId)
  const charts = unwrap<ChartConfig[]>(resp) || []
  chartConfigs[widget.id] = charts.find(chart => chart.id === widget.chartConfigId) || null
}

async function loadReport(reportId: number, widgets: DashboardWidget[]) {
  if (pendingReports[reportId]) return
  pendingReports[reportId] = true
  try {
    const infoResp: any = await reportApi.get(reportId)
    const info = unwrap<Report>(infoResp)
    reportNames[reportId] = info?.name || `报表 #${reportId}`
    reportIsComposite[reportId] = Boolean(info?.isComposite)
    let params = info?.params || []
    if (info?.isComposite) {
      const mergedParamsResp: any = await compositeApi.mergedParams(reportId)
      params = unwrap<ReportParam[]>(mergedParamsResp) || []
      const compositeResp: any = await compositeApi.executeAll(reportId, executionParams(params))
      compositeResultsByReport[reportId] = unwrap<CompositeSubReportResult[]>(compositeResp) || []
      ;(compositeResultsByReport[reportId] || []).forEach(r => {
        if (r.success) registerDashStyles(dashSubKey(r.subReportId), (r as any).data)
      })
    } else {
      const execResp: any = await reportApi.execute(reportId, executionParams(params))
      resultsByReport[reportId] = unwrap<ExecuteResult>(execResp)
      registerDashStyles(dashKey(reportId), resultsByReport[reportId])
      await Promise.all(widgets.filter(widget => widget.reportId === reportId).map(loadChart))
    }
  } catch (error: any) {
    const message = error?.message || '报表执行失败'
    for (const widget of widgets.filter(item => item.reportId === reportId)) {
      widgetErrors[widgetKey(widget, widgets.indexOf(widget))] = message
    }
  } finally {
    pendingReports[reportId] = false
  }
}

async function runAll() {
  if (!dashboard.value) return
  loadError.value = ''
  Object.keys(widgetErrors).forEach(key => delete widgetErrors[key])
  Object.keys(resultsByReport).forEach(key => delete resultsByReport[Number(key)])
  Object.keys(compositeResultsByReport).forEach(key => delete compositeResultsByReport[Number(key)])
  Object.keys(reportIsComposite).forEach(key => delete reportIsComposite[Number(key)])
  const widgets = dashboard.value.widgets || []
  const reportIds = [...new Set(widgets.map(widget => widget.reportId).filter((id): id is number => Boolean(id)))]
  await Promise.all(reportIds.map(reportId => loadReport(reportId, widgets)))
}

/** 刷新单个组件：清除该组件所属报表的缓存，重新执行 */
async function refreshWidget(widget: DashboardWidget) {
  if (!widget.reportId) return
  const rid = widget.reportId
  delete resultsByReport[rid]
  delete compositeResultsByReport[rid]
  delete reportIsComposite[rid]
  delete widgetErrors[widgetKey(widget, 0)]
  await loadReport(rid, [widget])
}

async function load() {
  loading.value = true
  loadError.value = ''
  try {
    const resp: any = await dashboardApi.get(Number(route.params.id))
    dashboard.value = unwrap<Dashboard>(resp)
    defaultFilters()
    await runAll()
  } catch (error: any) {
    loadError.value = error?.message || '加载看板失败'
  } finally {
    loading.value = false
  }
}

onMounted(load)

// 筛选器值变化时自动重查（debounce 300ms，只在看板加载完成后生效）
let filterDebounceTimer: ReturnType<typeof setTimeout> | null = null
watch(
  () => ({ ...filterValues }),
  () => {
    if (!dashboard.value) return
    if (filterDebounceTimer) clearTimeout(filterDebounceTimer)
    filterDebounceTimer = setTimeout(() => {
      runAll()
    }, 300)
  },
  { deep: true }
)
</script>

<style scoped>
.page { display: flex; flex-direction: column; gap: 16px; }
.page-header { display: flex; align-items: center; justify-content: space-between; }
.actions { display: flex; gap: 8px; }
h2 { margin: 0 0 6px; }
.muted { margin: 0; color: #909399; font-size: 13px; }
.dashboard-grid {
  display: grid;
  grid-template-columns: repeat(12, minmax(0, 1fr));
  grid-auto-rows: 120px;
  gap: 16px;
  align-items: stretch;
}
.widget-card { min-width: 0; overflow: hidden; }
.widget-card :deep(.el-card__body) { height: calc(100% - 58px); overflow: auto; }
.widget-header { display: flex; align-items: center; justify-content: space-between; gap: 8px; }
.metric-value { padding: 32px 12px; text-align: center; color: var(--cr-primary); font-size: 42px; font-weight: 600; }
.metric-value span { margin-left: 6px; color: #909399; font-size: 14px; font-weight: normal; }
.composite-widget { display: flex; flex-direction: column; gap: 8px; }
.composite-sub-result :deep(.el-card__header) { padding: 8px 12px; font-size: 13px; }
.composite-sub-result :deep(.el-card__body) { height: auto; overflow: visible; }
.sub-result-meta { color: #606266; font-size: 12px; margin-bottom: 6px; }
.loading { padding: 24px; }
@media (max-width: 1000px) {
  .dashboard-grid { grid-template-columns: repeat(6, minmax(0, 1fr)); }
}
@media (max-width: 700px) {
  .dashboard-grid { display: flex; flex-direction: column; }
  .widget-card { min-height: 320px; }
}
</style>
