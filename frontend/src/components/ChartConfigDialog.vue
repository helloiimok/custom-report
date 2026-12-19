<!--
  Copyright (C) 2026 CustomReport Authors
  SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
-->
<template>
  <el-dialog v-model="visible" :title="dialogTitle" width="640px" @close="onClose">
    <el-form :model="form" label-width="110px">
      <el-form-item label="图表名称" required>
        <el-input v-model="form.name" placeholder="如：月度销售趋势" maxlength="50" />
      </el-form-item>
      <el-form-item label="图表类型" required>
        <el-select v-model="form.chartType" style="width:100%">
          <el-option label="柱状图 (bar)" value="bar" />
          <el-option label="折线图 (line)" value="line" />
          <el-option label="面积图 (area)" value="area" />
          <el-option label="饼图 (pie)" value="pie" />
          <el-option label="散点图 (scatter)" value="scatter" />
        </el-select>
      </el-form-item>
      <el-form-item v-if="form.chartType !== 'scatter'" label="聚合方式">
        <el-select v-model="form.aggregation" style="width:100%">
          <el-option label="计数 (count) — 统计每组的行数" value="count" />
          <el-option label="求和 (sum) — 对数值字段求和" value="sum" />
          <el-option label="平均 (avg) — 对数值字段求平均" value="avg" />
          <el-option label="最大 (max) — 取数值字段最大值" value="max" />
          <el-option label="最小 (min) — 取数值字段最小值" value="min" />
        </el-select>
        <div class="agg-tip">
          按 X 轴字段{{ form.seriesColumn ? ' + 系列字段' : '' }}分组后做{{ aggTipText }}
        </div>
      </el-form-item>
      <el-form-item :label="xAxisLabel" required>
        <el-select v-model="form.xColumn" filterable clearable style="width:100%" :placeholder="xAxisPlaceholder">
          <el-option v-for="c in columns" :key="c.key" :label="`${c.label} (${c.key})`" :value="c.key" />
        </el-select>
      </el-form-item>
      <el-form-item :label="yAxisLabel" :required="yAxisRequired">
        <el-select
          v-model="yColArray"
          multiple
          filterable
          clearable
          style="width:100%"
          :placeholder="yAxisPlaceholder"
        >
          <el-option v-for="c in columns" :key="c.key" :label="`${c.label} (${c.key})`" :value="c.key" />
        </el-select>
      </el-form-item>
      <el-form-item v-if="form.chartType !== 'pie' && form.chartType !== 'scatter'" label="系列分组字段">
        <el-select v-model="form.seriesColumn" filterable clearable style="width:100%" placeholder="可选：相同 X 值按此字段分系列">
          <el-option v-for="c in columns" :key="c.key" :label="`${c.label} (${c.key})`" :value="c.key" />
        </el-select>
      </el-form-item>
      <el-form-item v-if="form.chartType === 'bar' || form.chartType === 'line' || form.chartType === 'area'" label="显示选项">
        <el-checkbox v-model="form.stack">堆叠</el-checkbox>
        <el-checkbox v-if="form.chartType === 'line' || form.chartType === 'area'" v-model="form.smooth">平滑曲线</el-checkbox>
      </el-form-item>
      <el-form-item label="自定义颜色">
        <div class="colors-row">
          <div v-for="(c, i) in colorList" :key="i" class="color-item">
            <el-color-picker v-model="colorList[i]" />
            <el-icon v-if="colorList.length > 1" @click="colorList.splice(i, 1)" class="color-remove"><Close /></el-icon>
          </div>
          <el-button link @click="colorList.push('#5470c6')"><el-icon><Plus /></el-icon>添加颜色</el-button>
        </div>
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="saving" @click="onSave">保存</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { ref, reactive, watch, computed } from 'vue'
import { ElMessage } from 'element-plus'
import { Plus, Close } from '@element-plus/icons-vue'
import { chartApi, type ChartConfig, type Aggregation } from '@/api/chart'
import type { ColumnMeta } from '@/api/report'

const props = defineProps<{
  modelValue: boolean
  reportId: number
  columns: ColumnMeta[]
  editConfig?: ChartConfig | null
}>()
const emit = defineEmits<{
  (e: 'update:modelValue', v: boolean): void
  (e: 'saved'): void
}>()

const visible = computed({
  get: () => props.modelValue,
  set: v => emit('update:modelValue', v)
})
const saving = ref(false)
const dialogTitle = computed(() => props.editConfig ? '编辑图表配置' : '新建图表配置')

const form = reactive<ChartConfig>({
  name: '',
  chartType: 'bar',
  xColumn: '',
  yColumns: '[]',
  seriesColumn: '',
  stack: false,
  smooth: false,
  aggregation: 'count',
  extraConfig: ''
})
const yColArray = ref<string[]>([])
const colorList = ref<string[]>([])

const isCount = computed(() => form.aggregation === 'count')
const isScatter = computed(() => form.chartType === 'scatter')

const xAxisLabel = computed(() => {
  if (isScatter.value) return 'X 轴(数值)'
  if (form.chartType === 'pie') return '分类字段'
  return 'X 轴字段(分组依据)'
})
const xAxisPlaceholder = computed(() => {
  if (isScatter.value) return '选择 X 轴数值字段'
  return '按此字段分组后统计'
})
const yAxisLabel = computed(() => {
  if (isScatter.value) return 'Y 轴字段'
  if (form.chartType === 'pie') return '数值字段'
  return 'Y 轴字段'
})
const yAxisPlaceholder = computed(() => {
  if (isCount.value) return 'count 模式可不选（统计行数）'
  return '选择数值字段'
})
const yAxisRequired = computed(() => {
  if (isScatter.value) return true
  return !isCount.value
})
const aggTipText = computed(() => {
  if (isCount.value) return '计数（每组行数）'
  const m: Record<string, string> = { sum: '求和', avg: '求平均', max: '取最大值', min: '取最小值' }
  return m[form.aggregation || 'count'] || '统计'
})

watch(() => props.modelValue, (v) => {
  if (v) {
    if (props.editConfig) {
      Object.assign(form, props.editConfig)
      if (!form.aggregation) form.aggregation = 'count'
      try { yColArray.value = JSON.parse(props.editConfig.yColumns || '[]') } catch { yColArray.value = [] }
      try {
        const extra = props.editConfig.extraConfig ? JSON.parse(props.editConfig.extraConfig) : {}
        colorList.value = extra.colors || []
      } catch { colorList.value = [] }
    } else {
      Object.assign(form, {
        name: '', chartType: 'bar', xColumn: '', yColumns: '[]',
        seriesColumn: '', stack: false, smooth: false, aggregation: 'count', extraConfig: ''
      })
      yColArray.value = []
      colorList.value = []
    }
  }
})

async function onSave() {
  if (!form.name.trim()) { ElMessage.warning('请填写图表名称'); return }
  if (!form.chartType) { ElMessage.warning('请选择图表类型'); return }
  if (!form.xColumn) {
    ElMessage.warning('请选择 X 轴/分类字段'); return
  }
  // count 模式下 Y 字段可选；其他模式必填
  if (yAxisRequired.value && yColArray.value.length === 0) {
    ElMessage.warning(`${aggTipText.value}模式需要选择 Y 轴字段`); return
  }
  if (form.chartType === 'pie' && yColArray.value.length > 1) {
    ElMessage.warning('饼图只能选择一个数值字段'); return
  }

  form.yColumns = JSON.stringify(yColArray.value)
  const extra: any = {}
  if (colorList.value.length > 0) extra.colors = colorList.value.filter(c => c)
  form.extraConfig = Object.keys(extra).length > 0 ? JSON.stringify(extra) : ''

  saving.value = true
  try {
    if (form.id) {
      await chartApi.update(form.id, { ...form })
      ElMessage.success('已更新')
    } else {
      await chartApi.create(props.reportId, { ...form })
      ElMessage.success('已创建')
    }
    visible.value = false
    emit('saved')
  } catch (e: any) {
    ElMessage.error(e?.message || '保存失败')
  } finally {
    saving.value = false
  }
}

function onClose() {
  visible.value = false
}
</script>

<style scoped>
.colors-row { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; }
.color-item { display: flex; align-items: center; gap: 4px; }
.color-remove { cursor: pointer; color: #f56c6c; font-size: 14px; }
.agg-tip { color: #909399; font-size: 12px; margin-top: 4px; line-height: 1.4; }
</style>
