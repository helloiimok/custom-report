<!--
  Copyright (C) 2026 CustomReport Authors
  SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
-->
<template>
  <div class="chart-wrapper">
    <div ref="chartEl" class="chart-canvas" :style="{ height: height + 'px' }"></div>
    <div v-if="canRender" class="chart-toolbar">
      <el-tooltip content="导出 PNG" placement="bottom">
        <el-button :icon="Download" size="small" circle @click="exportPNG" />
      </el-tooltip>
    </div>
    <div v-if="!canRender" class="chart-empty">
      <el-empty :description="emptyText" :image-size="80" />
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, watch, onMounted, onBeforeUnmount, nextTick } from 'vue'
import * as echarts from 'echarts'
import { Download } from '@element-plus/icons-vue'
import type { ChartConfig, ChartType, Aggregation } from '@/api/chart'
import type { ColumnMeta, ExecuteResult } from '@/api/report'

const props = defineProps<{
  config: ChartConfig
  result: ExecuteResult | null
  height?: number
}>()

const emit = defineEmits<{
  (e: 'click', payload: { column: string; value: string; seriesName?: string }): void
}>()

const chartEl = ref<HTMLElement | null>(null)
const height = props.height || 380
let chart: echarts.ECharts | null = null
const canRender = ref(false)
const emptyText = ref('暂无数据')

function getColumnIndex(cols: ColumnMeta[], name?: string): number {
  if (!name) return -1
  return cols.findIndex(c => c.key === name || c.label === name)
}

function toNumber(v: any): number {
  if (v == null) return 0
  if (typeof v === 'number') return v
  const n = Number(v)
  return isNaN(n) ? 0 : n
}

/** 解析 Y 列字段数组（yColumns 是 JSON 字符串） */
function parseYColumns(cfg: ChartConfig): string[] {
  if (!cfg.yColumns) return []
  try {
    const arr = JSON.parse(cfg.yColumns)
    return Array.isArray(arr) ? arr.filter((s: any) => s) : []
  } catch {
    return []
  }
}

const SEP = '\x00'

/** 对一组数值做聚合 */
function aggregateValues(vals: number[], agg: Aggregation): number {
  if (vals.length === 0) return 0
  switch (agg) {
    case 'count': return vals.length
    case 'sum': return vals.reduce((a, b) => a + b, 0)
    case 'avg': return vals.reduce((a, b) => a + b, 0) / vals.length
    case 'max': return Math.max(...vals)
    case 'min': return Math.min(...vals)
    default: return vals.length
  }
}

interface AggSeries { name: string; data: number[] }
interface AggResult { xLabels: string[]; series: AggSeries[] }

/**
 * 对结果集按 (x_column, series_column) 分组后聚合。
 * - count: 每行计 1，不需要 y 列
 * - sum/avg/max/min: 对 y 列的值做聚合
 * 每个 yCol 产生一组 series（若 series_column 存在则每组再按系列值拆分）。
 */
function aggregateData(
  rows: any[][], xIdx: number, yIdx: number, seriesIdx: number, agg: Aggregation
): AggResult {
  const xSet: string[] = []
  const xSeen = new Set<string>()
  // key = yColTag + SEP + seriesName + SEP + xVal -> number[]
  const groups = new Map<string, number[]>()

  for (const row of rows) {
    const xVal = String(row[xIdx] ?? '')
    if (!xSeen.has(xVal)) { xSeen.add(xVal); xSet.push(xVal) }
    const sName = seriesIdx >= 0 ? String(row[seriesIdx] ?? '默认') : '默认'
    const key = sName + SEP + xVal
    if (!groups.has(key)) groups.set(key, [])
    groups.get(key)!.push(agg === 'count' ? 1 : toNumber(row[yIdx]))
  }

  // 收集所有系列名（保持出现顺序）
  const seriesNames: string[] = []
  const sSeen = new Set<string>()
  for (const key of groups.keys()) {
    const sName = key.split(SEP)[0]
    if (!sSeen.has(sName)) { sSeen.add(sName); seriesNames.push(sName) }
  }

  const series: AggSeries[] = seriesNames.map(sName => ({
    name: sName,
    data: xSet.map(x => {
      const vals = groups.get(sName + SEP + x) || []
      return aggregateValues(vals, agg)
    })
  }))

  return { xLabels: xSet, series }
}

function aggLabel(agg?: Aggregation): string {
  const m: Record<string, string> = { count: '计数', sum: '求和', avg: '平均', max: '最大', min: '最小' }
  return m[agg || 'count'] || '计数'
}

/** 构建 ECharts option */
function buildOption(): echarts.EChartsOption | null {
  const r = props.result
  const cfg = props.config
  if (!r || !r.columns || !r.rows || r.rows.length === 0) {
    emptyText.value = '暂无数据'
    return null
  }
  const cols = r.columns
  const xIdx = getColumnIndex(cols, cfg.xColumn)
  const yCols = parseYColumns(cfg)
  const agg = (cfg.aggregation || 'count') as Aggregation
  const seriesIdx = getColumnIndex(cols, cfg.seriesColumn)
  const type = cfg.chartType as ChartType

  // scatter 不聚合，直接用原始数据
  if (type === 'scatter') {
    if (xIdx < 0) { emptyText.value = `X 轴字段 "${cfg.xColumn}" 不存在`; return null }
    if (yCols.length === 0) { emptyText.value = '散点图需要配置 Y 轴字段'; return null }
    const yIdx = getColumnIndex(cols, yCols[0])
    if (yIdx < 0) { emptyText.value = `Y 轴字段 "${yCols[0]}" 不存在`; return null }
    const data = r.rows.map(row => [toNumber(row[xIdx]), toNumber(row[yIdx])])
    return {
      tooltip: { trigger: 'item', formatter: (p: any) => `${cfg.xColumn}: ${p.value[0]}<br/>${yCols[0]}: ${p.value[1]}` },
      xAxis: { type: 'value', name: cfg.xColumn || 'X' },
      yAxis: { type: 'value', name: yCols[0] },
      series: [{ name: cfg.name, type: 'scatter', data, symbolSize: 8 }]
    }
  }

  // bar / line / area / pie：都需要 X 轴字段
  if (xIdx < 0) { emptyText.value = `X 轴字段 "${cfg.xColumn}" 不存在`; return null }

  // count 模式不需要 y 列；其他模式需要
  if (agg !== 'count' && yCols.length === 0) {
    emptyText.value = `${aggLabel(agg)}模式需要配置 Y 轴字段`
    return null
  }
  const yIdx = agg === 'count' ? -1 : getColumnIndex(cols, yCols[0])
  if (agg !== 'count' && yIdx < 0) {
    emptyText.value = `Y 轴字段 "${yCols[0]}" 不存在`
    return null
  }

  // 聚合
  const aggResult = aggregateData(r.rows, xIdx, yIdx, seriesIdx, agg)
  if (aggResult.xLabels.length === 0) { emptyText.value = '聚合后无数据'; return null }

  let option: echarts.EChartsOption

  if (type === 'pie') {
    // 饼图：xLabels 作为分类，series[0].data 作为数值
    const data = aggResult.xLabels.map((x, i) => ({
      name: x,
      value: aggResult.series[0]?.data[i] ?? 0
    }))
    option = {
      tooltip: { trigger: 'item', formatter: '{a}<br/>{b}: {c} ({d}%)' },
      legend: { type: 'scroll', bottom: 0 },
      series: [{
        name: `${cfg.name} (${aggLabel(agg)})`,
        type: 'pie',
        radius: '60%',
        center: ['50%', '45%'],
        data,
        label: { formatter: '{b}: {c} ({d}%)' }
      }]
    }
  } else {
    // bar / line / area
    const series: any[] = aggResult.series.map(s => ({
      name: s.name,
      type: type === 'area' ? 'line' : type,
      data: s.data,
      smooth: !!cfg.smooth,
      stack: !!cfg.stack ? 'total' : undefined,
      areaStyle: type === 'area' ? {} : undefined
    }))
    const xLabels = aggResult.xLabels
    option = {
      tooltip: {
        trigger: 'axis',
        formatter: (params: any) => {
          if (!Array.isArray(params) || params.length === 0) return ''
          const lines = params.map((p: any) => `${p.marker} ${p.seriesName}: ${p.value}`)
          return `${params[0].axisValue}<br/>${lines.join('<br/>')}`
        }
      },
      legend: { type: 'scroll', bottom: 0 },
      grid: { left: 60, right: 30, top: 30, bottom: 60 },
      xAxis: {
        type: 'category',
        data: xLabels,
        axisLabel: { rotate: xLabels.length > 10 ? 30 : 0 }
      },
      yAxis: { type: 'value', name: aggLabel(agg) },
      series
    }
  }

  // 应用额外配置（colors / title）
  if (cfg.extraConfig) {
    try {
      const extra = JSON.parse(cfg.extraConfig)
      if (extra.colors) (option as any).color = extra.colors
      if (extra.title) (option as any).title = { text: extra.title, left: 'center' }
    } catch { /* 忽略 */ }
  }
  return option
}

function render() {
  if (!chart) return
  const opt = buildOption()
  if (opt) {
    canRender.value = true
    chart.setOption(opt, true)
  } else {
    canRender.value = false
    chart.clear()
  }
}

function onResize() {
  chart?.resize()
}

function exportPNG() {
  if (!chart) return
  const dataURL = chart.getDataURL({
    type: 'png',
    pixelRatio: 2,
    backgroundColor: '#fff'
  })
  const link = document.createElement('a')
  const ts = new Date().toISOString().slice(0, 19).replace(/[:T]/g, '-')
  link.href = dataURL
  link.download = `${props.config.name || 'chart'}-${ts}.png`
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
}

onMounted(async () => {
  await nextTick()
  if (chartEl.value) {
    chart = echarts.init(chartEl.value)
    chart.on('click', (params: any) => {
      const col = props.config.xColumn || ''
      if (!col) return
      const value = params.name != null ? String(params.name) : ''
      const seriesName = params.seriesName != null ? String(params.seriesName) : ''
      if (value) emit('click', { column: col, value, seriesName })
    })
    render()
    window.addEventListener('resize', onResize)
  }
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', onResize)
  chart?.dispose()
  chart = null
})

watch(() => [props.config, props.result], () => {
  render()
}, { deep: true })
</script>

<style scoped>
.chart-wrapper { position: relative; width: 100%; }
.chart-canvas { width: 100%; }
.chart-toolbar {
  position: absolute; top: 8px; right: 8px; z-index: 10;
}
.chart-empty {
  position: absolute; top: 0; left: 0; right: 0; bottom: 0;
  display: flex; align-items: center; justify-content: center;
  pointer-events: none;
}
</style>
