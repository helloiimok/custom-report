<!--
  Copyright (C) 2026 CustomReport Authors
  SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
-->
<template>
  <div class="page">
    <el-card v-if="report" class="info">
      <div class="title-row">
        <div>
          <h2 style="margin:0; display:inline-flex; align-items:center; gap:8px">
            {{ report.name }}
            <el-tooltip :content="isFavorited ? '取消收藏' : '收藏'" placement="top">
              <el-icon class="star-btn" :class="{ active: isFavorited }" @click="toggleFavorite">
                <Star v-if="!isFavorited" />
                <StarFilled v-else />
              </el-icon>
            </el-tooltip>
          </h2>
          <div style="color:#909399; font-size:12px; margin-top:4px">
            <el-tag v-if="report.isComposite" type="warning" size="small" style="margin-right:6px">合订报表</el-tag>
            <span v-if="report.code">编码：{{ report.code }}</span>
          </div>
        </div>
        <el-button @click="goBack">返回列表</el-button>
      </div>
    </el-card>

    <template v-if="report && report.isComposite">
      <el-card>
        <div style="margin-bottom:12px">
          <el-tag type="warning" size="small">合订报表</el-tag>
          <span style="margin-left:8px; color:#909399; font-size:13px">{{ report.subReports?.length || 0 }} 个子报表, 共享参数执行</span>
        </div>
        <el-form :model="compositeParamValues" label-width="120px" @submit.prevent="executeAllSubs">
          <el-row :gutter="12">
            <el-col v-for="p in compositeMergedParams" :key="p.paramName" :span="8">
              <el-form-item :label="p.paramLabel" :required="p.isRequired">
                <el-input v-model="compositeParamValues[p.paramName]" :placeholder="p.defaultValue || '请输入'" />
              </el-form-item>
            </el-col>
          </el-row>
          <el-form-item>
            <el-button type="primary" @click="executeAllSubs" :loading="compositeLoading">[全部执行]</el-button>
            <el-button @click="resetCompositeParams">重置</el-button>
            <el-button type="success" @click="openCompareChartDialog">对比图表</el-button>
          </el-form-item>
        </el-form>
      </el-card>

      <el-card v-for="sub in report.subReports || []" :key="sub.subReportId" style="margin-top:12px">
        <template #header>
          <div style="display:flex; justify-content:space-between; align-items:center">
            <div>
              <span style="font-weight:bold">{{ sub.subReportName }}</span>
              <span style="color:#909399; font-size:12px; margin-left:8px">{{ sub.subReportCode || '' }}</span>
            </div>
            <div style="display:flex; gap:8px; align-items:center">
              <el-radio-group v-if="subResults[sub.subReportId]?.success"
                v-model="subViewMode[sub.subReportId]" size="small">
                <el-radio-button label="table">表格</el-radio-button>
                <el-radio-button label="chart">图表</el-radio-button>
              </el-radio-group>
              <el-button size="small" type="primary" @click="executeSubReport(sub.subReportId)"
                :loading="subLoading[sub.subReportId]">[执行]</el-button>
              <el-button v-if="subResults[sub.subReportId]" size="small" @click="executeSubReport(sub.subReportId)">[刷新]</el-button>
            </div>
          </div>
        </template>

        <div v-if="subResults[sub.subReportId]">
          <div v-if="!subResults[sub.subReportId]!.success" style="color:#f56c6c">
            执行失败: {{ subResults[sub.subReportId]!.errorMessage }}
          </div>
          <template v-else>
            <div style="color:#606266; font-size:13px; margin-bottom:8px">
              共 <b>{{ subResults[sub.subReportId]!.data?.total }}</b> 条,
              耗时 {{ subResults[sub.subReportId]!.data?.durationMs }}ms
            </div>

            <!-- 图表模式 -->
            <template v-if="subViewMode[sub.subReportId] === 'chart'">
              <div v-if="(subChartConfigs[sub.subReportId] || []).length === 0" style="padding:20px 0">
                <el-empty description="暂无图表配置，请点击「新建图表」创建" :image-size="60">
                  <el-button type="primary" size="small" @click="openSubChartDialog(sub.subReportId, null)">新建图表</el-button>
                </el-empty>
              </div>
              <template v-else>
                <div style="display:flex; justify-content:space-between; align-items:center; margin-bottom:8px">
                  <el-select v-model="subCurrentChartId[sub.subReportId]" placeholder="选择图表" size="small" style="width:260px">
                    <el-option v-for="c in subChartConfigs[sub.subReportId] || []"
                      :key="c.id" :label="c.name + ' (' + c.chartType + ')'" :value="c.id!" />
                  </el-select>
                  <div>
                    <el-button size="small" type="primary" link @click="openSubChartDialog(sub.subReportId, null)">新建</el-button>
                    <el-button v-if="subCurrentChartId[sub.subReportId]" size="small" link
                      @click="openSubChartDialog(sub.subReportId, getSubChartConfig(sub.subReportId))">编辑</el-button>
                    <el-button v-if="subCurrentChartId[sub.subReportId]" size="small" link type="danger"
                      @click="deleteSubChart(sub.subReportId)">删除</el-button>
                  </div>
                </div>
                <ReportChart
                  v-if="subCurrentChartId[sub.subReportId] && getSubChartConfig(sub.subReportId)"
                  :config="getSubChartConfig(sub.subReportId)!"
                  :result="subResults[sub.subReportId]!.data as any"
                  :height="320"
                />
              </template>
            </template>

            <!-- 表格模式 -->
            <el-table v-else :data="subResults[sub.subReportId]!.data?.rows?.map((r, __i) => {
              const obj: any = {}
              ;(subResults[sub.subReportId]!.data?.columns || []).forEach((c, i) => { obj[c.key] = r[i] })
              obj.__idx = __i
              return obj
            }) || []" :cell-class-name="subCellClass(sub.subReportId)" border stripe size="small" style="width:100%">
              <el-table-column
                v-for="c in subResults[sub.subReportId]!.data?.columns || []"
                :key="c.key"
                :label="c.label"
                :prop="c.key"
                :min-width="120"
                show-overflow-tooltip
              />
            </el-table>
          </template>
        </div>
        <el-empty v-else description="点击 [执行] 查看数据" :image-size="60" />
      </el-card>

      <el-card v-if="compareChartData" style="margin-top:12px">
        <template #header>
          <div style="display:flex; justify-content:space-between; align-items:center">
            <span>跨子报表对比图表</span>
            <el-select v-model="compareChartType" placeholder="图表类型" size="small" style="width:140px">
              <el-option label="柱状图" value="bar" />
              <el-option label="折线图" value="line" />
              <el-option label="面积图" value="area" />
            </el-select>
          </div>
        </template>
        <CompareChart :data="compareChartData" :type="compareChartType" :height="400" />
      </el-card>

    </template>

    <template v-if="report && !report.isComposite">
      <el-card>
        <el-form ref="formRef" :model="paramValues" label-width="120px" :rules="formRules" @submit.prevent="runQuery">
          <el-row :gutter="12">
            <el-col v-for="p in report.params || []" :key="p.id || p.paramName" :span="8">
              <el-form-item :label="p.paramLabel" :required="p.isRequired">
                <el-input v-if="p.paramType === 'string' || p.paramType === 'number'" v-model="paramValues[p.paramName]" :placeholder="p.defaultValue || '请输入'" />
                <el-date-picker v-else-if="p.paramType === 'date'" v-model="paramValues[p.paramName]" type="date" value-format="YYYY-MM-DD" style="width:100%" />
                <el-date-picker v-else-if="p.paramType === 'daterange'" v-model="paramValues[p.paramName]" type="daterange" value-format="YYYY-MM-DD" style="width:100%" />
                <template v-else-if="p.paramType === 'select'">
                  <div v-if="getDictMeta(p.dictCode).treeMode" class="tree-select-wrapper">
                    <el-tree-select
                      v-if="treeReady[p.paramName]"
                      v-model="paramValues[p.paramName]"
                      :data="paramTreeCache[p.paramName]?.rootNodes || []"
                      :props="treeProps"
                      node-key="value"
                      lazy
                      :load="(node: any, resolve: any) => onTreeLazyLoad(p, node, resolve)"
                      check-strictly
                      clearable
                      style="width:100%"
                      placeholder="请选择 (可逐级展开, 点文字即选中)"
                      :ref="(el: any) => { if (el) treeSelectRefs[p.paramName] = el }"
                      @visible-change="(v: boolean) => onTreeSelectVisChange(p.paramName, v)"
                    >
                      <template #default="{ data, node }">
                        <div class="tree-node-display">
                          <span>{{ data.label }}</span>
                        </div>
                      </template>
                    </el-tree-select>
                    <el-input v-else model-value="" placeholder="加载中..." readonly style="width:100%" />
                    <!-- 显示选中值的完整路径，覆盖原始显示 -->
                    <div v-if="paramValues[p.paramName] && treeReady[p.paramName]" class="tree-select-overlay">
                      {{ getSelectedTreePath(p.paramName) }}
                    </div>
                  </div>
                  <el-select
                    v-else
                    v-model="paramValues[p.paramName]"
                    :loading="!!dictLoading[p.paramName]"
                    :remote="getDictMeta(p.dictCode).remoteSearch"
                    :filterable="getDictMeta(p.dictCode).remoteSearch"
                    :remote-method="(q: string) => onRemoteSearch(p, q)"
                    clearable
                    style="width:100%"
                    placeholder="请选择"
                  >
                    <el-option
                      v-for="opt in paramOptions[p.paramName] || []"
                      :key="String(opt.value)"
                      :label="opt.label"
                      :value="opt.value"
                    />
                    <el-option
                      v-if="!(paramOptions[p.paramName] || []).length && !dictLoading[p.paramName]"
                      label="-- 暂未配置字典 --"
                      value=""
                      disabled
                    />
                  </el-select>
                </template>
                <span v-else>不支持的类型: {{ p.paramType }}</span>
              </el-form-item>
            </el-col>
          </el-row>
          <el-form-item>
            <el-button type="primary" @click="runQuery" :loading="loading" :disabled="!isQueryAllowed()">[查询]</el-button>
            <el-button @click="resetParams">重置</el-button>
            <el-button @click="submitExport('xlsx')" type="success" :disabled="!isQueryAllowed()">[导出 Excel (含自定义表头)]</el-button>
            <el-button @click="submitExport('pdf')" type="warning" :disabled="!isQueryAllowed()">[导出 PDF (含自定义表头)]</el-button>
            <el-button @click="quickExport('xlsx')" link size="small" :disabled="!isQueryAllowed()">快速导出 Excel</el-button>
            <el-button @click="quickExport('pdf')" link size="small" :disabled="!isQueryAllowed()">快速导出 PDF</el-button>
            <el-button @click="saveConfigToDb" type="primary" link size="small" :disabled="headerFlat.length === 0">保存表头配置</el-button>
            <el-button @click="styleDlgVisible = true" type="success" link size="small" :disabled="!report || !result">条件样式</el-button>
            <el-button @click="openSubscribeDialog" type="info" link size="small" :disabled="!report">订阅此报表</el-button>
            <el-button @click="openAlertDialog" type="warning" link size="small" :disabled="!report">设置预警</el-button>
          </el-form-item>
        </el-form>
      </el-card>

      <!-- 查询失败错误详情 -->
      <el-card v-if="errorInfo" style="margin-top:12px" class="error-card">
        <template #header>
          <div style="display:flex;justify-content:space-between;align-items:center">
            <span style="color:#f56c6c;font-weight:bold">❌ 查询失败</span>
            <el-button size="small" text @click="errorInfo = null">关闭</el-button>
          </div>
        </template>
        <div style="margin-bottom:8px">{{ errorInfo.message }}</div>
        <el-collapse v-if="errorInfo.details">
          <el-collapse-item title="查看详细诊断信息">
            <div v-if="errorInfo.details.sql" style="margin-bottom:8px">
              <div style="font-weight:bold;margin-bottom:4px">最终执行的 SQL：</div>
              <pre class="sql-error-box">{{ errorInfo.details.sql }}</pre>
            </div>
            <div v-if="errorInfo.details.params">
              <div style="font-weight:bold;margin-bottom:4px">参数：</div>
              <pre class="sql-error-box">{{ JSON.stringify(errorInfo.details.params, null, 2) }}</pre>
            </div>
          </el-collapse-item>
        </el-collapse>
      </el-card>

      <el-card v-if="result" style="margin-top:12px">
        <!-- 任务 add-custom-result-filter 4.1: 折叠式筛选面板 -->
        <el-collapse v-model="filterPanelOpen">
          <el-collapse-item title="自定义筛选 (仅当前 session, 服务端参数化执行)" name="filter">
            <template #title>
              <div style="display:flex; align-items:center; gap:8px; flex:1">
                <span>自定义筛选</span>
                <el-tag size="small" type="info">{{ activeFilters.length }} 条已应用</el-tag>
                <span style="color:#909399; font-size:12px; margin-left:auto">仅当前 session, 关闭标签页即清空</span>
              </div>
            </template>

            <!-- 多条件连接逻辑 -->
            <el-radio-group v-model="filterLogic" size="small" style="margin-bottom:8px">
              <el-radio-button label="AND">全部满足 (AND)</el-radio-button>
              <el-radio-button label="OR">任一满足 (OR)</el-radio-button>
            </el-radio-group>

            <!-- 新增条件表单 -->
            <el-form :inline="true" size="small" @submit.prevent="applyDraftFilter">
              <el-form-item>
                <el-select
                  v-model="filterDraft.field"
                  placeholder="选择字段 (仅结果集列)"
                  style="width:160px"
                  filterable
                  @change="onFilterFieldChange"
                >
                  <el-option
                    v-for="c in (result.columns || [])"
                    :key="c.key"
                    :label="c.label || c.key"
                    :value="c.key"
                  >
                    <span style="float:left">{{ c.label || c.key }}</span>
                    <span style="float:right; color:#909399; font-size:11px; margin-left:8px">{{ c.type }}</span>
                  </el-option>
                </el-select>
              </el-form-item>
              <el-form-item>
                <el-select v-model="filterDraft.op" placeholder="操作符" style="width:140px">
                  <el-option v-for="op in opsForField(filterDraft.field)" :key="op" :label="op" :value="op" />
                </el-select>
              </el-form-item>
              <el-form-item v-if="filterDraft.op && !['IS NULL','IS NOT NULL'].includes(filterDraft.op)">
                <!-- 字典列: 筛选值用字典选项下拉 (显示 label, 提交存储值) -->
                <template v-if="isDictFilterField(filterDraft.field)">
                  <el-select
                    v-if="filterDraft.op !== 'IN'"
                    v-model="filterDraft.value"
                    :placeholder="`选择${filterDictCodes[filterDraft.field] ? '字典值' : '值'}`"
                    style="width:200px"
                    filterable
                  >
                    <el-option
                      v-for="o in (filterDictOptions[filterDictCodes[filterDraft.field]] || [])"
                      :key="String(o.value)"
                      :label="o.label"
                      :value="String(o.value)"
                    />
                  </el-select>
                  <el-select
                    v-else
                    v-model="filterDraftInValues"
                    multiple
                    :placeholder="`选择字典值 (多选)`"
                    style="width:260px"
                    filterable
                  >
                    <el-option
                      v-for="o in (filterDictOptions[filterDictCodes[filterDraft.field]] || [])"
                      :key="String(o.value)"
                      :label="o.label"
                      :value="String(o.value)"
                    />
                  </el-select>
                </template>
                <!-- 非字典列: 原文本输入 -->
                <template v-else>
                  <el-input
                    v-if="filterDraft.op !== 'IN'"
                    v-model="filterDraft.value"
                    :placeholder="filterDraft.op === 'LIKE' ? '自动加 % 包' : '筛选值'"
                    style="width:200px"
                  />
                  <el-input
                    v-else
                    v-model="filterDraft.value"
                    type="textarea"
                    :rows="3"
                    placeholder="每行一个值 (按换行拆分)"
                    style="width:200px"
                  />
                </template>
              </el-form-item>
              <el-form-item>
                <el-button type="primary" @click="applyDraftFilter">应用</el-button>
              </el-form-item>
              <el-form-item v-if="filterDraft.field">
                <el-button link size="small" @click="applyQuickFilter(filterDraft.field, 'IS NULL')">[空]</el-button>
                <el-button link size="small" @click="applyQuickFilter(filterDraft.field, 'IS NOT NULL')">[非空]</el-button>
              </el-form-item>
            </el-form>

            <!-- 工具栏 -->
            <div style="margin-top:8px">
              <el-button size="small" link @click="copyFiltersAsJson">复制条件 JSON</el-button>
              <el-button size="small" link @click="pasteFiltersFromJson">从剪贴板导入</el-button>
              <el-button
                size="small"
                link
                type="danger"
                :disabled="activeFilters.length === 0"
                @click="() => { filters = []; runQuery() }"
              >清空全部</el-button>
            </div>
          </el-collapse-item>
        </el-collapse>

        <!-- 任务 add-custom-result-filter 4.x: 筛选徽章区 (折叠态也可见) -->
        <div v-if="activeFilters.length > 0" class="active-filters-bar">
          <span style="color:#909399; font-size:12px">已应用筛选 ({{ activeFilters.length }}) ·</span>
          <el-tag
            v-for="(f, i) in activeFilters"
            :key="i"
            closable
            type="info"
            size="small"
            style="margin: 0 4px"
            @close="removeFilterAt(i)"
          >
            {{ displayFilter(f) }}
          </el-tag>
          <el-button size="small" link @click="copyFiltersAsJson">复制条件 JSON</el-button>
        </div>

        <div class="result-info">
          <div>
            <span>已加载 <b>{{ buffer.length }}</b> 条记录<span v-if="hasMore && !fullLoaded">，翻页可加载更多</span><span v-if="loadingMore" style="color:#409eff">（加载中...）</span></span>
            <el-tag v-if="chartFilter" closable type="warning" size="small" style="margin-left:8px" @close="clearChartFilter">
              {{ chartFilter.column }} = {{ chartFilter.value }} ({{ filteredTotal }} 条)
            </el-tag>
          </div>
          <div class="view-switcher">
            <el-radio-group v-model="viewMode" size="small">
              <el-radio-button label="table">表格</el-radio-button>
              <el-radio-button label="chart">图表</el-radio-button>
            </el-radio-group>
            <el-button v-if="viewMode === 'chart'" size="small" @click="openChartDialog(null)" type="primary" link>
              <el-icon><Plus /></el-icon> 新建图表
            </el-button>
            <el-button v-if="viewMode === 'chart' && chartConfigs.length > 0" size="small" @click="openChartDialog(currentChartConfig)" link>
              <el-icon><Edit /></el-icon> 编辑
            </el-button>
            <el-button v-if="viewMode === 'chart' && currentChartConfig" size="small" @click="deleteCurrentChart" link type="danger">
              <el-icon><Delete /></el-icon> 删除
            </el-button>
          </div>
        </div>

        <div v-if="viewMode === 'chart'" class="chart-area">
          <div v-if="chartConfigs.length === 0" class="chart-empty-tip">
            <el-empty description="暂无图表配置，请点击右上角「新建图表」创建">
              <el-button type="primary" @click="openChartDialog(null)">新建图表</el-button>
            </el-empty>
          </div>
          <template v-else>
            <div class="chart-sub-mode">
              <el-radio-group v-model="chartDisplayMode" size="small">
                <el-radio-button label="single">单图查看</el-radio-button>
                <el-radio-button label="dashboard">仪表盘</el-radio-button>
              </el-radio-group>
            </div>

            <!-- 单图模式 -->
            <div v-if="chartDisplayMode === 'single'">
              <el-select v-model="currentChartId" placeholder="选择图表" style="margin-bottom:8px;width:260px">
                <el-option v-for="c in chartConfigs" :key="c.id" :label="c.name + ' (' + c.chartType + ')'" :value="c.id!" />
              </el-select>
              <ReportChart v-if="currentChartConfig" :config="currentChartConfig" :result="result" :height="400" @click="onChartClick" />
            </div>

            <!-- 仪表盘模式：所有图表并排展示 -->
            <div v-else class="dashboard-grid">
              <el-row :gutter="12">
                <el-col v-for="cfg in chartConfigs" :key="cfg.id" :span="12" style="margin-bottom:12px">
                  <el-card shadow="hover" body-style="padding:12px">
                    <template #header>
                      <div class="chart-card-header">
                        <span class="chart-card-title">{{ cfg.name }}</span>
                        <div class="chart-card-actions">
                          <el-button size="small" link @click="openChartDialog(cfg)">
                            <el-icon><Edit /></el-icon>
                          </el-button>
                          <el-button size="small" link type="danger" @click="deleteChart(cfg)">
                            <el-icon><Delete /></el-icon>
                          </el-button>
                        </div>
                      </div>
                    </template>
                    <ReportChart :config="cfg" :result="result" :height="300" @click="onChartClick" />
                  </el-card>
                </el-col>
              </el-row>
            </div>
          </template>
        </div>

        <el-table v-if="viewMode === 'table'" :data="pagedRows" :cell-class-name="mainCellClass" border stripe size="small" style="margin-top:8px">
          <el-table-column label="#" width="60">
            <template #default="scope">
              {{ (pageNum - 1) * pageSize + scope.$index + 1 }}
            </template>
          </el-table-column>
          <!-- 有表头配置：按多级渲染（递归组件 HeaderColumn.vue） -->
          <template v-if="headerTree && headerTree.length">
            <HeaderColumn v-for="n in headerTree" :key="n.key" :node="n" />
          </template>
          <!-- 无配置：默认所有列 -->
          <template v-else>
            <el-table-column
              v-for="c in (result.columns || [])"
              :key="c.key"
              :label="c.label"
              :prop="c.key"
              :min-width="120"
              show-overflow-tooltip
            />
          </template>
        </el-table>
        <el-pagination
          v-if="viewMode === 'table' && filteredTotal > pageSize"
          style="margin-top:8px;text-align:right"
          layout="total, prev, pager, next, sizes"
          :total="displayTotal"
          v-model:current-page="pageNum"
          v-model:page-size="pageSize"
          :page-sizes="[20, 50, 100, 200]"
        />
      </el-card>

      <el-card v-if="showSql" style="margin-top:12px">
        <div class="sql-box">{{ result?.sql || '' }}</div>
      </el-card>
    </template>

    <ChartConfigDialog
      v-model="chartDialogVisible"
      :report-id="dialogReportId"
      :columns="dialogColumns"
      :edit-config="editingChart"
      @saved="onChartSaved"
    />

    <CellStyleDialog
      v-model="styleDlgVisible"
      :report-id="reportId"
      :columns="result?.columns || []"
      :sample-rows="buffer.slice(0, 20)"
      @changed="onStylesChanged"
    />

    <SubscriptionDialog
      v-model="subDlgVisible"
      :report-id="subPresetReportId"
      :preset-params="subPresetParams"
      :edit-data="subEditData"
      @saved="onSubSaved"
    />

    <AlertRuleDialog
      v-model="alertDlgVisible"
      :report-id="alertPresetReportId"
      :preset-params="alertPresetParams"
      @saved="onAlertSaved"
    />

    <CompareChartDialog
      v-model="compareChartDlgVisible"
      :composite-id="reportId"
      :params="compositeParamValues"
      :columns="compareChartColumns"
      @chart-generated="onCompareChartGenerated"
    />
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, computed, watch, onMounted, nextTick } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Star, StarFilled, Plus, Edit, Delete } from '@element-plus/icons-vue'
import { reportApi, type Report, type ReportParam, type ExecuteResult, type ColumnMeta, type FilterCondition } from '@/api/report'
import { compositeApi, type SubReportResult as CompositeSubResult } from '@/api/composite'
import { exportTaskApi } from '@/api/exportTask'
import { favoriteApi } from '@/api/favorite'
import { chartApi, type ChartConfig } from '@/api/chart'
import { dynamicDictApi, type DynamicDict, type DictOption } from '@/api/dynamicDict'
import { getHeaderConfig, loadHeaderConfigFromDb, saveHeaderConfigToDb, buildHeaderTree, applyHeaderConfig, type HeaderNode } from '@/utils/headerConfig'
import { loadFilter, saveFilter } from '@/utils/resultFilterStorage'
import { applyStyleDefs, buildStyleIndex, cellStyleClass, colKeyOf, mergeCellStyles, type StyleIndex } from '@/utils/cellStyle'
import type { CellStyleDef, CellStyles } from '@/api/cellStyle'
import HeaderColumn from '@/components/HeaderColumn.vue'
import CellStyleDialog from '@/components/CellStyleDialog.vue'
import ReportChart from '@/components/ReportChart.vue'
import ChartConfigDialog from '@/components/ChartConfigDialog.vue'
import SubscriptionDialog from '@/views/SubscriptionDialog.vue'
import AlertRuleDialog from '@/views/AlertRuleDialog.vue'
import CompareChartDialog from '@/views/CompareChartDialog.vue'
import CompareChart from '@/components/CompareChart.vue'
import type { Subscription } from '@/api/subscription'
import { useAuthStore } from '@/stores/auth'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const reportId = Number(route.params.id)

const report = ref<Report | null>(null)
const paramValues = reactive<Record<string, any>>({})
const result = ref<ExecuteResult | null>(null)
// ===== 条件样式 (任务6.x): 合并态 defs+cells (全局 buffer 行号), 前端零求值 =====
const STYLE_KEY = `main-${reportId}`
const styles = ref<{ defs: CellStyleDef[]; cells: CellStyles } | null>(null)
const styleIndex = computed<StyleIndex>(() => buildStyleIndex(styles.value?.cells ?? null))
/** 首页/全量响应: 覆盖样式状态 */
function setStylesFromResponse(d?: ExecuteResult | null) {
  const has = !!d && (!!d.styleDefs?.length || !!d.cellStyles && Object.keys(d.cellStyles).length > 0)
  styles.value = has ? { defs: d!.styleDefs ?? [], cells: d!.cellStyles ?? {} } : null
  applyStyleDefs(STYLE_KEY, styles.value?.defs ?? null)
}
/** 游标批次响应: 行号加偏移并入 (任务6.3 对齐) */
function appendStylesFromBatch(d: ExecuteResult | null | undefined, rowOffset: number) {
  styles.value = mergeCellStyles(styles.value, d?.styleDefs, d?.cellStyles, rowOffset)
  applyStyleDefs(STYLE_KEY, styles.value?.defs ?? null)
}
/** el-table cell-class-name: 按 (原始行号, 列) O(1) 查表 */
function mainCellClass({ row, column }: { row: any; column: any }): string {
  return cellStyleClass(STYLE_KEY, styleIndex.value, colKeyOf(column), row?.__idx)
}

// ===== 条件样式配置弹窗 (任务7.x) =====
const styleDlgVisible = ref(false)
/** 规则变更 → 自动重查 (设计决策1: 样式后端求值, 重执行即生效) */
function onStylesChanged() {
  if (result.value) runQuery()
}
const errorInfo = ref<{ message: string; details?: { sql?: string; params?: any } } | null>(null)
const formRef = ref<any>(null)
const loading = ref(false)
const showSql = ref(false)
const pageNum = ref(1)
const pageSize = ref(20)

// ===== 任务 add-custom-result-filter: 自定义筛选 (结果集二次过滤) =====
const filters = ref<FilterCondition[]>([])
const filterLogic = ref<'AND' | 'OR'>('AND')
const filterPanelOpen = ref<string[]>([])
const filterDraft = ref<FilterCondition>({ field: '', op: '=', value: '' })
/** 字典列支持: columnName -> dictCode (来自 reportApi.listColumnDicts) */
const filterDictCodes = ref<Record<string, string>>({})
/** dictCode -> 选项 (懒加载) */
const filterDictOptions = ref<Record<string, DictOption[]>>({})
/** IN + 字典列时的多选暂存 (应用时 join('\n')) */
const filterDraftInValues = ref<string[]>([])

function isDictFilterField(field: string): boolean {
  return !!filterDictCodes.value[field]
}
async function ensureFilterOptions(code: string): Promise<DictOption[]> {
  if (filterDictOptions.value[code]) return filterDictOptions.value[code]
  try {
    // 拦截器返回后端 R 包装对象, 真实选项在 .data (与 loadParamOptions 一致)
    const resp: any = await dynamicDictApi.options(code)
    const opts = normalizeDictOptions(resp?.data)
    filterDictOptions.value = { ...filterDictOptions.value, [code]: opts }
    return opts
  } catch {
    return []
  }
}
/**
 * 字典选项归一化: manual 模式返回小写 {label,value};
 * SQL 模式经 Oracle 查询, 无引号别名会被大写 ({VALUE,LABEL}),
 * 甚至无别名 (原样列名如 {AAA102,AAA103}) —— 统一成 {label,value}。
 */
function normalizeDictOptions(raw: any): DictOption[] {
  const arr: any[] = Array.isArray(raw) ? raw : []
  return arr.map((o: any) => {
    if (!o || typeof o !== 'object') return o as DictOption
    let label = o.label ?? o.LABEL ?? o.name ?? o.NAME
    let value = o.value ?? o.VALUE ?? o.id ?? o.ID
    if (label === undefined || value === undefined) {
      // 原始列名形态: 按 SELECT 列顺序, 第 1 列作 value, 第 2 列作 label (如 aaa102/aaa103)
      const vals = Object.values(o)
      value = value ?? vals[0]
      label = label ?? vals[1] ?? vals[0]
    }
    // 统一构造为小写 {label,value} (模板与提交逻辑只认小写键; 保留 children 等扩展字段)
    return { ...o, label: String(label ?? ''), value: String(value ?? '') } as DictOption
  })
}
/** 筛选字段切换: 字典列预取选项并重置值 */
function onFilterFieldChange(field: string) {
  filterDraft.value.value = ''
  filterDraftInValues.value = []
  const code = filterDictCodes.value[field]
  if (code) ensureFilterOptions(code)
}
/** 字典值 -> 显示 label (tag 展示用; IN 多值逗号分隔) */
function dictLabelsFor(field: string, value: string): string {
  const code = filterDictCodes.value[field]
  if (!code) return value
  const opts = filterDictOptions.value[code] || []
  return value.split('\n').map(v => {
    const o = opts.find(x => String(x.value) === v)
    return o ? o.label : v
  }).join(', ')
}

/** 操作符全集 (8 个);按字段类型动态裁剪 */
const ALL_OPS: FilterCondition['op'][] = ['=', '!=', 'LIKE', '>', '<', 'IN', 'IS NULL', 'IS NOT NULL']
const TEXT_OPS: FilterCondition['op'][] = ['=', '!=', 'LIKE', 'IN', 'IS NULL', 'IS NOT NULL']
const NUM_DATE_OPS: FilterCondition['op'][] = ['=', '!=', '>', '<', 'IN', 'IS NULL', 'IS NOT NULL']
/** 按 SQL 类型归类:数字/日期类 vs 文本类 */
function isNumericOrDateColumn(t?: string): boolean {
  if (!t) return false
  const u = t.toUpperCase()
  return /INT|BIGINT|DECIMAL|NUMERIC|FLOAT|DOUBLE|REAL|NUMBER/.test(u)
    || /DATE|TIME|TIMESTAMP/.test(u)
}
function opsForField(fieldKey: string | undefined): FilterCondition['op'][] {
  if (!fieldKey) return ALL_OPS
  const c = (result.value?.columns || []).find(c => c.key === fieldKey)
  return c && isNumericOrDateColumn(c.type) ? NUM_DATE_OPS : TEXT_OPS
}

/** 已生效筛选的可显示列表 (用于徽章区) */
const activeFilters = computed<FilterCondition[]>(() => filters.value.filter(f => f && f.field && f.op))

/** 添加筛选条件 (应用 draft 并重查) */
function applyDraftFilter() {
  if (!filterDraft.value.field || !filterDraft.value.op) {
    ElMessage.warning('请选择字段和操作符')
    return
  }
  // IN + 字典列: 值在多选暂存数组中, 需单独校验 (filterDraft.value 为空)
  const isDictIn = filterDraft.value.op === 'IN' && isDictFilterField(filterDraft.value.field)
  if (!['IS NULL', 'IS NOT NULL'].includes(filterDraft.value.op)) {
    const hasValue = isDictIn ? filterDraftInValues.value.length > 0 : !!filterDraft.value.value
    if (!hasValue) {
      ElMessage.warning('请填写筛选值')
      return
    }
  }
  const draft = { ...filterDraft.value }
  // IN + 字典列: 多选暂存 join 成换行分隔 (与后端拆行约定一致)
  if (draft.op === 'IN' && isDictFilterField(draft.field)) {
    draft.value = filterDraftInValues.value.join('\n')
  }
  filters.value = [...filters.value, draft]
  filterDraft.value = { field: '', op: '=', value: '' }
  filterDraftInValues.value = []
  runQuery()
}
/** 一键空值/非空值 */
function applyQuickFilter(fieldKey: string, op: 'IS NULL' | 'IS NOT NULL') {
  filters.value = [...filters.value, { field: fieldKey, op, value: '' }]
  runQuery()
}
/** 移除一条筛选条件并重查 */
function removeFilterAt(idx: number) {
  filters.value = filters.value.filter((_, i) => i !== idx)
  runQuery()
}
/** 复制当前筛选条件 JSON 到剪贴板 */
async function copyFiltersAsJson() {
  const payload = JSON.stringify({ filters: filters.value, filterLogic: filterLogic.value }, null, 2)
  try {
    await navigator.clipboard.writeText(payload)
    ElMessage.success('已复制条件 JSON 到剪贴板')
  } catch {
    ElMessage.warning('剪贴板复制失败 (浏览器可能未授权)')
  }
}
/** 从剪贴板粘贴 JSON 填充筛选条件 (协作分享) */
async function pasteFiltersFromJson() {
  try {
    const txt = await navigator.clipboard.readText()
    const parsed = JSON.parse(txt)
    if (!parsed || !Array.isArray(parsed.filters)) throw new Error('格式错误')
    const logic = parsed.filterLogic === 'OR' ? 'OR' : 'AND'
    const sanitized: FilterCondition[] = parsed.filters
      .filter((f: any) => f && typeof f.field === 'string' && typeof f.op === 'string')
      .map((f: any) => ({ field: f.field, op: f.op, value: f.value }))
    filters.value = sanitized
    filterLogic.value = logic
    ElMessage.success(`已从剪贴板导入 ${sanitized.length} 条条件`)
    runQuery()
  } catch {
    ElMessage.error('剪贴板内容不是有效的筛选条件 JSON')
  }
}

/** runQuery 后保存当前 filters + filterLogic 到 sessionStorage */
function persistFilters() {
  saveFilter(reportId, { filters: filters.value, filterLogic: filterLogic.value })
}
/** 组件挂载时恢复 (如果当前 result 已就绪,自动重查一次以应用) */
function restoreFilters() {
  const saved = loadFilter(reportId)
  if (!saved) return false
  // 防御: 丢弃异常值 (如早期缺陷产生的 'undefined'), 避免恢复后一直查不到数据
  filters.value = (saved.filters || []).filter(f => {
    if (!f || !f.field) return false
    if (['IS NULL', 'IS NOT NULL'].includes(f.op)) return true
    const v = String(f.value ?? '')
    return v !== 'undefined' && v !== 'null'
  })
  filterLogic.value = saved.filterLogic || 'AND'
  // 预取筛选中字典列的选项, 使 tag 能显示 label 而非存储值
  for (const f of filters.value) {
    const code = filterDictCodes.value[f?.field || '']
    if (code) ensureFilterOptions(code)
  }
  return filters.value.length > 0
}

/** 把筛选条件应用到 (响应式) 操作符下拉 */
watch(filterDraft, d => {
  if (d.op === 'IS NULL' || d.op === 'IS NOT NULL') d.value = ''
})

/** 渲染单条筛选的显示文案: 优先用列 label,否则用 key */
function displayFilter(f: FilterCondition): string {
  const cols = result.value?.columns || []
  const c = cols.find(c => c.key === f.field)
  const name = c ? (c.label || c.key) : f.field
  if (f.op === 'IS NULL' || f.op === 'IS NOT NULL') return `${name} ${f.op}`
  // 字典列: 存储值 -> 显示 label
  const v = ` ${dictLabelsFor(f.field, String(f.value ?? ''))}`
  return `${name} ${f.op}${v}`
}

// ===== 游标式缓冲分页 =====
const BATCH_SIZE = 100 // 每批从后台加载的行数
const buffer = ref<any[][]>([]) // 已加载的缓冲数据
const hasMore = ref(false) // 后台是否还有更多数据
const loadingMore = ref(false) // 正在加载下一批
const fullLoaded = ref(false) // 图表模式全量加载标记
const isFavorited = ref(false)

// ===== 图表可视化 =====
const viewMode = ref<'table' | 'chart'>('table')
const chartDisplayMode = ref<'single' | 'dashboard'>('single')
const chartConfigs = ref<ChartConfig[]>([])
const currentChartId = ref<number | null>(null)
const currentChartConfig = computed(() =>
  chartConfigs.value.find(c => c.id === currentChartId.value) || null
)
const chartDialogVisible = ref(false)
const editingChart = ref<ChartConfig | null>(null)

// ===== 订阅推送 =====
const subDlgVisible = ref(false)
const subPresetReportId = ref<number | undefined>(undefined)
const subPresetParams = ref<Record<string, any>>({})
const subEditData = ref<Subscription | null>(null)

function openSubscribeDialog() {
  if (!report.value?.id) return
  subEditData.value = null
  subPresetReportId.value = report.value.id
  subPresetParams.value = { ...paramValues }
  subDlgVisible.value = true
}

function onSubSaved() {
  ElMessage.success('订阅已保存，可在"我的订阅"中查看')
}

// ===== 预警告警 =====
const alertDlgVisible = ref(false)
const alertPresetReportId = ref<number | undefined>(undefined)
const alertPresetParams = ref<Record<string, any>>({})

function openAlertDialog() {
  if (!report.value?.id) return
  alertPresetReportId.value = report.value.id
  alertPresetParams.value = { ...paramValues }
  alertDlgVisible.value = true
}

function onAlertSaved() {
  ElMessage.success('预警规则已保存，可在"预警规则"中查看')
}

// ===== 跨子报表对比图表 (M13) =====
const compareChartDlgVisible = ref(false)
const compareChartData = ref<any>(null)
const compareChartType = ref<'bar' | 'line' | 'area'>('bar')
const compareChartColumns = ref<ColumnMeta[]>([])

function openCompareChartDialog() {
  if (!report.value?.id) return
  compareChartColumns.value = getFirstSubResultColumns() || []
  compareChartDlgVisible.value = true
}

function getFirstSubResultColumns(): ColumnMeta[] | undefined {
  for (const sub of report.value?.subReports || []) {
    const r = subResults[sub.subReportId]
    if (r?.success && r.data?.columns) {
      return r.data.columns
    }
  }
  return undefined
}

function onCompareChartGenerated(data: any) {
  compareChartData.value = data
  compareChartType.value = data.chartType as 'bar' | 'line' | 'area' || 'bar'
  ElMessage.success('对比图表已生成')
}
const subViewMode = reactive<Record<number, 'table' | 'chart'>>({})
const subChartConfigs = reactive<Record<number, ChartConfig[]>>({})
const subCurrentChartId = reactive<Record<number, number | null>>({})
const chartDialogTargetSubId = ref<number | null>(null)

const dialogReportId = computed(() => {
  if (chartDialogTargetSubId.value !== null) return chartDialogTargetSubId.value
  return reportId || 0
})
const dialogColumns = computed(() => {
  if (chartDialogTargetSubId.value !== null) {
    return subResults[chartDialogTargetSubId.value]?.data?.columns || []
  }
  return result.value?.columns || []
})

function getSubChartConfig(subReportId: number): ChartConfig | null {
  const list = subChartConfigs[subReportId] || []
  const id = subCurrentChartId[subReportId]
  return list.find(c => c.id === id) || null
}

// ===== 表头显示配置（前端 localStorage） =====
const headerFlat = ref<HeaderNode[]>([])
const headerTree = computed(() => buildHeaderTree(headerFlat.value))
const displayedColumns = computed(() => {
  if (!result.value) return []
  return applyHeaderConfig(result.value.columns || [], headerFlat.value)
})

// ===== 动态字典下拉 (M8) =====
const paramOptions = ref<Record<string, DictOption[]>>({})
// 树形字典的客户端 cache: 根节点 + 已加载的 children
const paramTreeCache = ref<Record<string, { rootNodes: DictOption[]; byValue: Record<string, DictOption> }>>({})
const loadedChildren = ref<Record<string, Record<string, DictOption[]>>>({})
const dictMetaCache = ref<Record<string, DynamicDict | null>>({})
const dictLoading = ref<Record<string, boolean>>({})
const treeProps = { value: 'value', label: 'label', children: 'children' }
const treeSelectRefs = ref<Record<string, any>>({})
// 树形节点路径缓存: paramName -> (value -> fullPath)
const paramTreePaths = ref<Record<string, Record<string, string>>>({})
// 树形节点父级值链缓存: paramName -> (value -> ["0", "省code", "市code", ...value])
const paramTreeValueChains = ref<Record<string, Record<string, string[]>>>({})
// 树形参数的数据权限范围: paramName -> scopeValue (仅显示从根到 scopeValue 的路径及 scopeValue 的子节点)
const paramTreeScope = ref<Record<string, string>>({})
// 树形参数就绪标志: loadParamOptions 完成后才渲染 el-tree-select, 避免懒加载时序问题
const treeReady = ref<Record<string, boolean>>({})

function getDictMeta(code?: string): { treeMode: boolean; remoteSearch: boolean } {
  if (!code) return { treeMode: false, remoteSearch: false }
  const m = dictMetaCache.value[code]
  if (!m) return { treeMode: false, remoteSearch: false }
  return { treeMode: !!m.treeMode, remoteSearch: !!m.remoteSearch }
}

// 获取选中树形节点的完整路径
function getSelectedTreePath(paramName: string): string {
  const selectedValue = paramValues[paramName]
  if (!selectedValue) return ''
  const pathCache = paramTreePaths.value[paramName]
  if (!pathCache) return String(selectedValue)
  return pathCache[String(selectedValue)] || String(selectedValue)
}

// tree-select显示/隐藏时的回调
function onTreeSelectVisChange(paramName: string, visible: boolean) {
  if (visible) {
    expandTreeToSelected(paramName)
  }
}

// 等待 el-tree 注册指定 key 的节点 (lazy 模式下节点注册有延迟)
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

// 打开树形下拉时, 自动加载并展开到当前选中节点
async function expandTreeToSelected(paramName: string) {
  const treeRef = treeSelectRefs.value[paramName]
  if (!treeRef) return
  const selectedValue = paramValues[paramName]
  if (!selectedValue) return
  const chain = paramTreeValueChains.value[paramName]?.[String(selectedValue)]
  if (!chain || chain.length < 2) return

  const param = (report.value?.params || []).find(p => p.paramName === paramName)
  if (!param?.dictCode) return

  // 等待树渲染和根节点懒加载完成
  await nextTick()
  await new Promise(r => setTimeout(r, 100))

  // el-tree-select 通过 treeRef 属性暴露底层 el-tree 实例;
  // 兼容部分版本直接代理方法的情况
  const tree: any = treeRef.treeRef || treeRef
  const treeCache = getOrCreateTreeCache(paramName)

  // 找到链中最深的一个已在 rootNodes 中的祖先, 从它开始展开
  let startIdx = 0
  for (let i = chain.length - 2; i >= 0; i--) {
    const v = String(chain[i])
    if (treeCache.rootNodes.some(n => String(n.value) === v)) {
      startIdx = i
      break
    }
  }

  // 1. 预加载路径上每个祖先的子节点 (存入 loadedChildren 缓存)
  for (let i = startIdx; i < chain.length - 1; i++) {
    const parentValue = String(chain[i])
    const childrenCache = getOrCreateLoadedChildren(paramName)
    if (!childrenCache[parentValue]) {
      try {
        const resp: any = await dynamicDictApi.children(param.dictCode, parentValue)
        const raw = (resp.data || []) as DictOption[]
        const pathCache = getOrCreateTreePathCache(paramName)
        const parentPath = pathCache[parentValue] || String(parentValue)
        const clean = raw.map((child: DictOption) => {
          const copy: any = { ...child }
          delete copy.children
          const childValue = String(child.value)
          const fullPath = parentPath + '-' + (child.label || childValue)
          if (!pathCache[childValue]) {
            pathCache[childValue] = fullPath
          }
          copy._fullPath = fullPath
          return copy
        })
        childrenCache[parentValue] = clean
        for (const c of clean) {
          if (c.value != null) treeCache.byValue[String(c.value)] = c
        }
      } catch { break }
    }
  }

  await nextTick()

  // 2. 逐级展开树节点 (使用 waitForTreeNode 等待节点注册, 懒加载从缓存命中)
  // 必须调用 node.expand() 而非 node.expanded = true, 否则懒加载不会触发
  for (let i = startIdx; i < chain.length - 1; i++) {
    const ancestorValue = String(chain[i])
    try {
      const node = await waitForTreeNode(tree, ancestorValue)
      if (node && !node.expanded) {
        if (typeof node.expand === 'function' && node.shouldLoadData?.()) {
          await new Promise<void>((resolve) => {
            node.expand(() => resolve())
          })
          await new Promise(r => setTimeout(r, 150))
        } else {
          node.expanded = true
          await new Promise(r => setTimeout(r, 80))
        }
      }
    } catch { /* ignore */ }
  }

  // 3. 高亮目标节点
  await nextTick()
  try {
    const targetNode = await waitForTreeNode(tree, String(selectedValue), 8)
    tree.setCurrentKey?.(String(selectedValue))
  } catch { /* ignore */ }
}

async function ensureDictMeta(code: string): Promise<DynamicDict | null> {
  if (code in dictMetaCache.value) return dictMetaCache.value[code]
  try {
    const resp: any = await dynamicDictApi.getByCode(code)
    dictMetaCache.value[code] = resp.data
    return resp.data
  } catch {
    dictMetaCache.value[code] = null
    return null
  }
}

function parseManualOptions(raw: any): DictOption[] {
  if (!raw) return []
  if (Array.isArray(raw)) return raw as DictOption[]
  if (typeof raw === 'string') {
    try {
      const arr = JSON.parse(raw)
      return Array.isArray(arr) ? arr : []
    } catch {
      return []
    }
  }
  return []
}

function getOrCreateTreeCache(paramName: string) {
  if (!paramTreeCache.value[paramName]) {
    paramTreeCache.value[paramName] = { rootNodes: [], byValue: {} }
  }
  return paramTreeCache.value[paramName]
}

function getOrCreateLoadedChildren(paramName: string) {
  if (!loadedChildren.value[paramName]) {
    loadedChildren.value[paramName] = {}
  }
  return loadedChildren.value[paramName]
}

function getOrCreateTreePathCache(paramName: string) {
  if (!paramTreePaths.value[paramName]) {
    paramTreePaths.value[paramName] = {}
  }
  return paramTreePaths.value[paramName]
}


async function loadParamOptions(p: ReportParam) {
  if (p.paramType !== 'select') return
  if (!p.dictCode) {
    const manual = parseManualOptions(p.manualOptions)
    if (manual.length) {
      paramOptions.value[p.paramName] = manual
    } else {
      paramOptions.value[p.paramName] = []
    }
    return
  }
  const meta = await ensureDictMeta(p.dictCode)
  if (!meta) { paramOptions.value[p.paramName] = []; return }

  if (!meta.treeMode) {
    // 非树形: 走 el-select 流程
    dictLoading.value[p.paramName] = true
    try {
      const resp: any = await dynamicDictApi.options(p.dictCode)
      paramOptions.value[p.paramName] = (resp.data || []) as DictOption[]
    } catch {
      paramOptions.value[p.paramName] = []
    } finally {
      dictLoading.value[p.paramName] = false
    }
    return
  }

   // 树形: 根据数据权限范围决定加载方式
   const cache = getOrCreateTreeCache(p.paramName)
   if (cache.rootNodes.length === 0) {
     const treeRootValue = meta.treeRootValue || '0'
     const scopeValue = String(paramValues[p.paramName] || '')

     // 权限范围模式: scopeValue 非 "0" 时, 只加载从根到 scopeValue 的路径 + scope 子节点
     if (scopeValue && scopeValue !== treeRootValue && scopeValue !== '0') {
       paramTreeScope.value[p.paramName] = scopeValue
       const ok = await constructScopedTree(p, scopeValue)
       if (!ok) {
         delete paramTreeScope.value[p.paramName]
       }
     }

     // 如果 scope 构建失败或 scope 为 "0", 全量加载根节点
     if (cache.rootNodes.length === 0) {
       dictLoading.value[p.paramName] = true
       try {
         const resp: any = await dynamicDictApi.options(p.dictCode, treeRootValue)
         const raw = (resp.data || []) as DictOption[]
         cache.rootNodes = raw.map((n: DictOption) => {
           const copy: any = { ...n }
           delete copy.children
           copy._fullPath = n.label || String(n.value)
           return copy
         })
         cache.byValue = {}
         const pathCache = getOrCreateTreePathCache(p.paramName)
         for (const n of cache.rootNodes) {
           if (n.value != null) {
             cache.byValue[String(n.value)] = n
             pathCache[String(n.value)] = n._fullPath
           }
         }
       } catch {
         cache.rootNodes = []
       } finally {
         dictLoading.value[p.paramName] = false
       }
     }
   }

  // 树形参数就绪: 缓存已填充, 可以安全渲染 el-tree-select
  treeReady.value[p.paramName] = true

  // 树形参数: 如果当前值不在路径缓存中(如直接输入代码或从 localStorage 恢复),
  // 调 label API 获取完整路径并填入缓存, 使 overlay 能显示中文路径
  await ensureTreePathForParam(p)
}

async function ensureTreePathForParam(p: ReportParam) {
  if (!p.dictCode) return
  const meta = getDictMeta(p.dictCode)
  if (!meta.treeMode) return
  const val = paramValues[p.paramName]
  if (val == null || String(val) === '') return
  const pathCache = getOrCreateTreePathCache(p.paramName)
  const key = String(val)
  const existingChain = paramTreeValueChains.value[p.paramName]?.[key]
  // 仅当 path 和 parentValues 都已缓存时才跳过
  if (pathCache[key] && existingChain) return
  try {
    const resp: any = await dynamicDictApi.label(p.dictCode!, val)
    // API 返回的路径优先级最高 (使用 " / " 分隔符), 覆盖 tree 加载时用 "-" 拼接的路径
    if (resp.data?.fullPath) {
      pathCache[key] = resp.data.fullPath
    } else if (resp.data?.label && !pathCache[key]) {
      pathCache[key] = resp.data.label
    }
    if (resp.data?.parentValues && Array.isArray(resp.data.parentValues)) {
      if (!paramTreeValueChains.value[p.paramName]) {
        paramTreeValueChains.value[p.paramName] = {}
      }
      paramTreeValueChains.value[p.paramName][key] = resp.data.parentValues
    }
  } catch { /* 静默: label API 不可用时回退显示原始值 */ }
}

/**
 * 构建权限范围内的树: 仅加载从根到 scopeValue 的路径节点 + scopeValue 的子节点 (懒加载)
 * - 调 label API 获取 parentValues 链和 fullPath
 * - 将路径上每个祖先的 "子节点" 预填充为单节点 (只有路径上的下一个, 不含兄弟)
 * - rootNodes 仅包含根节点
 * - scopeValue 本身的子节点不预填充, 展开时通过 lazy load 从 API 获取
 * 返回 true 表示构建成功
 */
async function constructScopedTree(p: ReportParam, scopeValue: string): Promise<boolean> {
  try {
    const resp: any = await dynamicDictApi.label(p.dictCode!, scopeValue)
    const fullPath = resp.data?.fullPath as string
    const parentValues = resp.data?.parentValues as string[]
    if (!fullPath || !parentValues || parentValues.length < 2) return false

    const labels = fullPath.split(' / ')
    const childrenCache = getOrCreateLoadedChildren(p.paramName)
    const pathCache = getOrCreateTreePathCache(p.paramName)
    const treeCache = getOrCreateTreeCache(p.paramName)

    // 为路径上每个祖先 (除最后一个 scope 节点) 预填充单子节点
    // 树懒加载时只会返回路径上的下一个节点, 不会查询兄弟节点 (数据权限安全)
    for (let i = 0; i < parentValues.length - 1; i++) {
      const parentValue = String(parentValues[i])
      const childValue = String(parentValues[i + 1])
      const childLabel = labels[i + 1] || childValue
      const childNode: any = { value: childValue, label: childLabel }
      delete childNode.children
      childrenCache[parentValue] = [childNode]
      pathCache[childValue] = labels.slice(0, i + 2).join(' / ')
      treeCache.byValue[childValue] = childNode
    }

    // rootNodes 仅包含根节点
    const rootValue = String(parentValues[0])
    const rootLabel = labels[0] || rootValue
    const rootNode: any = { value: rootValue, label: rootLabel }
    delete rootNode.children
    rootNode._fullPath = rootLabel
    treeCache.rootNodes = [rootNode]
    treeCache.byValue[rootValue] = rootNode
    pathCache[rootValue] = rootLabel

    // 缓存 scopeValue 的 parentValues 链 (供 expandTreeToSelected 使用)
    if (!paramTreeValueChains.value[p.paramName]) {
      paramTreeValueChains.value[p.paramName] = {}
    }
    paramTreeValueChains.value[p.paramName][scopeValue] = parentValues.map(String)

    return true
  } catch {
    return false
  }
}

async function ensureAllTreePaths() {
  const params = report.value?.params || []
  await Promise.all(params.filter(p => p.paramType === 'select' && p.dictCode).map(ensureTreePathForParam))
}

async function onTreeLazyLoad(p: ReportParam, node: any, resolve: (data: any[]) => void) {
  if (!p.dictCode) { resolve([]); return }
  try {
    // el-tree-select 2.7 lazy 模式: node.value 始终是 undefined, 真实 value 在 node.data.value
    // node.level === 0 且无 data → 虚拟根节点, 返回 rootNodes
    // node.level === 0 但有 data → :data 提供的根节点被展开, 需要返回该节点的子节点
    const realValue = node.data ? node.data.value : node.value
    if ((node.level === 0 && !node.data) || realValue == null || realValue === '') {
      const cache = getOrCreateTreeCache(p.paramName)
      resolve(cache.rootNodes)
      return
    }
    // 已有缓存: 直接返回 (增量刷新)
    const childrenCache = getOrCreateLoadedChildren(p.paramName)
    const key = String(realValue)
    if (childrenCache[key]) {
      resolve(childrenCache[key])
      return
    }
    // 未加载: 调 children API
    const resp: any = await dynamicDictApi.children(p.dictCode, realValue)
    const raw = (resp.data || []) as DictOption[]
    const pathCache = getOrCreateTreePathCache(p.paramName)
    // 获取父节点的路径
    const parentPath = pathCache[key] || String(realValue)
    // 为子节点添加路径信息，但保持原始label
    const clean = raw.map((child: DictOption) => {
      const copy: any = { ...child }
      delete copy.children
      const childValue = String(child.value)
      const fullPath = parentPath + '-' + (child.label || childValue)
      // 仅在 pathCache 不存在时设置, 避免覆盖 label API 返回的 " / " 分隔路径
      if (!pathCache[childValue]) {
        pathCache[childValue] = fullPath
      }
      copy._fullPath = fullPath
      return copy
    })
    childrenCache[key] = clean
    const treeCache = getOrCreateTreeCache(p.paramName)
    for (const c of clean) {
      if (c.value != null) treeCache.byValue[String(c.value)] = c
    }
    resolve(clean)
  } catch (e) {
    resolve([])
  }
}

async function onRemoteSearch(p: ReportParam, keyword: string) {
  if (!p.dictCode) return
  if (!getDictMeta(p.dictCode).remoteSearch) return
  dictLoading.value[p.paramName] = true
  try {
    const resp: any = await dynamicDictApi.options(p.dictCode, undefined, keyword)
    paramOptions.value[p.paramName] = (resp.data || []) as DictOption[]
  } catch {
    paramOptions.value[p.paramName] = []
  } finally {
    dictLoading.value[p.paramName] = false
  }
}

const pagedRows = computed(() => {
  if (!result.value) return []
  const start = (pageNum.value - 1) * pageSize.value
  const cols = (result.value && result.value.columns) || []
  return indexedFilteredRows.value.slice(start, start + pageSize.value).map(({ row, idx }) => {
    const o: Record<string, any> = {}
    cols.forEach((c: any, i: number) => { o[c.key] = row[i] })
    o.__idx = idx // 样式查找用的原始行号
    return o
  })
})

// ===== 图表数据联动 =====
const chartFilter = ref<{ column: string; value: string } | null>(null)

/** 带原始 buffer 行号的过滤视图 —— 样式索引 (cellStyles 行号=响应行号=buffer 下标) 靠它对齐 */
const indexedFilteredRows = computed(() => {
  if (!result.value) return [] as { row: any[]; idx: number }[]
  const rows = buffer.value
  const cf = chartFilter.value
  if (!cf) return rows.map((row, idx) => ({ row, idx }))
  const cols = result.value.columns || []
  const colIdx = cols.findIndex(c => c.key === cf.column || c.label === cf.column)
  const out: { row: any[]; idx: number }[] = []
  for (let idx = 0; idx < rows.length; idx++) {
    const row = rows[idx]
    if (colIdx < 0 || String(row[colIdx] ?? '') === cf.value) out.push({ row, idx })
  }
  return out
})

const filteredRows = computed(() => indexedFilteredRows.value.map(x => x.row))

const filteredTotal = computed(() => filteredRows.value.length)

// displayTotal: 当 hasMore 时多加一页，让 pager 显示"下一页"按钮
const displayTotal = computed(() => filteredTotal.value + (hasMore.value && !fullLoaded.value ? pageSize.value : 0))

function onChartClick(payload: { column: string; value: string }) {
  if (chartFilter.value?.column === payload.column && chartFilter.value?.value === payload.value) {
    chartFilter.value = null
  } else {
    chartFilter.value = { ...payload }
    viewMode.value = 'table'
    pageNum.value = 1
  }
}

function clearChartFilter() {
  chartFilter.value = null
}

// 检查必填项是否已填
function isQueryAllowed(): boolean {
  if (!report.value || !report.value.params) return true
  for (const p of report.value.params) {
    // 只检查必填项
    if (p.isRequired) {
      const value = paramValues[p.paramName]
      // 检查是否为空
      if (value === undefined || value === null || value === '' || (Array.isArray(value) && value.length === 0)) {
        return false
      }
    }
  }
  return true
}

// 生成 el-form 校验规则
const formRules = computed(() => {
  const rules: Record<string, any[]> = {}
  for (const p of report.value?.params || []) {
    if (p.isRequired) {
      rules[p.paramName] = [
        { required: true, message: `请填写${p.paramLabel || p.paramName}`, trigger: 'blur' },
        { validator: (_rule: any, value: any, callback: any) => {
          if (value === undefined || value === null || value === '' || (Array.isArray(value) && value.length === 0)) {
            callback(new Error(`请填写${p.paramLabel || p.paramName}`))
          } else {
            callback()
          }
        }, trigger: 'change' }
      ]
    }
  }
  return rules
})

// 获取未填的必填项列表
function getUnfilledRequired(): string[] {
  if (!report.value || !report.value.params) return []
  const unfilled: string[] = []
  for (const p of report.value.params) {
    if (p.isRequired) {
      const value = paramValues[p.paramName]
      if (value === undefined || value === null || value === '' || (Array.isArray(value) && value.length === 0)) {
        unfilled.push(p.paramLabel || p.paramName)
      }
    }
  }
  return unfilled
}

// ===== 组合报表内联执行 (M10) =====
const compositeMergedParams = ref<ReportParam[]>([])
const compositeParamValues = reactive<Record<string, any>>({})
const subResults = reactive<Record<number, CompositeSubResult | null>>({})
const subLoading = reactive<Record<number, boolean>>({})
const compositeLoading = ref(false)

// ===== 子报表条件样式 (任务6.2): 每子报表独立 key/索引 =====
const subStyleIndexes = reactive<Record<number, StyleIndex>>({})
function registerSubStyles(subId: number, d: any) {
  const defs: CellStyleDef[] | null | undefined = d?.styleDefs
  const cells: CellStyles | null | undefined = d?.cellStyles
  subStyleIndexes[subId] = buildStyleIndex(cells ?? null)
  applyStyleDefs(`sub-${subId}`, defs ?? null)
}
function subCellClass(subId: number) {
  return ({ row, column }: { row: any; column: any }) =>
    cellStyleClass(`sub-${subId}`, subStyleIndexes[subId] ?? new Map(), colKeyOf(column), row?.__idx)
}

async function loadCompositeParams() {
  try {
    const resp: any = await compositeApi.mergedParams(reportId)
    compositeMergedParams.value = resp.data || []
    compositeMergedParams.value.forEach(p => {
      compositeParamValues[p.paramName] = p.defaultValue || ''
    })
  } catch (e: any) {
    ElMessage.error('加载合并参数失败: ' + (e.message || e))
  }
}

async function executeSubReport(subReportId: number) {
  subLoading[subReportId] = true
  try {
    const resp: any = await compositeApi.executeSub(reportId, subReportId, { ...compositeParamValues })
    subResults[subReportId] = resp.data
    if (resp.data.success) {
      registerSubStyles(subReportId, resp.data?.data)
      if (!subViewMode[subReportId]) subViewMode[subReportId] = 'table'
      if (!subChartConfigs[subReportId]) await loadSubChartConfigs(subReportId)
    } else {
      ElMessage.warning(`${resp.data.subReportName} 执行失败: ${resp.data.errorMessage}`)
    }
  } catch (e: any) {
    subResults[subReportId] = {
      subReportId, subReportName: '', subReportCode: '',
      success: false, errorMessage: e.message || String(e)
    }
    ElMessage.error('执行失败: ' + (e.message || e))
  } finally {
    subLoading[subReportId] = false
  }
}

async function executeAllSubs() {
  if (!report.value?.subReports?.length) return
  compositeLoading.value = true
  try {
    const resp: any = await compositeApi.executeAll(reportId, { ...compositeParamValues })
    const results: CompositeSubResult[] = resp.data || []
    results.forEach(r => {
      subResults[r.subReportId] = r
      if (r.success) registerSubStyles(r.subReportId, (r as any).data)
      if (r.success && !subViewMode[r.subReportId]) subViewMode[r.subReportId] = 'table'
    })
    await Promise.all(
      results.filter(r => r.success && !subChartConfigs[r.subReportId])
        .map(r => loadSubChartConfigs(r.subReportId))
    )
    const failed = results.filter(r => !r.success)
    if (failed.length === 0) {
      ElMessage.success(`全部 ${results.length} 个子报表执行完成`)
    } else {
      ElMessage.warning(`${results.length - failed.length} 成功, ${failed.length} 失败`)
    }
  } catch (e: any) {
    ElMessage.error('批量执行失败: ' + (e.message || e))
  } finally {
    compositeLoading.value = false
  }
}

function resetCompositeParams() {
  compositeMergedParams.value.forEach(p => {
    compositeParamValues[p.paramName] = p.defaultValue || ''
  })
  Object.keys(subResults).forEach(k => delete subResults[Number(k)])
}

async function loadReport() {
  const resp: any = await reportApi.get(reportId)
  report.value = resp.data
  Object.keys(paramValues).forEach(k => delete paramValues[k])
  Object.keys(paramOptions.value).forEach(k => delete paramOptions.value[k])
  Object.keys(paramTreeCache.value).forEach(k => delete paramTreeCache.value[k])
  Object.keys(loadedChildren.value).forEach(k => delete loadedChildren.value[k])
  Object.keys(paramTreePaths.value).forEach(k => delete paramTreePaths.value[k])
  Object.keys(paramTreeValueChains.value).forEach(k => delete paramTreeValueChains.value[k])
  Object.keys(paramTreeScope.value).forEach(k => delete paramTreeScope.value[k])
  Object.keys(treeReady.value).forEach(k => delete treeReady.value[k])
  result.value = null
  for (const p of resp.data.params || []) {
    paramValues[p.paramName] = p.defaultValue || (p.paramType === 'daterange' ? [] : '')
  }
  // 恢复上次查询参数（在 loadParamOptions 之前, 使 scope = 保存的值而非默认值）
  loadParamsFromStorage()
  // 应用 URL 查询参数（支持 Dashboard 下钻场景）
  applyQueryParamsToParams()
  await Promise.all((resp.data.params || []).map((p: ReportParam) => loadParamOptions(p)))
  // 加载表头显示配置（优先从数据库，降级到 localStorage）
  try {
    const dbConfig = await loadHeaderConfigFromDb(reportId)
    if (dbConfig.length > 0) {
      headerFlat.value = dbConfig
    } else {
      headerFlat.value = getHeaderConfig(reportId)
    }
  } catch {
    headerFlat.value = getHeaderConfig(reportId)
  }
  // 加载收藏状态
  try {
    const favResp: any = await favoriteApi.check(reportId)
    isFavorited.value = favResp.data?.favorited || false
  } catch { /* 静默 */ }
  // 加载图表配置
  await loadChartConfigs()
  // 筛选字典列支持: 加载列字典配置, 使字典列筛选值用下拉选择
  try {
    const cdResp: any = await reportApi.listColumnDicts(reportId)
    const m: Record<string, string> = {}
    for (const it of (cdResp?.data || [])) {
      if (it?.columnName && it?.dictCode) m[it.columnName] = it.dictCode
    }
    filterDictCodes.value = m
  } catch { /* 静默, 筛选仍可用文本输入 */ }
  // 任务 add-custom-result-filter 3.2: 恢复 sessionStorage 中的筛选条件 (需在列字典配置之后, 以便预取选项)
  restoreFilters()
  // 合订报表: 加载合并参数
  if (report.value?.isComposite) {
    await loadCompositeParams()
  }
}

// ===== 参数记忆 (localStorage) =====
function saveParamsToStorage() {
  try {
    localStorage.setItem(`report_params_${reportId}`, JSON.stringify(paramValues))
  } catch { /* ignore quota errors */ }
}

function loadParamsFromStorage() {
  try {
    const saved = localStorage.getItem(`report_params_${reportId}`)
    if (!saved) return
    const obj = JSON.parse(saved)
    for (const p of report.value?.params || []) {
      if (p.paramName in obj) {
        paramValues[p.paramName] = obj[p.paramName]
      }
    }
  } catch { /* ignore parse errors */ }
}

async function toggleFavorite() {
  try {
    if (isFavorited.value) {
      await favoriteApi.remove(reportId)
      isFavorited.value = false
      ElMessage.success('已取消收藏')
    } else {
      await favoriteApi.add(reportId)
      isFavorited.value = true
      ElMessage.success('已收藏')
    }
  } catch (e: any) {
    ElMessage.error(e.message || '操作失败')
  }
}

// ===== 图表配置 =====
async function loadChartConfigs() {
  try {
    const resp: any = await chartApi.list(reportId)
    chartConfigs.value = resp.data || []
    if (chartConfigs.value.length > 0 && !currentChartId.value) {
      currentChartId.value = chartConfigs.value[0].id!
    }
    if (chartConfigs.value.length === 0) {
      currentChartId.value = null
    }
  } catch {
    chartConfigs.value = []
  }
}

function openChartDialog(cfg: ChartConfig | null) {
  chartDialogTargetSubId.value = null
  editingChart.value = cfg
  chartDialogVisible.value = true
}

async function onChartSaved() {
  if (chartDialogTargetSubId.value !== null) {
    await loadSubChartConfigs(chartDialogTargetSubId.value)
    chartDialogTargetSubId.value = null
  } else {
    await loadChartConfigs()
  }
}

async function deleteCurrentChart() {
  if (!currentChartConfig.value || !currentChartConfig.value.id) return
  await deleteChart(currentChartConfig.value)
}

async function deleteChart(cfg: ChartConfig) {
  if (!cfg.id) return
  try {
    await ElMessageBox.confirm(
      `确定删除图表「${cfg.name}」吗？`,
      '删除确认',
      { type: 'warning' }
    )
    await chartApi.remove(cfg.id)
    ElMessage.success('已删除')
    if (currentChartId.value === cfg.id) currentChartId.value = null
    await loadChartConfigs()
  } catch (e: any) {
    if (e !== 'cancel') ElMessage.error(e?.message || '删除失败')
  }
}

// ===== 子报表图表 =====
async function loadSubChartConfigs(subReportId: number) {
  try {
    const resp: any = await chartApi.list(subReportId)
    subChartConfigs[subReportId] = resp.data || []
    if (subChartConfigs[subReportId].length > 0 && !subCurrentChartId[subReportId]) {
      subCurrentChartId[subReportId] = subChartConfigs[subReportId][0].id!
    }
    if (subChartConfigs[subReportId].length === 0) {
      subCurrentChartId[subReportId] = null
    }
  } catch {
    subChartConfigs[subReportId] = []
  }
}

function openSubChartDialog(subReportId: number, cfg: ChartConfig | null) {
  chartDialogTargetSubId.value = subReportId
  editingChart.value = cfg
  chartDialogVisible.value = true
}

async function deleteSubChart(subReportId: number) {
  const cfg = getSubChartConfig(subReportId)
  if (!cfg || !cfg.id) return
  try {
    await ElMessageBox.confirm(
      `确定删除图表「${cfg.name}」吗？`,
      '删除确认',
      { type: 'warning' }
    )
    await chartApi.remove(cfg.id)
    ElMessage.success('已删除')
    if (subCurrentChartId[subReportId] === cfg.id) subCurrentChartId[subReportId] = null
    await loadSubChartConfigs(subReportId)
  } catch (e: any) {
    if (e !== 'cancel') ElMessage.error(e?.message || '删除失败')
  }
}

function coerceParams(values: Record<string, any>, declared: any[] = []): Record<string, any> {
  const out: Record<string, any> = { ...values }
  const safeDeclared = declared || []
  for (const p of safeDeclared) {
    const v = values[p.paramName]
    if (v === undefined || v === null || v === '') { continue }
    if (p.paramType === 'number' || p.paramType === 'integer' || p.paramType === 'decimal') {
      const n = Number(v)
      out[p.paramName] = isNaN(n) ? v : n
    } else {
      out[p.paramName] = v
    }
  }
  return out
}

async function runQuery() {
  // el-form 内联校验
  if (formRef.value) {
    try {
      await formRef.value.validate()
    } catch {
      ElMessage.warning('请检查表单中的必填项')
      return
    }
  }
  // 确保树形参数的中文路径已回显（用户可能直接输入了代码）
  await ensureAllTreePaths()
  loading.value = true
  pageNum.value = 1
  errorInfo.value = null
  try {
    const resp: any = await reportApi.execute(
      reportId,
      coerceParams(paramValues, report.value?.params),
      0,
      BATCH_SIZE,
      filters.value.length ? filters.value : undefined,
      filterLogic.value
    )
    result.value = resp.data
    buffer.value = resp.data.rows || []
    setStylesFromResponse(resp.data)
    hasMore.value = !!resp.data.hasMore
    fullLoaded.value = false
    saveParamsToStorage()
    persistFilters()
    if (resp.data.total === 0) ElMessage.info('查询完成，无数据')
  } catch (e: any) {
    result.value = null
    const msg = e?.message || e?.response?.data?.message || '查询失败'
    const details = e?.data || e?.response?.data?.data || undefined
    errorInfo.value = {
      message: msg,
      details: details || undefined
    }
  } finally { loading.value = false }
}

// 加载下一批数据（游标式缓冲分页）
async function loadNextBatch() {
  if (!hasMore.value || loadingMore.value || fullLoaded.value) return
  loadingMore.value = true
  try {
    const offset = buffer.value.length
    const resp: any = await reportApi.execute(
      reportId,
      coerceParams(paramValues, report.value?.params),
      offset,
      BATCH_SIZE,
      filters.value.length ? filters.value : undefined,
      filterLogic.value
    )
    const rows = resp.data.rows || []
    appendStylesFromBatch(resp.data, buffer.value.length) // 行号偏移=本批前已有行数
    buffer.value = buffer.value.concat(rows)
    hasMore.value = !!resp.data.hasMore
    if (!hasMore.value) fullLoaded.value = true
  } catch (e: any) {
    ElMessage.error('加载更多数据失败: ' + (e?.message || '未知错误'))
  } finally {
    loadingMore.value = false
  }
}

// 翻页时检查是否需要加载下一批
watch(pageNum, async (newPage) => {
  if (!result.value) return
  const neededRows = newPage * pageSize.value
  if (neededRows > buffer.value.length && hasMore.value && !fullLoaded.value) {
    await loadNextBatch()
  }
})

// 图表模式全量查询
async function loadFullDataForChart() {
  if (fullLoaded.value) return
  try {
    await ElMessageBox.confirm(
      '图表模式需要加载全量数据，可能耗时较长，是否继续？',
      '全量加载确认',
      { confirmButtonText: '确定', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    viewMode.value = 'table'
    return
  }
  loading.value = true
  try {
    const resp: any = await reportApi.execute(
      reportId,
      coerceParams(paramValues, report.value?.params),
      0,
      10000,
      filters.value.length ? filters.value : undefined,
      filterLogic.value
    )
    result.value = resp.data
    buffer.value = resp.data.rows || []
    setStylesFromResponse(resp.data)
    hasMore.value = false
    fullLoaded.value = true
    ElMessage.success('全量数据加载完成')
  } catch (e: any) {
    ElMessage.error('全量加载失败: ' + (e?.message || '未知错误'))
  } finally {
    loading.value = false
  }
}

// 切换到图表模式时触发全量加载
watch(viewMode, (newMode) => {
  if (newMode === 'chart' && hasMore.value && !fullLoaded.value) {
    loadFullDataForChart()
  }
})

function resetParams() {
  if (!report.value) return
  for (const p of report.value.params || []) {
    paramValues[p.paramName] = p.defaultValue || (p.paramType === 'daterange' ? [] : '')
  }
  // 重置后提示必填项
  const required = (report.value.params || [])
    .filter(p => p.isRequired)
    .map(p => p.paramLabel || p.paramName)
  if (required.length > 0) {
    ElMessage.info(`请填写必填项: ${required.join('、')}`)
  }
}

async function submitExport(format: string) {
  if (formRef.value) {
    try {
      await formRef.value.validate()
    } catch {
      ElMessage.warning('请检查表单中的必填项')
      return
    }
  }
  const params = coerceParams(paramValues, report.value?.params)
  const body: any = { format, params }
  const visibleFlat = headerFlat.value.filter(n => n.isVisible !== false)
  if (visibleFlat.length > 0) {
    body.headerConfig = JSON.stringify({ nodes: visibleFlat.map(n => ({
      columnName: n.columnName, label: n.label, parentLabel: parentLabelOf(n.key)
    })) })
  }
  try {
    const resp: any = await exportTaskApi.submitBody(reportId, body)
    const taskId = resp.data
    ElMessage.success(`导出任务已创建 (ID: ${taskId})，正在等待完成...`)
    router.push({ name: 'export-tasks', query: { taskId } })
  } catch { /* 拦截器已弹错 */ }
}

/** 同步导出（含自定义表头配置）— 走 GET /api/reports/{id}/export */
async function quickExport(format: string) {
  if (formRef.value) {
    try {
      await formRef.value.validate()
    } catch {
      ElMessage.warning('请检查表单中的必填项')
      return
    }
  }
  const params = coerceParams(paramValues, report.value?.params)
  const qs = new URLSearchParams()
  qs.set('format', format)
  const visibleFlat = headerFlat.value.filter(n => n.isVisible !== false)
  if (visibleFlat.length > 0) {
    qs.set('headerConfig', JSON.stringify({ nodes: visibleFlat.map(n => ({
      columnName: n.columnName, label: n.label, parentLabel: parentLabelOf(n.key)
    })) }))
  }
  for (const [k, v] of Object.entries(params)) {
    if (v == null) continue
    if (Array.isArray(v)) v.forEach(it => qs.append(k, String(it)))
    else qs.set(k, String(v))
  }
  const url = `/api/v1/reports/${reportId}/export?${qs.toString()}`
  try {
    // fetch 拿 blob 并触发下载（window.open 无法带 Authorization header）
    const token = (auth as any).token || localStorage.getItem('token') || ''
    const resp = await fetch(url, { headers: { Authorization: `Bearer ${token}` } })
    if (!resp.ok) {
      const txt = await resp.text()
      ElMessage.error(`导出失败 (${resp.status}): ${txt.slice(0, 200)}`)
      return
    }
    const blob = await resp.blob()
    const ext = format === 'pdf' ? 'pdf' : 'xlsx'
    const cd = resp.headers.get('Content-Disposition') || ''
    const m = /filename\*=utf-8''([^;]+)/i.exec(cd) || /filename="?([^"]+)"?/i.exec(cd)
    const fileName = m ? decodeURIComponent(m[1]).replace(/\.[^.]+$/, '') : `${report.value?.name || 'report'}_${reportId}`
    const a = document.createElement('a')
    a.href = URL.createObjectURL(blob)
    a.download = `${fileName}.${ext}`
    document.body.appendChild(a)
    a.click()
    document.body.removeChild(a)
    URL.revokeObjectURL(a.href)
  } catch (e: any) {
    ElMessage.error('导出失败: ' + (e?.message || e))
  }
}

/** 根据 parentKey 找到父级节点的 label（后端按 parentLabel 关联） */
function parentLabelOf(key: string): string | undefined {
  const n = (headerFlat.value || []).find(x => x.key === key)
  if (!n || !n.parentKey) return undefined
  const p = (headerFlat.value || []).find(x => x.key === n.parentKey)
  return p?.label
}

/** 保存表头配置到数据库 */
async function saveConfigToDb() {
  if (headerFlat.value.length === 0) {
    ElMessage.warning('没有可保存的表头配置')
    return
  }
  try {
    const success = await saveHeaderConfigToDb(reportId, headerFlat.value)
    if (success) {
      ElMessage.success('表头配置已保存到数据库，其他人也可使用此配置')
    } else {
      ElMessage.warning('保存失败，配置已保存到本地浏览器')
    }
  } catch {
    ElMessage.error('保存失败')
  }
}

function goBack() {
  if (window.history.length > 1 && document.referrer && document.referrer.includes(location.origin)) {
    router.back()
  } else {
    router.push({ name: 'reports' })
  }
}

function goExecuteSub(subReportId: number) {
  router.push({ name: 'report-execute', params: { id: subReportId } })
}

watch(() => route.params.id, () => { location.reload() })

// 从 URL 查询参数预填报表参数（支持下钻场景）
function applyQueryParamsToParams() {
  if (!report.value?.params) return
  const queryParams = route.query
  if (!queryParams) return
  const paramSet = new Set((report.value.params || []).map(p => p.paramName))
  for (const [key, value] of Object.entries(queryParams)) {
    if (!paramSet.has(key) || !value) continue
    const raw = Array.isArray(value) ? String(value[0] || '') : String(value)
    if (!raw) continue
    // 尝试解析为 JSON（支持数字/数组等类型）
    try {
      paramValues[key] = JSON.parse(raw)
    } catch {
      paramValues[key] = raw
    }
  }
}
watch(() => route.params.id, () => { location.reload() })

onMounted(loadReport)
</script>

<style scoped>
.title-row { display: flex; justify-content: space-between; align-items: center; }
.star-btn { cursor: pointer; font-size: 20px; color: #c0c4cc; transition: color 0.2s; }
.star-btn:hover { color: #f7ba2a; }
.star-btn.active { color: #f7ba2a; }
.result-info {
  color: #606266;
  font-size: 13px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}
.view-switcher {
  display: flex;
  align-items: center;
  gap: 8px;
}
.chart-area { padding: 8px 0; }
.chart-empty-tip { padding: 24px 0; }
.chart-sub-mode { margin-bottom: 12px; }
.dashboard-grid { margin-top: 8px; }
.chart-card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 0;
}
.chart-card-title {
  font-size: 14px;
  font-weight: 600;
  color: #303133;
}
.chart-card-actions {
  display: flex;
  gap: 4px;
}
.sql-box { background: #f5f7fa; padding: 12px; border-radius: 4px; font-size: 12px; overflow-x: auto; }

.sql-error-box {
  background: #fef0f0;
  padding: 12px;
  border-radius: 4px;
  font-size: 12px;
  overflow-x: auto;
  white-space: pre-wrap;
  word-break: break-all;
  border: 1px solid #fde2e2;
  color: #606266;
}

.error-card { border: 1px solid #f56c6c; }

/* 任务 add-custom-result-filter: 筛选徽章区样式 */
.active-filters-bar {
  display: flex; align-items: center; flex-wrap: wrap; gap: 4px;
  padding: 8px 0 12px;
  border-bottom: 1px dashed #e4e7ed;
  margin-bottom: 8px;
}

.tree-node-display {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
}

.tree-node-display > span:first-child {
  min-width: 80px;
}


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
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  z-index: 1;
}
</style>
