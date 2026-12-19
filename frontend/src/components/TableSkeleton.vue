<!--
  Copyright (C) 2026 CustomReport Authors
  SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
-->
<template>
  <!-- 表格骨架屏：仅在首次加载（数据尚为空）时替代转圈，减少布局跳动 -->
  <el-skeleton v-if="loading && !hasData" :rows="rows" animated class="table-skeleton" />
  <el-table v-else v-loading="loading" :data="data" v-bind="$attrs">
    <slot />
  </el-table>
</template>

<script setup lang="ts">
import { computed } from 'vue'

const props = withDefaults(defineProps<{
  data: any[]
  loading?: boolean
  rows?: number
}>(), {
  loading: false,
  rows: 6
})

const hasData = computed(() => Array.isArray(props.data) && props.data.length > 0)
</script>

<style scoped>
.table-skeleton { padding: 12px 4px; }
</style>

<style>
/* 骨架屏列宽模拟表格观感：首行短、中行长、末行短 */
.table-skeleton .el-skeleton__paragraph { margin: 14px 0; }
</style>
