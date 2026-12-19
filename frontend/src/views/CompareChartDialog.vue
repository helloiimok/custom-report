<!--
  Copyright (C) 2026 CustomReport Authors
  SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
-->
<template>
  <el-dialog v-model="visible" title="跨子报表对比图表" width="600px" top="15vh">
    <el-form :model="form" label-width="100px">
      <el-form-item label="X轴列" prop="xColumn">
        <el-select v-model="form.xColumn" style="width:100%" placeholder="选择X轴字段">
          <el-option v-for="c in availableColumns" :key="c.key" :label="c.label" :value="c.key" />
        </el-select>
      </el-form-item>
      <el-form-item label="Y轴列" prop="yColumn">
        <el-select v-model="form.yColumn" style="width:100%" placeholder="选择Y轴字段">
          <el-option v-for="c in availableColumns" :key="c.key" :label="c.label" :value="c.key" />
        </el-select>
      </el-form-item>
      <el-form-item label="聚合方式">
        <el-select v-model="form.aggregation" style="width:100%">
          <el-option label="求和" value="sum" />
          <el-option label="计数" value="count" />
          <el-option label="平均" value="avg" />
          <el-option label="最大" value="max" />
          <el-option label="最小" value="min" />
        </el-select>
      </el-form-item>
      <el-form-item label="图表类型">
        <el-select v-model="form.chartType" style="width:100%">
          <el-option label="柱状图" value="bar" />
          <el-option label="折线图" value="line" />
          <el-option label="面积图" value="area" />
        </el-select>
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="loading" @click="generateChart">生成图表</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { ref, reactive, watch } from 'vue'
import { compositeApi, type CompareChartRequest } from '@/api/composite'

const props = defineProps<{
  modelValue: boolean
  compositeId: number
  params: Record<string, any>
  columns?: Array<{ key: string; label: string }>
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
  (e: 'chart-generated', data: any): void
}>()

const visible = ref(false)
const loading = ref(false)
const availableColumns = ref<Array<{ key: string; label: string }>>([])

const form = reactive<CompareChartRequest>({
  xColumn: '',
  yColumn: '',
  aggregation: 'sum',
  chartType: 'bar'
})

watch(() => props.modelValue, (v) => {
  visible.value = v
  if (v) {
    availableColumns.value = props.columns || []
    if (availableColumns.value.length >= 2) {
      form.xColumn = availableColumns.value[0].key
      form.yColumn = availableColumns.value[1].key
    }
  }
})

watch(visible, (v) => {
  emit('update:modelValue', v)
})

async function generateChart() {
  if (!form.xColumn || !form.yColumn) {
    return
  }

  loading.value = true
  try {
    const req: CompareChartRequest = {
      params: props.params,
      xColumn: form.xColumn,
      yColumn: form.yColumn,
      aggregation: form.aggregation,
      chartType: form.chartType
    }
    const res = await compositeApi.compareChart(props.compositeId, req)
    emit('chart-generated', res)
    visible.value = false
  } catch (e) {
    console.error('生成对比图表失败:', e)
  } finally {
    loading.value = false
  }
}
</script>
