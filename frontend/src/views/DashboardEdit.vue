<!--
  Copyright (C) 2026 CustomReport Authors
  SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
-->
<template>
  <div class="page">
    <div class="page-header">
      <div>
        <h2>{{ isEdit ? '编辑看板' : '新建看板' }}</h2>
        <p class="muted">配置看板元数据、组件布局和公共筛选器</p>
      </div>
      <div class="actions">
        <el-button @click="router.back()">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
        <el-button v-if="isEdit && form.status !== 1 && form.status !== 2" type="success" @click="publishDashboard">发布</el-button>
        <el-button v-if="isEdit && form.status === 1" type="warning" @click="archiveDashboard">归档</el-button>
      </div>
    </div>

    <el-card shadow="never">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-row :gutter="20">
          <el-col :span="8">
            <el-form-item label="名称" prop="name">
              <el-input v-model="form.name" maxlength="100" show-word-limit />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="编码" prop="code">
              <el-input v-model="form.code" maxlength="100" show-word-limit :disabled="isEdit" />
            </el-form-item>
          </el-col>
          <el-col :span="4">
            <el-form-item label="状态">
              <el-switch v-model="statusEnabled" active-text="启用" inactive-text="停用" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="描述">
          <el-input v-model="form.description" type="textarea" :rows="2" maxlength="500" show-word-limit />
        </el-form-item>
      </el-form>
    </el-card>

    <el-card shadow="never">
      <template #header>
        <div class="section-header">
          <span>看板组件</span>
          <el-button type="primary" link @click="addWidget">添加组件</el-button>
        </div>
      </template>
      <el-empty v-if="form.widgets!.length === 0" description="暂未添加组件" />
      <div v-else class="widget-list">
        <div v-for="(widget, index) in form.widgets" :key="widgetKey(widget, index)" class="widget-row">
          <el-form inline label-width="70px">
            <el-form-item label="类型">
              <el-select v-model="widget.widgetType" style="width: 110px">
                <el-option label="表格" value="table" />
                <el-option label="指标卡" value="metric" />
                <el-option label="柱状图" value="bar" />
                <el-option label="折线图" value="line" />
                <el-option label="饼图" value="pie" />
              </el-select>
            </el-form-item>
            <el-form-item label="报表">
              <el-select
                v-model="widget.reportId"
                filterable
                placeholder="选择报表"
                style="width: 260px"
                @change="onReportChange(widget)"
              >
                <el-option
                  v-for="report in reports"
                  :key="report.id"
                  :label="report.isComposite ? `${report.name}（合订报表）` : report.name"
                  :value="report.id!"
                />
              </el-select>
            </el-form-item>
            <el-form-item label="图表">
              <el-select v-model="widget.chartConfigId" clearable placeholder="可选" style="width: 220px">
                <el-option
                  v-for="chart in chartsFor(widget.reportId)"
                  :key="chart.id"
                  :label="chart.name"
                  :value="chart.id!"
                />
              </el-select>
            </el-form-item>
            <el-form-item label="标题">
              <el-input v-model="widget.title" placeholder="默认使用报表名" style="width: 180px" />
              <el-switch v-model="widget.showTitle" active-text="显示标题" style="margin-left:12px" />
            </el-form-item>
            <el-form-item label="布局">
              <el-input-number v-model="widget.gridX" :min="0" :max="11" controls-position="right" />
              <el-input-number v-model="widget.gridY" :min="0" :max="30" controls-position="right" />
              <el-input-number v-model="widget.gridW" :min="1" :max="12" controls-position="right" />
              <el-input-number v-model="widget.gridH" :min="1" :max="10" controls-position="right" />
            </el-form-item>
            <el-form-item>
              <el-button type="danger" link @click="form.widgets!.splice(index, 1)">删除</el-button>
            </el-form-item>
          </el-form>
          <!-- 下钻配置 -->
          <div class="drill-config" v-if="widget.widgetType !== 'metric'">
            <el-checkbox v-model="widget.drillConfig!.enabled" label="启用下钻" size="small" />
            <template v-if="widget.drillConfig!.enabled">
              <el-form inline label-width="100px" style="margin-top:8px">
                <el-form-item label="目标报表">
                  <el-select v-model="widget.drillConfig!.targetReportId" @change="onDrillTargetChange(widget)" filterable placeholder="选择下钻目标报表" style="width:260px">
                    <el-option v-for="r in reports.filter(r => r.id !== widget.reportId)" :key="r.id" :label="r.name" :value="r.id!" />
                  </el-select>
                </el-form-item>
                <div style="margin-top:4px">
                  <el-text size="small" type="info">参数映射</el-text>
                  <div v-for="(p, pi) in widget.drillConfig!.params" :key="pi" class="param-row">
                    <el-select v-model="p.source" size="small" style="width:100px">
                      <el-option label="X轴值" value="x" />
                      <el-option label="Series名" value="series" />
                    </el-select>
                    <el-select v-model="p.paramName" size="small" filterable placeholder="目标参数名" style="width:180px">
                      <el-option v-for="rp in reportParamMap[widget.drillConfig!.targetReportId] || []" :key="rp.paramName" :label="rp.paramLabel || rp.paramName" :value="rp.paramName" />
                    </el-select>
                    <el-button type="danger" link size="small" @click="widget.drillConfig!.params.splice(pi, 1)">×</el-button>
                  </div>
                  <el-button size="small" link @click="widget.drillConfig!.params.push({ source: 'x', paramName: '' })">+ 添加参数映射</el-button>
                </div>
              </el-form>
            </template>
          </div>
        </div>
      </div>
    </el-card>

    <el-card shadow="never">
      <template #header>
        <div class="section-header">
          <span>公共筛选器</span>
          <el-button type="primary" link @click="addFilter">添加筛选器</el-button>
        </div>
      </template>
      <el-empty v-if="form.filters!.length === 0" description="暂未添加公共筛选器" />
      <el-table v-else :data="form.filters" border>
        <el-table-column label="字段名" min-width="180">
          <template #default="{ row }"><el-input v-model="row.fieldName" placeholder="例如 region_code" /></template>
        </el-table-column>
        <el-table-column label="类型" width="160">
          <template #default="{ row }">
            <el-select v-model="row.filterType" style="width: 130px">
              <el-option label="文本" value="text" />
              <el-option label="数字" value="number" />
              <el-option label="日期" value="date" />
              <el-option label="多选" value="multi" />
            </el-select>
          </template>
        </el-table-column>
        <el-table-column label="字典" min-width="200">
          <template #default="{ row }">
            <el-select v-model="row.dictCode" clearable filterable placeholder="选择动态字典" style="width:220px">
              <el-option v-for="dt in dictTypes" :key="dt.code" :label="`${dt.name} (${dt.code})`" :value="dt.code">
                <span>{{ dt.name }} ({{ dt.code }})</span>
                <span v-if="dt.treeMode" style="margin-left:6px; color:#e6a23c; font-size:11px">🌲 树形</span>
                <span v-else-if="dt.cascaderMode" style="margin-left:6px; color:#67c23a; font-size:11px">🔗 级联</span>
                <span v-else style="margin-left:6px; color:#909399; font-size:11px">▨ 平铺</span>
              </el-option>
            </el-select>
          </template>
        </el-table-column>
        <el-table-column label="默认值" min-width="220">
          <template #default="{ row }"><el-input v-model="row.defaultValue" placeholder="可选，多个值用逗号分隔" /></template>
        </el-table-column>
        <el-table-column label="必填" width="90">
          <template #default="{ row }"><el-switch v-model="row.required" /></template>
        </el-table-column>
        <el-table-column label="操作" width="80">
          <template #default="{ $index }"><el-button type="danger" link @click="form.filters!.splice($index, 1)">删除</el-button></template>
        </el-table-column>
      </el-table>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { dashboardApi, type Dashboard, type DashboardFilter, type DashboardWidget, type DashboardWidgetDrillConfig } from '@/api/dashboard'
import { reportApi, type Report, type ReportParam } from '@/api/report'
import { chartApi, type ChartConfig } from '@/api/chart'
import { dynamicDictApi, type DynamicDict } from '@/api/dynamicDict'
import { publishApi } from '@/api/publish'

const route = useRoute()
const router = useRouter()
const formRef = ref<FormInstance>()
const saving = ref(false)
const reports = ref<Report[]>([])
const chartMap = reactive<Record<number, ChartConfig[]>>({})
const dictTypes = ref<DynamicDict[]>([])
const reportParamMap = reactive<Record<number, ReportParam[]>>({})
const isEdit = computed(() => Boolean(route.params.id))

const form = reactive<Dashboard>({
  name: '',
  code: '',
  description: '',
  status: 1,
  widgets: [],
  filters: []
})

const statusEnabled = computed({
  get: () => form.status === 1,
  set: (value: boolean) => { form.status = value ? 1 : 0 }
})

const rules: FormRules = {
  name: [{ required: true, message: '请输入看板名称', trigger: 'blur' }],
  code: [
    { required: true, message: '请输入看板编码', trigger: 'blur' },
    { pattern: /^[A-Za-z][A-Za-z0-9_-]*$/, message: '编码须以字母开头，只能包含字母、数字、下划线和连字符', trigger: 'blur' }
  ]
}

function unwrap<T = any>(resp: any): T {
  return (resp?.data ?? resp) as T
}

function widgetKey(widget: DashboardWidget, index: number) {
  return widget.id || `${widget.reportId || 'new'}-${index}`
}

function chartsFor(reportId?: number) {
  return reportId ? chartMap[reportId] || [] : []
}

async function loadReports() {
  const resp: any = await reportApi.page({ pageNum: 1, pageSize: 200 })
  const result = unwrap<any>(resp)
  reports.value = result?.records || []
}

async function loadCharts(reportId?: number) {
  if (!reportId || chartMap[reportId]) return
  const resp: any = await chartApi.list(reportId)
  chartMap[reportId] = unwrap<ChartConfig[]>(resp) || []
}

async function onReportChange(widget: DashboardWidget) {
  widget.chartConfigId = undefined
  await loadCharts(widget.reportId)
  if (widget.drillConfig?.targetReportId) {
    await loadReportParams(widget.drillConfig.targetReportId)
  }
}

async function onDrillTargetChange(widget: DashboardWidget) {
  if (widget.drillConfig?.targetReportId) {
    await loadReportParams(widget.drillConfig.targetReportId)
  } else {
    widget.drillConfig = { enabled: false, targetReportId: 0, params: [] }
  }
}

async function loadReportParams(reportId: number) {
  if (!reportId || reportParamMap[reportId]) return
  try {
    const resp: any = await reportApi.get(reportId)
    const info = (resp?.data ?? resp) as Report
    reportParamMap[reportId] = info?.params || []
  } catch { reportParamMap[reportId] = [] }
}

function parseConfigJson(json: any): Record<string, any> {
  if (!json) return {}
  if (typeof json === 'string') {
    try { return JSON.parse(json) } catch { return {} }
  }
  return typeof json === 'object' ? json : {}
}

function addWidget() {
  const report = reports.value.find(item => !item.isComposite) || reports.value[0]
  const widget: DashboardWidget = {
    widgetType: 'table',
    reportId: report?.id,
    title: report?.name,
    gridX: 0,
    gridY: (form.widgets?.length || 0) * 3,
    gridW: 6,
    gridH: 3,
    sortOrder: form.widgets?.length || 0,
    drillConfig: { enabled: false, targetReportId: 0, params: [] },
    showTitle: true
  }
  form.widgets!.push(widget)
  if (report?.id) loadCharts(report.id)
}

function addFilter() {
  const filter: DashboardFilter = {
    fieldName: '',
    filterType: 'text',
    defaultValue: '',
    required: false,
    sortOrder: form.filters?.length || 0,
    configJson: { dictCode: '' }
  }
  form.filters!.push(filter)
}

async function publishDashboard() {
  try {
    await publishApi.publishDashboard(Number(route.params.id))
    ElMessage.success('已发布')
    await load()
  } catch { /* 拦截器已弹错 */ }
}

async function archiveDashboard() {
  try {
    await ElMessageBox.confirm('确定归档该看板？归档后不再可查看。', '归档确认', { type: 'warning' })
    await publishApi.archiveDashboard(Number(route.params.id))
    ElMessage.success('已归档')
    await load()
  } catch (e: any) { if (e !== 'cancel' && e !== 'close') throw e }
}

async function load() {
  if (!isEdit.value) {
    await loadDictTypes()
    return
  }
  const resp: any = await dashboardApi.get(Number(route.params.id))
  const data = unwrap<Dashboard>(resp)
  Object.assign(form, data)
  form.widgets = (data.widgets || []).map(w => ({
    ...w,
    drillConfig: parseConfigJson(w.configJson)?.drillConfig ?? { enabled: false, targetReportId: 0, params: [] },
    showTitle: parseConfigJson(w.configJson)?.showTitle ?? true
  }))
  form.filters = (data.filters || []).map(filter => {
    const cfg = parseConfigJson(filter.configJson)
    return { ...filter, defaultValue: normalizeDefault(filter.defaultValue), dictCode: cfg.dictCode || '' }
  })
  await Promise.all([
    loadDictTypes(),
    ...form.widgets.map(async widget => {
      await loadCharts(widget.reportId)
      if (widget.drillConfig?.targetReportId) await loadReportParams(widget.drillConfig.targetReportId)
    })
  ])
}

async function loadDictTypes() {
  try {
    const resp: any = await dynamicDictApi.page(1, 200)
    dictTypes.value = resp.data?.records || []
  } catch { dictTypes.value = [] }
}

function normalizeDefault(value: any) {
  if (value == null) return ''
  if (typeof value === 'string') return value
  try { return JSON.stringify(value) } catch { return String(value) }
}

function normalizeFilter(filter: DashboardFilter): DashboardFilter {
  const raw = filter.defaultValue
  let defaultValue: any = raw
  if (typeof raw === 'string' && raw.trim()) {
    try { defaultValue = JSON.parse(raw) } catch { defaultValue = raw }
  }
  return { ...filter, defaultValue }
}

async function save() {
  if (!(await formRef.value?.validate())) return
  if (!form.widgets?.every(widget => widget.reportId)) {
    ElMessage.warning('每个看板组件都必须选择报表')
    return
  }
  if (!form.filters?.every(filter => filter.fieldName.trim() && filter.filterType)) {
    ElMessage.warning('公共筛选器的字段名和类型不能为空')
    return
  }
  saving.value = true
  try {
    const payload: Dashboard = {
      name: form.name.trim(),
      code: form.code.trim(),
      description: form.description,
      categoryId: form.categoryId,
      status: form.status,
      widgets: form.widgets?.map((widget, index) => {
        const config: Record<string, any> = parseConfigJson(widget.configJson)
        if (widget.drillConfig?.enabled && widget.drillConfig.targetReportId > 0) {
          config.drillConfig = {
            enabled: true,
            targetReportId: widget.drillConfig.targetReportId,
            params: widget.drillConfig.params
          }
        }
        if (widget.showTitle === false) {
          config.showTitle = false
        } else {
          delete config.showTitle
        }
        return { ...widget, configJson: Object.keys(config).length ? config : undefined, sortOrder: index }
      }),
      filters: form.filters?.map(filter => {
        const cfg: Record<string, any> = parseConfigJson(filter.configJson)
        if (filter.dictCode?.trim()) cfg.dictCode = filter.dictCode.trim()
        return { ...filter, configJson: Object.keys(cfg).length ? cfg : undefined, defaultValue: normalizeFilterValue(filter) }
      })
    }
    if (isEdit.value) {
      await dashboardApi.update(Number(route.params.id), payload)
      ElMessage.success('看板已保存')
      router.push(`/dashboards/view/${route.params.id}`)
    } else {
      const resp: any = await dashboardApi.create(payload)
      const id = unwrap<number>(resp)
      ElMessage.success('看板已创建')
      router.push(id ? `/dashboards/view/${id}` : '/dashboards')
    }
  } finally {
    saving.value = false
  }
}

function normalizeFilterValue(filter: DashboardFilter): any {
  const raw = filter.defaultValue
  if (typeof raw === 'string' && raw.trim()) {
    try { return JSON.parse(raw) } catch { return raw }
  }
  return raw
}

onMounted(async () => {
  await loadReports()
  await loadDictTypes()
  await load()
})
</script>

<style scoped>
.page { display: flex; flex-direction: column; gap: 16px; }
.page-header, .section-header { display: flex; align-items: center; justify-content: space-between; }
h2 { margin: 0 0 6px; }
.muted { margin: 0; color: #909399; font-size: 13px; }
.actions { display: flex; gap: 8px; }
.widget-list { display: flex; flex-direction: column; gap: 12px; }
.widget-row { padding: 12px; border: 1px solid #ebeef5; border-radius: 4px; background: #fafafa; }
.widget-row :deep(.el-form-item) { margin-bottom: 0; margin-right: 12px; }
.widget-row :deep(.el-input-number) { width: 78px; margin-right: 4px; }
.drill-config { padding: 0 8px; margin-top: 4px; }
.param-row { display: flex; align-items: center; gap: 8px; margin-bottom: 4px; }
</style>
