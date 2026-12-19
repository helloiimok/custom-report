<!--
  Copyright (C) 2026 CustomReport Authors
  SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
-->
<template>
  <div class="compare-chart-wrapper">
    <div ref="chartEl" class="chart-canvas" :style="{ height: height + 'px' }"></div>
    <div v-if="canRender" class="chart-toolbar">
      <el-tooltip content="导出 PNG" placement="bottom">
        <el-button :icon="Download" size="small" circle @click="exportPNG" />
      </el-tooltip>
    </div>
    <div v-if="!canRender && !loading" class="chart-empty">
      <el-empty :description="emptyText" :image-size="80" />
    </div>
    <div v-if="loading" class="chart-loading">
      <el-loading spinner="dot" />
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, watch, onMounted, onBeforeUnmount, nextTick, computed } from 'vue'
import * as echarts from 'echarts'
import { Download } from '@element-plus/icons-vue'
import type { CompareChartResult, ChartSeries } from '@/api/composite'

const props = defineProps<{
  data: CompareChartResult | null
  type?: 'bar' | 'line' | 'area'
  height?: number
  loading?: boolean
}>()

const chartEl = ref<HTMLElement | null>(null)
const height = props.height || 400
let chart: echarts.ECharts | null = null
const canRender = ref(false)
const emptyText = ref('暂无数据')

const aggLabel = computed(() => {
  const m: Record<string, string> = { count: '计数', sum: '求和', avg: '平均', max: '最大', min: '最小' }
  return m[props.data?.aggregation || 'count'] || '计数'
})

function buildOption(): echarts.EChartsOption | null {
  const d = props.data
  if (!d || !d.xLabels || !d.series || d.series.length === 0) {
    emptyText.value = '暂无数据'
    return null
  }

  const xLabels = d.xLabels
  const seriesType = props.type || d.chartType || 'bar'

  if (xLabels.length === 0) {
    emptyText.value = 'X轴无数据'
    return null
  }

  const series: any[] = d.series.map((s: ChartSeries) => ({
    name: s.name,
    type: seriesType === 'area' ? 'line' : seriesType,
    data: s.data,
    smooth: seriesType === 'line' || seriesType === 'area',
    areaStyle: seriesType === 'area' ? {} : undefined
  }))

  return {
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
    yAxis: { type: 'value', name: aggLabel.value },
    series
  }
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
  if (!chart || !props.data) return
  const dataURL = chart.getDataURL({
    type: 'png',
    pixelRatio: 2,
    backgroundColor: '#fff'
  })
  const link = document.createElement('a')
  const ts = new Date().toISOString().slice(0, 19).replace(/[:T]/g, '-')
  link.href = dataURL
  link.download = `compare-chart-${ts}.png`
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
}

onMounted(async () => {
  await nextTick()
  if (chartEl.value) {
    chart = echarts.init(chartEl.value)
    render()
    window.addEventListener('resize', onResize)
  }
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', onResize)
  chart?.dispose()
  chart = null
})

watch(() => [props.data, props.type], () => {
  render()
}, { deep: true })
</script>

<style scoped>
.compare-chart-wrapper { position: relative; width: 100%; }
.chart-canvas { width: 100%; }
.chart-toolbar {
  position: absolute; top: 8px; right: 8px; z-index: 10;
}
.chart-empty {
  position: absolute; top: 0; left: 0; right: 0; bottom: 0;
  display: flex; align-items: center; justify-content: center;
  pointer-events: none;
}
.chart-loading {
  position: absolute; top: 0; left: 0; right: 0; bottom: 0;
  display: flex; align-items: center; justify-content: center;
}
</style>
