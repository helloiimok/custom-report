<!--
  Copyright (C) 2026 CustomReport Authors
  SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
-->
<template>
  <div class="page">
    <div class="toolbar">
      <el-input v-model="keyword" placeholder="搜索名称" style="width:200px" clearable @keyup.enter="reload" />
      <el-select v-model="categoryId" placeholder="全部分类" clearable style="width:180px" @change="reload">
        <el-option v-for="c in flatCategories" :key="c.id" :label="c.name" :value="c.id" />
      </el-select>
      <el-button @click="reload">搜索</el-button>
      <el-button type="primary" @click="openCreate">+ 新增报表</el-button>
      <el-button @click="showImportDialog = true">⬆ 导入</el-button>
      <el-tooltip :content="treeMode ? '切换到扁平视图' : '切换到树形视图（合订报表可展开）'" placement="top">
        <el-button :type="treeMode ? 'success' : 'default'" @click="toggleTreeMode">
          {{ treeMode ? '🌳 树形' : '📋 扁平' }}
        </el-button>
      </el-tooltip>
    </div>

    <el-table :data="treeMode ? treeData : list" v-loading="loading" border stripe
      row-key="id"
      :tree-props="{ children: 'children', hasChildren: 'hasChildren' }"
      default-expand-all>
      <el-table-column prop="id" label="ID" width="60" />
      <el-table-column prop="name" label="名称" min-width="180">
        <template #default="{ row }">
          <el-icon v-if="row.isComposite" style="margin-right:4px;color:#e6a23c"><Folder /></el-icon>
          <el-icon v-else-if="row.isSubReport" style="margin-right:4px;color:#909399"><Document /></el-icon>
          <span>{{ row.name }}</span>
        </template>
      </el-table-column>
      <el-table-column prop="code" label="编码" width="160" />
      <el-table-column prop="datasourceId" label="数据源 ID" width="100" />
      <el-table-column label="合订" width="70">
        <template #default="{ row }">
          <el-tag v-if="row.isComposite" type="warning" size="small">是</el-tag>
          <el-tag v-else-if="row.isSubReport" type="info" size="small" effect="plain">子报表</el-tag>
          <el-tag v-else type="info" size="small">否</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="status" label="状态" width="80">
        <template #default="{ row }">
          <el-tag :type="row.status === 1 ? 'success' : row.status === 2 ? 'danger' : row.status === 3 ? 'warning' : 'info'">
            {{ row.status === 1 ? '已发布' : row.status === 2 ? '已归档' : row.status === 3 ? '待审批' : '草稿' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="740" fixed="right">
        <template #default="{ row }">
          <el-button size="small" type="primary" @click="goExecute(row as Report)">[执行]</el-button>
          <template v-if="!row.isSubReport">
            <el-button size="small" @click="openEdit(row as Report)">编辑</el-button>
            <el-button
              v-if="UI_FEATURE_FLAGS.legacyExcelTemplate"
              size="small"
              @click="openExcelTemplate(row as Report)"
            >Excel 模板</el-button>
            <el-button
              v-if="UI_FEATURE_FLAGS.legacyExcelDesigner"
              size="small"
              @click="openDesigner(row as Report)"
            >Excel 设计器</el-button>
            <el-button size="small" @click="exportOne(row as Report)">导出</el-button>
	            <el-button v-if="row.status === 0" size="small" type="success" @click="publishOne(row as Report)">发布</el-button>
	            <el-button v-if="row.status === 0" size="small" type="warning" @click="submitForApproval(row as Report)">提交审批</el-button>
	            <el-button v-if="row.status === 1" size="small" type="warning" @click="publishOne(row as Report)">归档</el-button>
	            <el-button v-if="row.status === 3 && canApprove" size="small" type="success" @click="approveReport(row as Report)">审批通过</el-button>
	            <el-button v-if="row.status === 3 && canApprove" size="small" type="danger" @click="rejectReport(row as Report)">拒绝</el-button>
	            <el-button size="small" type="info" @click="openVersionHistory(row as Report)">版本</el-button>
	            <el-button size="small" @click="openPublishLog(row as Report)">发布历史</el-button>
	            <el-button size="small" type="danger" @click="removeOne(row as Report)">删除</el-button>
          </template>
          <span v-else style="color:#909399; font-size:12px">子报表，请在顶层行管理</span>
        </template>
      </el-table-column>
    </el-table>

    <el-pagination
      v-if="!treeMode"
      v-model:current-page="pageNum" v-model:page-size="pageSize" :total="total"
      :page-sizes="[10, 20, 50]" layout="total, sizes, prev, pager, next"
      style="margin-top:12px; justify-content:flex-end"
      @current-change="reload" @size-change="reload" />

    <!-- 版本历史 -->
    <VersionDialog v-model="versionHistoryVisible" :report-id="versionHistoryReportId" @rolled-back="onVersionRollback" />

    <!-- 发布历史 -->
    <el-dialog v-model="publishLogVisible" title="发布历史" width="760px">
      <el-table :data="publishLogs" size="small" border v-loading="publishLogLoading">
        <el-table-column prop="action" label="动作" width="90" />
        <el-table-column label="状态变更" width="180">
          <template #default="{ row }">
            <el-tag size="small" type="info">{{ row.fromStatusLabel }}</el-tag>
            <span style="margin:0 4px">→</span>
            <el-tag size="small" :type="row.toStatus === 1 ? 'success' : 'danger'">{{ row.toStatusLabel }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="createdByName" label="操作人" width="100" />
        <el-table-column prop="createdAt" label="时间" width="160" />
        <el-table-column prop="remark" label="备注" show-overflow-tooltip />
        <el-table-column label="操作" width="80" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="rollbackPublish(row)">回滚</el-button>
          </template>
        </el-table-column>
      </el-table>
      <template #footer>
        <el-button @click="publishLogVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <!-- 导入弹窗 -->
    <el-dialog v-model="showImportDialog" title="导入发布包" width="680px" top="12vh">
      <el-upload
        ref="importUploadRef"
        accept=".json"
        :auto-upload="false"
        :show-file-list="true"
        :limit="1"
        :on-change="onImportFileChange">
        <template #trigger>
          <el-button type="primary">选择 JSON 文件</el-button>
        </template>
      </el-upload>
      <div v-if="importPreview" style="margin-top:12px;padding:12px;background:#f5f7fa;border-radius:6px;font-size:13px">
        <div style="display:flex;gap:8px;flex-wrap:wrap;margin-bottom:8px">
          <el-tag :type="importPreview.checksumValid ? 'success' : 'danger'" size="small">
            校验和 {{ importPreview.checksumValid ? '有效' : '无效' }}
          </el-tag>
          <el-tag size="small">Schema {{ importPreview.schemaVersion }}</el-tag>
          <el-tag size="small">{{ importPreview.nodeCount }} 个节点</el-tag>
          <el-tag :type="importPreview.importable ? 'success' : 'danger'" size="small">
            {{ importPreview.importable ? '可以导入' : '导入已阻断' }}
          </el-tag>
        </div>
        <p><b>根资源：</b>{{ importPreview.rootType }} / {{ importPreview.rootKey }}</p>
        <div v-if="importPreview.conflicts?.length" style="margin-top:8px">
          <b style="color:#f56c6c">编码冲突</b>
          <p v-for="item in importPreview.conflicts" :key="`${item.entityType}:${item.code}`" style="margin:4px 0">
            {{ item.entityType }} / {{ item.code }}：{{ item.reason }}
          </p>
        </div>
        <div v-if="importPreview.missingDependencies?.length" style="margin-top:8px">
          <b style="color:#e6a23c">缺失依赖</b>
          <p v-for="item in importPreview.missingDependencies" :key="`${item.entityType}:${item.value}:${item.requiredBy}`" style="margin:4px 0">
            {{ item.entityType }} / {{ item.value }}：{{ item.reason }}（{{ item.requiredBy }}）
          </p>
        </div>
        <div v-if="importPreview.idMapping?.length" style="margin-top:8px">
          <b>ID 映射</b>
          <span style="margin-left:6px">{{ importPreview.idMapping.length }} 项将创建新 ID</span>
        </div>
      </div>
      <template #footer>
        <el-button @click="resetImport">取消</el-button>
        <el-button type="primary" :loading="importing" :disabled="!importData || !importPreview?.importable" @click="doImport">确认导入</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="dlgVisible" :title="form.id ? '编辑报表' : '新增报表'" width="900px" top="5vh">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="100px">
        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="名称" prop="name">
              <el-input v-model="form.name" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="编码">
              <el-input v-model="form.code" placeholder="可选，英文唯一标识" />
            </el-form-item>
          </el-col>
        </el-row>

        <!-- 数据源或数据集模式选择 -->
        <el-form-item label="数据来源" v-if="!form.isComposite">
          <el-radio-group v-model="form.sourceMode">
            <el-radio value="sql">SQL 模式</el-radio>
            <el-radio value="dataset">数据集模式</el-radio>
          </el-radio-group>
          <span style="margin-left:8px; color:#909399; font-size:12px">数据集模式使用预定义 SQL 和公共指标</span>
        </el-form-item>

        <!-- 数据集模式 -->
        <template v-if="!form.isComposite && form.sourceMode === 'dataset'">
          <el-form-item label="选择数据集" prop="datasetId">
            <el-select v-model="form.datasetId" filterable style="width:100%" @change="onDatasetChange" placeholder="搜索并选择数据集">
              <el-option v-for="ds in datasetList" :key="ds.id" :label="`${ds.name} (${ds.code})`" :value="ds.id!" />
            </el-select>
          </el-form-item>
          <el-form-item v-if="form.datasetId && datasetDetail" label="数据集字段">
            <div style="width:100%">
              <el-table :data="datasetDetail.fields || []" border size="small" max-height="200">
                <el-table-column prop="fieldName" label="字段名" width="160" />
                <el-table-column prop="fieldLabel" label="中文名" width="160" />
                <el-table-column prop="fieldType" label="类型" width="80" />
                <el-table-column label="维度/度量" width="100">
                  <template #default="{ row }">
                    <el-tag v-if="row.isDimension" size="small" type="info">维度</el-tag>
                    <el-tag v-if="row.isMeasure" size="small" type="warning" style="margin-left:4px">度量</el-tag>
                  </template>
                </el-table-column>
                <el-table-column prop="maskRule" label="脱敏" width="70" />
                <el-table-column label="可筛选" width="70">
                  <template #default="{ row }">
                    <el-tag v-if="row.isFilterable" size="small" type="success">是</el-tag>
                    <el-tag v-else size="small" type="info">否</el-tag>
                  </template>
                </el-table-column>
              </el-table>
              <div v-if="!datasetDetail.fields?.length" style="color:#909399; font-size:12px; padding:8px">
                暂无字段定义，可使用"自动发现"按钮从 SQL 中推断
                <el-button size="small" type="primary" link @click="discoverDatasetFields">自动发现</el-button>
              </div>
            </div>
          </el-form-item>
          <el-form-item v-if="datasetMetrics.length > 0" label="选择指标">
            <div style="width:100%">
              <el-checkbox-group v-model="form.metricIds">
                <el-checkbox v-for="m in datasetMetrics" :key="m.id" :value="m.id" style="margin-bottom:6px">
                  <span>{{ m.name }} ({{ m.code }})</span>
                  <span style="color:#909399; font-size:12px; margin-left:8px">
                    {{ m.aggregation !== 'none' ? m.aggregation + '(' + m.expression + ')' : m.expression }}
                  </span>
                </el-checkbox>
              </el-checkbox-group>
              <div style="color:#909399; font-size:12px; margin-top:4px">
                选中指标后，报表执行时将按指标聚合计算。不选则返回原始数据。
              </div>
            </div>
          </el-form-item>
          <el-form-item label="SQL 预览">
            <el-input :model-value="datasetDetail?.sqlTemplate" type="textarea" :rows="4" readonly />
            <div style="color:#909399; font-size:12px; margin-top:4px">
              数据集已定义 SQL，创建报表后不可编辑
            </div>
          </el-form-item>
        </template>

        <!-- SQL 模式 -->
        <template v-if="!form.isComposite && form.sourceMode === 'sql'">
          <el-row :gutter="12">
            <el-col :span="12">
              <el-form-item label="数据源" prop="datasourceId">
                <el-select v-model="form.datasourceId" style="width:100%" @change="onDsChange">
                  <el-option v-for="d in datasources" :key="d.id" :label="`${d.name} (${d.dbType})`" :value="d.id!" />
                </el-select>
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item label="分类">
                <el-cascader v-model="form.categoryId" :options="(catOptions as any)"
                  :props="cascaderProps"
                  placeholder="未分类" clearable style="width:100%" />
              </el-form-item>
            </el-col>
          </el-row>
          <el-form-item label="SQL 模板" prop="sqlTemplate">
            <div style="display:flex; gap:8px; margin-bottom:8px">
              <el-button size="small" type="primary" @click="openSqlBuilder">可视化构造</el-button>
              <span style="color:#909399; font-size:12px; line-height:28px">或手动编辑 SQL</span>
            </div>
            <el-alert type="info" :closable="false" style="margin-bottom:8px">
              <template #title>
                引用数据集为虚拟表：<code>{ds:数据集编码}</code> 必须带别名，可与其它表 JOIN；参数仍用 <code>#{name}</code>
                <el-button size="small" link type="primary" style="margin-left:8px" @click="copyDsExample">复制参考示例</el-button>
              </template>
              <pre style="white-space:pre-wrap; font-size:12px; margin:4px 0 0; background:transparent; border:none; padding:0; color:#606266">{{ dsExample }}</pre>
            </el-alert>
            <el-input v-model="form.sqlTemplate" type="textarea" :rows="8"
              placeholder="SELECT ... FROM ... WHERE col = #{paramName}" />
            <div style="color:#909399; font-size:12px; margin-top:4px">
              参数用 <code>#{name}</code> 包裹，前端会自动渲染成表单
            </div>
          </el-form-item>
          <el-form-item label="参数声明">
            <el-button size="small" @click="addParam">+ 添加参数</el-button>
            <el-table :data="form.params" border size="small" style="margin-top:8px" empty-text="暂无参数">
              <el-table-column label="参数名" width="140">
                <template #default="{ row }"><el-input v-model="row.paramName" size="small" /></template>
              </el-table-column>
              <el-table-column label="显示名" width="140">
                <template #default="{ row }"><el-input v-model="row.paramLabel" size="small" /></template>
              </el-table-column>
              <el-table-column label="类型" width="120">
                <template #default="{ row }">
                  <el-select v-model="row.paramType" size="small">
                    <el-option label="字符串" value="string" />
                    <el-option label="数字" value="number" />
                    <el-option label="日期" value="date" />
                    <el-option label="日期范围" value="daterange" />
                    <el-option label="下拉" value="select" />
                  </el-select>
                </template>
              </el-table-column>
              <el-table-column label="必填" width="70">
                <template #default="{ row }">
                  <el-switch v-model="row.isRequired" />
                </template>
              </el-table-column>
              <el-table-column label="关联字典" width="260">
                <template #default="{ row }">
                  <el-select v-if="row.paramType === 'select'" v-model="row.dictCode" placeholder="选动态字典" filterable clearable size="small" style="width:100%" @change="onParamDictChange(row)">
                    <el-option v-for="d in dictList" :key="d.code" :label="d.code + ' (' + d.name + ')'" :value="d.code" />
                  </el-select>
                  <span v-else style="color:#909399">-</span>
                </template>
              </el-table-column>
              <el-table-column label="允许外部预填" width="110" align="center">
                <template #default="{ row }">
                  <el-switch v-model="row.allowUrlPreset" :active-value="true" :inactive-value="false" />
                </template>
              </el-table-column>
              <el-table-column label="外部锁定" width="100" align="center">
                <template #default="{ row }">
                  <el-switch v-model="row.urlLocked" :active-value="true" :inactive-value="false" :disabled="!row.allowUrlPreset" />
                </template>
              </el-table-column>
              <el-table-column label="默认值">
                <template #default="{ row }">
                  <!-- 关联字典(非级联): 用字典控件选择默认值, 取值语义仍为字典 value -->
                  <DictFilterControl
                    v-if="row.paramType === 'select' && isDictMetaReady(row.dictCode) && !isCascaderDict(row.dictCode)"
                    v-model="row.defaultValue"
                    :dict-code="row.dictCode"
                    placeholder="选择默认值"
                  />
                  <!-- 级联字典: 取值为路径数组, 本轮不支持选择, 保持手工填写 (design.md D2) -->
                  <el-tooltip
                    v-else-if="row.paramType === 'select' && isDictMetaReady(row.dictCode) && isCascaderDict(row.dictCode)"
                    content="级联字典的默认值为路径数组, 暂不支持选择, 请手工填写"
                    placement="top"
                  >
                    <el-input v-model="row.defaultValue" size="small" placeholder="级联字典请手工填写" />
                  </el-tooltip>
                  <!-- 未关联字典但有手写选项: 从手写选项中选择 -->
                  <el-select
                    v-else-if="row.paramType === 'select' && !row.dictCode && manualOptionsOf(row).length > 0"
                    v-model="row.defaultValue"
                    size="small"
                    clearable
                    filterable
                    placeholder="选择默认值"
                    style="width: 100%"
                  >
                    <el-option v-for="o in manualOptionsOf(row)" :key="String(o.value)" :label="o.label" :value="o.value" />
                  </el-select>
                  <el-input v-else v-model="row.defaultValue" size="small" />
                </template>
              </el-table-column>
              <el-table-column label="操作" width="70">
                <template #default="{ $index }">
                  <el-button size="small" link type="danger" @click="form.params?.splice($index, 1)">删除</el-button>
                </template>
              </el-table-column>
            </el-table>
          </el-form-item>
          <el-form-item label="字段脱敏">
            <div style="margin-bottom: 8px; display: flex; gap: 8px; align-items: center;">
              <el-button size="small" @click="addMask">+ 添加脱敏规则</el-button>
              <span style="color:#909399; font-size:12px">SQL 列名: {{ sqlColumnsHint || '(请先填写 SQL)' }}</span>
            </div>
            <el-table :data="form.masks" border size="small" empty-text="暂无脱敏规则">
              <el-table-column label="列名" width="200">
                <template #default="{ row }">
                  <el-select v-model="row.columnName" filterable allow-create size="small" style="width:100%">
                    <el-option v-for="c in sqlColumns" :key="c" :label="c" :value="c" />
                  </el-select>
                </template>
              </el-table-column>
              <el-table-column label="脱敏类型" width="220">
                <template #default="{ row }">
                  <el-select v-model="row.maskType" size="small" style="width:100%">
                    <el-option v-for="o in maskTypeOptions" :key="o.value" :label="o.label" :value="o.value" />
                  </el-select>
                </template>
              </el-table-column>
              <el-table-column label="自定义规则" width="140">
                <template #default="{ row }">
                  <el-input v-model="row.maskRule" size="small" :disabled="row.maskType !== 'CUSTOM'" placeholder="3,4" />
                </template>
              </el-table-column>
              <el-table-column label="操作" width="70">
                <template #default="{ $index }">
                  <el-button size="small" type="danger" link @click="(form.masks || []).splice($index, 1)">删除</el-button>
                </template>
              </el-table-column>
            </el-table>
          </el-form-item>
          <el-form-item label="列转换">
            <div style="margin-bottom: 8px; display: flex; gap: 8px; align-items: center;">
              <el-button size="small" @click="addColumnDict">+ 添加列转换</el-button>
              <span style="color:#909399; font-size:12px">将结果列的值映射为字典文本或格式化日期</span>
            </div>
            <el-table :data="form.columnDicts" border size="small" empty-text="暂无列转换配置">
              <el-table-column label="列名" width="200">
                <template #default="{ row }">
                  <el-select v-model="row.columnName" filterable allow-create size="small" style="width:100%">
                    <el-option v-for="c in sqlColumns" :key="c" :label="c" :value="c" />
                  </el-select>
                </template>
              </el-table-column>
              <el-table-column label="关联字典" width="260">
                <template #default="{ row }">
                  <el-select v-model="row.dictCode" placeholder="选字典(不选则不用)" filterable clearable size="small" style="width:100%">
                    <el-option v-for="d in dictList" :key="d.code" :label="d.code + ' (' + d.name + ')'" :value="d.code" />
                  </el-select>
                </template>
              </el-table-column>
              <el-table-column label="日期格式" width="140">
                <template #default="{ row }">
                  <el-input v-model="row.dateFormat" size="small" placeholder="例如 yyyy-MM-dd" />
                </template>
              </el-table-column>
              <el-table-column label="操作" width="70">
                <template #default="{ $index }">
                  <el-button size="small" type="danger" link @click="(form.columnDicts || []).splice($index, 1)">删除</el-button>
                </template>
              </el-table-column>
            </el-table>
          </el-form-item>
        </template>

        <!-- 合订报表模式 -->
        <template v-if="form.isComposite">
          <el-form-item label="分类">
            <el-cascader v-model="form.categoryId" :options="(catOptions as any)"
              :props="cascaderProps"
              placeholder="未分类" clearable style="width:100%" />
          </el-form-item>
          <el-form-item label="子报表" prop="subReportIds">
            <el-select v-model="form.subReportIds" multiple filterable collapse-tags collapse-tags-tooltip
              placeholder="选择子报表（搜索名称/编码，可多选保持顺序）" style="width:100%">
              <el-option v-for="r in availableSubReports" :key="r.id" :label="r.label" :value="r.id!" />
            </el-select>
            <div style="color:#909399; font-size:12px; margin-top:4px">已选顺序即为展示顺序。子报表不能为合订报表，不能为自身。</div>
          </el-form-item>
        </template>

        <!-- 数据集模式：分类 -->
        <el-form-item v-if="!form.isComposite && form.sourceMode === 'dataset'" label="分类">
          <el-cascader v-model="form.categoryId" :options="(catOptions as any)"
            :props="cascaderProps"
            placeholder="未分类" clearable style="width:100%" />
        </el-form-item>

        <el-form-item label="描述">
          <el-input v-model="form.description" type="textarea" :rows="2" />
        </el-form-item>

        <el-form-item v-if="!form.isComposite" label="表头显示">
          <div style="margin-bottom: 8px; display: flex; gap: 8px; align-items: center;">
            <el-button size="small" @click="initHeaderFromSql">{{ form.sourceMode === 'dataset' ? '从数据集字段初始化' : '从 SQL 列名初始化' }}</el-button>
            <el-button size="small" @click="addHeaderGroup">+ 添加分组</el-button>
            <el-button size="small" type="danger" link @click="form.headerConfig = []">清空（恢复默认）</el-button>
            <span style="color:#909399; font-size:12px">配置只改前端展示与导出表头，SQL 结果不变；删除某行 = 隐藏该列</span>
          </div>
          <el-table :data="headerConfigRows" border size="small" :empty-text="`暂无表头配置（点击「${form.sourceMode === 'dataset' ? '从数据集字段初始化' : '从 SQL 列名初始化'}」开始）`" row-key="key">
            <el-table-column label="类型" width="80">
              <template #default="{ row }">
                <el-tag v-if="row.columnName" type="info" size="small">列</el-tag>
                <el-tag v-else type="warning" size="small">分组</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="数据列名" width="180">
              <template #default="{ row }">
                <el-select v-if="row.columnName" v-model="row.columnName" filterable allow-create size="small" style="width:100%" :disabled="!!row.committed">
                  <el-option v-for="c in sqlColumns" :key="c" :label="c" :value="c" />
                </el-select>
                <span v-else style="color:#909399">（分组节点）</span>
              </template>
            </el-table-column>
            <el-table-column label="显示标签" min-width="160">
              <template #default="{ row }">
                <el-input v-model="row.label" size="small" placeholder="显示在表头的文字" />
              </template>
            </el-table-column>
            <el-table-column label="所属分组" width="180">
              <template #default="{ row }">
                <el-select v-model="row.parentKey" clearable size="small" style="width:100%" placeholder="顶级（无父分组）">
                  <el-option v-for="g in groupOptions(row.key)" :key="g.key" :label="g.label" :value="g.key" />
                </el-select>
              </template>
            </el-table-column>
            <el-table-column label="层级" width="80">
              <template #default="{ row }">
                <el-tag size="small">{{ row.level }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="显示" width="70" align="center">
              <template #default="{ row }">
                <el-switch v-model="row.isVisible" :active-value="true" :inactive-value="false" />
              </template>
            </el-table-column>
            <el-table-column label="操作" width="70">
              <template #default="{ $index }">
                <el-button size="small" type="danger" link @click="form.headerConfig.splice($index, 1)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-form-item>
        <el-form-item label="状态">
          <el-switch v-model="form.status" :active-value="1" :inactive-value="0" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dlgVisible = false">取消</el-button>
        <el-button type="primary" @click="submit">保存</el-button>
      </template>
    </el-dialog>

    <!-- Excel 模板管理 -->
    <ExcelTemplateDialog v-model="excelTemplateDlgVisible" :report="excelTemplateReport" />
<DesignerDialog v-model="designerDlgVisible" :report="designerReport" />
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, computed, onMounted, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Folder, Document } from '@element-plus/icons-vue'
import { reportApi, type Report, type ReportParam, type SubReportRef } from '@/api/report'
import { useReportBuilderStore } from '@/stores/reportBuilder'
import { datasourceApi, type Datasource } from '@/api/datasource'
import { categoryApi, type CategoryNode } from '@/api/category'
import { maskApi, type ColumnMaskItem } from '@/api/mask'
import { datasetApi, metricApi, type Dataset as DatasetType, type Metric } from '@/api/dataset'
import { getHeaderConfig, saveHeaderConfigToLocal, nextHeaderKey, type HeaderNode } from '@/utils/headerConfig'
import {
  parseManualOptions,
  isDictMetaReady as isDictMetaReadyOf,
  isCascaderDictMeta
} from '@/utils/reportParamDefault'
import { headerConfigApi, type ReportHeaderConfigItem } from '@/api/headerConfig'
import VersionDialog from '@/views/VersionDialog.vue'
import ExcelTemplateDialog from '@/components/ExcelTemplateDialog.vue'
import DesignerDialog from '@/components/DesignerDialog.vue'
import DictFilterControl from '@/components/DictFilterControl.vue'
import { dynamicDictApi } from '@/api/dynamicDict'
import { publishApi } from '@/api/publish'
import { useAuthStore } from '@/stores/auth'
import { UI_FEATURE_FLAGS } from '@/config/project'

const router = useRouter()
const builder = useReportBuilderStore()

function goExecute(row: Report) {
  router.push(`/reports/execute/${row.id}`)
}

const datasetList = ref<DatasetType[]>([])
const datasetDetail = ref<DatasetType | null>(null)
const datasetMetrics = ref<Metric[]>([])

async function loadDatasetList() {
  try {
    const resp: any = await datasetApi.page({ pageNum: 1, pageSize: 200 })
    datasetList.value = resp.data.records || []
  } catch { datasetList.value = [] }
}

async function onDatasetChange(dsId: number) {
  // 清除之前的指标选择
  form.metricIds = []
  datasetMetrics.value = []
  datasetDetail.value = null
  if (!dsId) return
  try {
    const resp: any = await datasetApi.get(dsId)
    datasetDetail.value = resp.data
    // 加载该数据集的指标
    const metricResp: any = await metricApi.page({ pageNum: 1, pageSize: 200, datasetId: dsId })
    datasetMetrics.value = metricResp.data.records || []
  } catch { /* ignore */ }
}

async function discoverDatasetFields() {
  if (!form.datasetId) return
  try {
    const resp: any = await datasetApi.discoverFields(form.datasetId)
    const fields = resp.data || []
    if (datasetDetail.value) {
      datasetDetail.value.fields = fields
    }
    ElMessage.success(`自动发现 ${fields.length} 个字段`)
  } catch (e: any) {
    ElMessage.error(e?.message || '自动发现失败')
  }
}

const keyword = ref('')
const categoryId = ref<number | null>(null)
const list = ref<Report[]>([])
const total = ref(0)
const pageNum = ref(1)
const pageSize = ref(20)
const loading = ref(false)
const treeMode = ref(false)

const treeData = computed(() => {
  if (!treeMode.value) return list.value
  const childIds = new Set<number>()
  list.value.forEach((r: any) => {
    if (r.isComposite && r.subReports) {
      r.subReports.forEach((s: SubReportRef) => childIds.add(s.subReportId))
    }
  })
  return list.value
    .filter((r: any) => !childIds.has(r.id))
    .map((r: any) => {
      if (r.isComposite && r.subReports && r.subReports.length > 0) {
        return {
          ...r,
          children: r.subReports.map((s: SubReportRef) => ({
            id: s.subReportId,
            name: s.subReportName,
            code: s.subReportCode,
            isSubReport: true,
            status: r.status,
            datasourceId: r.datasourceId
          }))
        }
      }
      return r
    })
})

async function toggleTreeMode() {
  treeMode.value = !treeMode.value
  if (treeMode.value) {
    const oldPageSize = pageSize.value
    pageSize.value = 1000
    await reload()
    pageSize.value = oldPageSize
  }
}

const datasources = ref<Datasource[]>([])
const catTree = ref<CategoryNode[]>([])
const dictList = ref<{ code: string; name: string }[]>([])
const allSubReports = ref<Report[]>([])

const cascaderProps = { checkStrictly: true, value: 'id', label: 'name', emitPath: false } as any
const flatCategories = computed(() => {
  const out: { id: number; name: string }[] = []
  function walk(nodes: CategoryNode[], prefix: string) {
    for (const n of nodes) {
      out.push({ id: n.id, name: prefix + n.name })
      if (n.children?.length) walk(n.children, prefix + n.name + ' / ')
    }
  }
  walk(catTree.value, '')
  return out
})

const catOptions = computed(() => catTree.value)

const availableSubReports = computed(() => {
  return allSubReports.value
    .filter(r => !r.isComposite && (!form.id || r.id !== form.id))
    .sort((a, b) => (a.id || 0) - (b.id || 0))
    .map(function(r) { var _a, _b; return ({ ...r, label: (r.name + " (") + (((_b = r.code) !== null && _b !== void 0) ? _b : "") + ")" }); })
})

const dlgVisible = ref(false)
const auth = useAuthStore()
const canApprove = computed(() =>
  (auth.roles || []).some(role => role === 'SUPER_ADMIN' || role === 'PUBLISH_APPROVER')
)
const versionHistoryVisible = ref(false)
const versionHistoryReportId = ref(0)
// 发布历史
const publishLogVisible = ref(false)
const publishLogReportId = ref(0)
const publishLogs = ref<any[]>([])
const publishLogLoading = ref(false)
const formRef = ref<FormInstance>()
const excelTemplateDlgVisible = ref(false)
const excelTemplateReport = ref<Report | null>(null)
const designerDlgVisible = ref(false)
const designerReport = ref<Report | null>(null)
const form = reactive<any>({
  name: '', datasourceId: 0, code: '', description: '',
  isComposite: false, sqlTemplate: '', status: 1, params: [], subReportIds: [] as number[],
  masks: [] as ColumnMaskItem[], columnDicts: [] as any[], headerConfig: [] as any[],
  sourceMode: 'sql', datasetId: null, metricIds: [] as number[]
})
/** dictCode -> 字典元数据 (用于判定级联模式); 行级懒加载并缓存 */
const paramDictMeta = ref<Record<string, any>>({})

async function ensureParamDictMeta(dictCode?: string) {
  if (!dictCode || paramDictMeta.value[dictCode] !== undefined) return
  paramDictMeta.value[dictCode] = null // 占位, 避免并发重复请求
  try {
    const resp: any = await dynamicDictApi.getByCode(dictCode)
    paramDictMeta.value[dictCode] = resp?.data || {}
  } catch {
    paramDictMeta.value[dictCode] = {}
  }
}

/** 元数据是否就绪: 未就绪时不渲染字典控件, 避免级联字典先渲染再切回 */
function isDictMetaReady(dictCode?: string): boolean {
  return !!dictCode && isDictMetaReadyOf(paramDictMeta.value[dictCode])
}

/** 级联字典的取值为路径数组 (String 字段存不下), 本轮不支持选择默认值 — 见 design.md D2 */
function isCascaderDict(dictCode?: string): boolean {
  return isCascaderDictMeta(paramDictMeta.value[dictCode || ''])
}

/** 切换关联字典: 清空残留的上一个字典取值 */
function onParamDictChange(row: any) {
  row.defaultValue = ''
  ensureParamDictMeta(row.dictCode)
}

/** 解析参数的手写下拉选项 (manualOptions, 形如 [{"value","label"}]) */
function manualOptionsOf(row: any): { value: any; label: string }[] {
  return parseManualOptions(row?.manualOptions)
}

// 打开/编辑报表时按 dictCode 预取元数据 (新增或更换字典时由 onParamDictChange 触发)
watch(
  () => ((form.params || []) as any[]).map((p: any) => p?.dictCode || '').join('|'),
  () => {
    for (const p of (form.params || []) as any[]) {
      if (p?.dictCode) ensureParamDictMeta(p.dictCode)
    }
  },
  { immediate: true }
)

const rules: FormRules = {
  name: [{ required: true, message: '请输入名称' }],
  datasourceId: [{ required: false, message: '请选择数据源（非合订必填）' }],
  sqlTemplate: [{ required: true, message: '请输入 SQL 模板' }],
  datasetId: [{ required: false, message: '数据集模式请选择数据集' }]
}

async function reload() {
  loading.value = true
  try {
    const resp: any = await reportApi.page({
      pageNum: pageNum.value, pageSize: pageSize.value,
      keyword: keyword.value || undefined,
      categoryId: categoryId.value || undefined
    })
    list.value = resp.data.records
    total.value = resp.data.total
  } finally { loading.value = false }
}

async function loadRefs() {
  const [ds, ct, dict]: any[] = await Promise.all([
    datasourceApi.listAll(),
    categoryApi.tree(),
    dynamicDictApi.page(1, 200).catch(() => ({ data: { records: [] } }))
  ])
  datasources.value = ds.data
  catTree.value = ct.data
  dictList.value = (dict && dict.data && dict.data.records) || []
}

function onDsChange() { /* 占位，可加载默认参数 */ }

function openSqlBuilder() {
  builder.setDraft({ sql: form.sqlTemplate || '', params: (form.params as any) || [], datasourceId: form.datasourceId || undefined })
  router.push('/sql-builder')
}

async function loadAllSubReports() {
  try {
    const resp: any = await reportApi.page({ pageNum: 1, pageSize: 1000 })
    allSubReports.value = (resp.data.records || []).filter((r: Report) => !r.isComposite)
  } catch {
    allSubReports.value = []
  }
}

function addParam() {
  form.params = form.params || []
  form.params.push({
    paramName: '', paramLabel: '', paramType: 'string',
    isRequired: true, defaultValue: '', dictCode: '', manualOptions: '', allowUrlPreset: true, urlLocked: false
  })
}

function openCreate() {
  Object.assign(form, {
    id: undefined, name: '', datasourceId: 0, code: '', description: '',
    isComposite: false, sqlTemplate: '', status: 1, params: [], subReportIds: [] as number[],
    masks: [] as ColumnMaskItem[], columnDicts: [] as any[], headerConfig: [] as any[],
    sourceMode: 'sql', datasetId: null, metricIds: [] as number[]
  })
  datasetDetail.value = null
  datasetMetrics.value = []
  loadAllSubReports()
  dlgVisible.value = true
}

async function openEdit(row: Report) {
  const resp: any = await reportApi.get(row.id!)
  Object.assign(form, resp.data)
  form.params = resp.data.params || []
  if (resp.data.subReports && resp.data.subReports.length > 0) {
    form.subReportIds = resp.data.subReports.map((s: any) => s.subReportId)
  } else {
    form.subReportIds = []
  }
  // Phase 2c: 数据集模式
  form.sourceMode = resp.data.datasetId ? 'dataset' : 'sql'
  form.metricIds = []
  if (resp.data.metricIds) {
    form.metricIds = String(resp.data.metricIds).split(',').map(Number).filter((n: number) => n > 0)
  }
  await loadAllSubReports()
  if (form.id) await loadMasks(form.id)
  if (form.id) await loadColumnDicts(form.id)
  if (form.id) await loadHeaderConfig(form.id)
  // 加载数据集信息
  if (form.datasetId) {
    await onDatasetChange(form.datasetId)
  }
  dlgVisible.value = true
}

function openExcelTemplate(row: Report) {
  excelTemplateReport.value = row
  excelTemplateDlgVisible.value = true
}

function openDesigner(row: Report) {
  designerReport.value = row
  designerDlgVisible.value = true
}

/** 从数据库加载表头配置 */
async function loadHeaderConfig(reportId: number) {
  try {
    const resp: any = await headerConfigApi.getByReportId(reportId)
    const items: ReportHeaderConfigItem[] = resp.data || []
    if (items.length > 0) {
      // 1. 收集所有唯一的分组名称，构建分组节点
      const groupMap = new Map<string, { key: string; label: string; parentKey?: string }>()
      for (const item of items) {
        if (item.groupName && !groupMap.has(item.groupName)) {
          const parentGroupName = (item.parentGroupName && item.parentGroupName !== item.groupName) 
            ? item.parentGroupName : undefined
          groupMap.set(item.groupName, {
            key: `group_${item.groupName}`,
            label: item.groupName,
            parentKey: parentGroupName ? `group_${parentGroupName}` : undefined
          })
        }
        if (item.parentGroupName && item.parentGroupName !== item.groupName && !groupMap.has(item.parentGroupName)) {
          groupMap.set(item.parentGroupName, {
            key: `group_${item.parentGroupName}`,
            label: item.parentGroupName,
            parentKey: undefined
          })
        }
      }
      const groupNodes: HeaderNode[] = Array.from(groupMap.values()).map(g => ({
        key: g.key, columnName: '', label: g.label, parentKey: g.parentKey, level: 0, isVisible: true
      }))
      // 2. 叶子节点
      const leafNodes: HeaderNode[] = items.map((item) => ({
        key: `h_${reportId}_${item.columnName}`,
        columnName: item.columnName,
        label: item.displayLabel || item.columnName,
        parentKey: item.parentGroupName ? `group_${item.parentGroupName}` : 
                   item.groupName ? `group_${item.groupName}` : undefined,
        level: 0,
        isVisible: item.isVisible !== false
      }))
      form.headerConfig = [...groupNodes, ...leafNodes]
    } else {
      // 降级到 localStorage
      form.headerConfig = getHeaderConfig(reportId)
    }
  } catch {
    form.headerConfig = getHeaderConfig(reportId)
  }
}

async function submit() {
  if (!formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  // 清理表单数据：根据模式清洗不相关字段
  const submitData = { ...form }
  if (submitData.isComposite) {
    submitData.datasourceId = null
    submitData.datasetId = null
    submitData.metricIds = []
    submitData.sqlTemplate = ''
  } else if (submitData.sourceMode === 'dataset') {
    submitData.datasourceId = null
    submitData.sqlTemplate = ''
  } else {
    // SQL 模式
    submitData.datasetId = null
    submitData.metricIds = []
  }
  delete submitData.sourceMode
  try {
    if (form.id) {
      await reportApi.update(form.id, submitData)
      await saveMasks(form.id, form.masks)
      await saveColumnDicts(form.id, form.columnDicts)
      await saveHeaderConfigToDb(form.id, recomputeLevels(form.headerConfig || []))
      ElMessage.success('更新成功')
    } else {
      const created: any = await reportApi.create(submitData)
      const newId = created?.data ?? created
      if (newId) {
        await saveMasks(newId, form.masks)
        await saveColumnDicts(newId, form.columnDicts)
        await saveHeaderConfigToDb(newId, recomputeLevels(form.headerConfig || []))
      }
      ElMessage.success('创建成功')
    }
    dlgVisible.value = false
    reload()
  } catch { /* 拦截器已弹错 */ }
}

/** 保存表头配置到数据库 */
async function saveHeaderConfigToDb(reportId: number, nodes: HeaderNode[]) {
  try {
    // 将前端 HeaderNode 格式转换为数据库格式
    const items: ReportHeaderConfigItem[] = nodes
      .filter(n => n.columnName) // 只保存叶子节点（有 columnName 的）
      .map((n, index) => ({
        columnName: n.columnName,
        displayLabel: n.label,
        groupName: findGroupName(n, nodes),
        parentGroupName: findParentGroupName(n, nodes),
        isVisible: n.isVisible !== false,
        sortOrder: index
      }))
    
    await headerConfigApi.saveBatch(reportId, items)
    // 同时保存到 localStorage 作为备份
    saveHeaderConfigToLocal(reportId, nodes)
  } catch {
    // 降级到 localStorage
    saveHeaderConfigToLocal(reportId, nodes)
  }
}

/** 查找节点所属的分组名称 */
function findGroupName(node: HeaderNode, allNodes: HeaderNode[]): string | undefined {
  if (!node.parentKey) return undefined
  const parent = allNodes.find(n => n.key === node.parentKey)
  if (parent && !parent.columnName) {
    return parent.label
  }
  return undefined
}

/** 查找节点的父级分组名称（仅用于嵌套分组场景） */
function findParentGroupName(node: HeaderNode, allNodes: HeaderNode[]): string | undefined {
  if (!node.parentKey) return undefined
  const parent = allNodes.find(n => n.key === node.parentKey)
  if (!parent) return undefined
  if (!parent.columnName) {
    // 顶级分组（父分组自己没有 parentKey）→ 不应有 parentGroupName
    if (!parent.parentKey) return undefined
    // 嵌套分组 → 返回祖父分组的 label
    const grandparent = allNodes.find(n => n.key === parent.parentKey)
    if (grandparent && !grandparent.columnName) return grandparent.label
    return undefined
  }
  return findGroupName(parent, allNodes)
}

function openVersionHistory(row: Report) {
  versionHistoryReportId.value = row.id!
  versionHistoryVisible.value = true
}

async function openPublishLog(row: Report) {
  publishLogReportId.value = row.id!
  publishLogVisible.value = true
  publishLogLoading.value = true
  try {
    const resp: any = await publishApi.reportLogs(row.id!)
    publishLogs.value = resp.data || []
  } catch {
    publishLogs.value = []
  } finally {
    publishLogLoading.value = false
  }
}

async function rollbackPublish(log: any) {
  try {
    await ElMessageBox.confirm(`确定回滚到「${log.toStatusLabel}」状态？`, '回滚确认', { type: 'warning' })
    await publishApi.rollbackReport(publishLogReportId.value, log.id)
    ElMessage.success('已回滚')
    await reload()
    publishLogVisible.value = false
  } catch (e: any) {
    if (e !== 'cancel' && e !== 'close') throw e
  }
}

function onVersionRollback() {
  reload()
}

async function removeOne(row: Report) {
  await ElMessageBox.confirm(`确定删除「${row.name}」？`, '提示', { type: 'warning' })
  await reportApi.remove(row.id!)
  ElMessage.success('已删除')
  reload()
}

// 字段脱敏 (M7-E)
const maskTypeOptions = [
  { value: 'NONE', label: '不脱敏' },
  { value: 'MOBILE', label: '手机号' },
  { value: 'IDCARD', label: '身份证' },
  { value: 'BANKCARD', label: '银行卡' },
  { value: 'NAME', label: '姓名' },
  { value: 'EMAIL', label: '邮箱' },
  { value: 'ALL', label: '全隐藏' },
  { value: 'CUSTOM', label: '自定义' }
]
// 数据集模式的列来自数据集字段定义
const sqlColumns = computed(() => {
  if (form.sourceMode === 'dataset') {
    return (datasetDetail.value?.fields || []).map(f => f.fieldName)
  }
  return parseSqlColumns(form.sqlTemplate || "")
})
const sqlColumnsHint = computed(() => sqlColumns.value.join(", "))

// ===== 数据集虚拟表帮助 =====
const dsExample = `-- 参考示例：把数据集当虚拟表，与其他表关联
-- 语法约定：{ds:数据集编码} + 必须起别名；参数照旧用 #{}
SELECT
    a.aab301                    AS 区划代码,
    b.aab302                    AS 区划名称,   -- 从物理表补充的列
    a.clue_count                AS 线索数,     -- 数据集自带的列
    a.worker_count              AS 欠薪人数
FROM {ds:clue_summary} a                    -- 虚拟表：数据集"clue_summary"
LEFT JOIN ab10 b ON b.aab301 = a.aab301     -- 物理表：想关联几张关联几张
WHERE a.worker_count > 0
  AND a.org_code = #{orgCode}               -- 参数与虚拟表互不干扰`
function copyDsExample() {
  navigator.clipboard.writeText(dsExample).then(() => ElMessage.success('示例已复制'))
}

// ===== 表头显示配置 =====
const headerConfigRows = computed({
  get: () => form.headerConfig || [],
  set: (v) => { form.headerConfig = v }
})
/** 当前行可选的父级分组（排除自身及后代，防环）；顶级（parentKey 空）的选项是 clearable */
function groupOptions(currentKey: string) {
  const all: HeaderNode[] = form.headerConfig || []
  // 收集 currentKey 的所有后代
  const descendants = new Set<string>()
  const collect = (key: string) => {
    for (const n of all) {
      if (n.parentKey === key) { descendants.add(n.key); collect(n.key) }
    }
  }
  collect(currentKey)
  return all.filter(n => !n.columnName && n.key !== currentKey && !descendants.has(n.key))
}
function initHeaderFromSql() {
  // 数据集模式没有报表 SQL，列名与中文名直接取数据集的字段定义
  const datasetCols = form.sourceMode === 'dataset'
    ? (datasetDetail.value?.fields || []).map(f => ({ name: f.fieldName, label: f.fieldLabel || f.fieldName }))
    : []
  const cols = datasetCols.length > 0
    ? datasetCols
    : sqlColumns.value.map(c => ({ name: c, label: c }))
  if (cols.length === 0) {
    ElMessage.warning(form.sourceMode === 'dataset' ? '数据集还没有字段定义，请先自动发现' : '请先填写 SQL 模板')
    return
  }
  // 已存在的不动,只追加新的
  const existing = new Set((form.headerConfig || []).map((n: any) => n.columnName).filter(Boolean))
  const additions: HeaderNode[] = []
  for (const c of cols) {
    if (!existing.has(c.name)) {
      additions.push({ key: nextHeaderKey(), columnName: c.name, label: c.label, level: 0, isVisible: true })
    }
  }
  form.headerConfig = [...(form.headerConfig || []), ...additions]
}
function addHeaderGroup() {
  form.headerConfig = [...(form.headerConfig || []), {
    key: nextHeaderKey(), columnName: '', label: '新分组', level: 0, isVisible: true
  }]
}
/** 根据 parentKey 关系重算每个节点的 level（保证排序后级别正确） */
function recomputeLevels(nodes: HeaderNode[]): HeaderNode[] {
  const map = new Map<string, HeaderNode>()
  nodes.forEach(n => map.set(n.key, { ...n, level: 0 }))
  const depth = (key: string, seen: Set<string>): number => {
    if (seen.has(key)) return 0
    seen.add(key)
    const n = map.get(key)
    if (!n || !n.parentKey || !map.has(n.parentKey)) return 0
    return depth(n.parentKey, seen) + 1
  }
  for (const n of map.values()) n.level = depth(n.key, new Set())
  return [...map.values()]
}
function parseSqlColumns(sql: string): string[] {
  if (!sql) return []
  // \u627e\u5230\u6700\u5916\u5c42\u7684 FROM\uff08\u8df3\u8fc7\u62ec\u53f7\u5185\u7684\u5b50\u67e5\u8be2\uff09
  let depth = 0, fromIdx = -1
  const upper = sql.toUpperCase().replace(/\r\n?/g, '\n')
  const selectIdx = upper.search(/SELECT\s/)
  if (selectIdx < 0) return []
  for (let i = selectIdx + 7; i < sql.length; i++) {
    if (sql[i] === '(') depth++
    else if (sql[i] === ')') depth--
    else if (depth === 0) {
      // FROM \u53ef\u80fd\u540e\u8ddf\u7a7a\u767d\u6216\u6362\u884c
      if (upper.startsWith('FROM', i) && (i + 4 >= upper.length || /\s/.test(upper[i + 4]))) { fromIdx = i; break }
    }
  }
  if (fromIdx < 0) return []

  // \u63d0\u53d6 SELECT \u548c FROM \u4e4b\u95f4\u7684\u90e8\u5206
  const selectPart = sql.substring(selectIdx + 7, fromIdx).trim()
  if (!selectPart) return []

  // \u6309\u9017\u53f7\u62c6\u5206\uff08\u8df3\u8fc7\u62ec\u53f7\u5185\u7684\u9017\u53f7\uff09
  const parts: string[] = []
  let partStart = 0, pdepth = 0
  for (let i = 0; i < selectPart.length; i++) {
    if (selectPart[i] === '(') pdepth++
    else if (selectPart[i] === ')') pdepth--
    else if (pdepth === 0 && selectPart[i] === ',') {
      parts.push(selectPart.substring(partStart, i))
      partStart = i + 1
    }
  }
  parts.push(selectPart.substring(partStart))

  return parts.map(s => {
    const t = s.trim()
    if (!t) return null
    // AS \u522b\u540d\uff08\u542b\u4e2d\u6587\u3001\u62ec\u53f7\u3001\u5f15\u53f7\uff09
    const asMatch = t.match(/\s+AS\s+("[^"]+"|[^\s,()]+(?:\([^)]*\))?)\s*$/i)
    if (asMatch) return asMatch[1].replace(/"/g, '').trim()
    // \u5b50\u67e5\u8be2\u5217\uff1a\u53d6\u672b\u5c3e\u62ec\u53f7\u540e\u7684\u4e2d\u6587/\u82f1\u6587\u5b57\u6bb5\u522b\u540d
    const parenMatch = t.match(/\)\s+([a-zA-Z_\u4e00-\u9fa5][\u4e00-\u9fa5\w\uff08\uff09\u3010\u3011\s]*)\s*$/)
    if (parenMatch) return parenMatch[1].trim()
    // \u672b\u5c3e\u6807\u8bc6\u7b26\uff08\u4e2d\u6587\u5217\u540d\u6216\u82f1\u6587\u5b57\u6bb5\u540d\uff09
    const wordMatch = t.match(/([a-zA-Z_\u4e00-\u9fa5][\u4e00-\u9fa5\w]*)\s*$/)
    return wordMatch ? wordMatch[1] : null
  }).filter((n): n is string => n != null && n.length > 0)
}
function addMask() {
  form.masks = form.masks || []
  form.masks.push({ columnName: "", maskType: "NONE", maskRule: "", sortOrder: form.masks.length })
}
async function loadMasks(reportId: number) {
  try {
    const resp: any = await maskApi.list(reportId)
    form.masks = (resp.data || []).map((m: any) => ({
      columnName: m.columnName, maskType: m.maskType, maskRule: m.maskRule || "", sortOrder: m.sortOrder
    }))
  } catch { form.masks = [] }
}
async function saveMasks(reportId: number, items?: ColumnMaskItem[]) {
  if (!items) return
  const valid = items.filter(i => i.columnName && i.columnName.trim() && i.maskType && i.maskType !== "NONE")
  if (valid.length === 0 && items.length === 0) return
  await maskApi.save(reportId, valid)
}

// ===== 列转换配置 =====
function addColumnDict() {
  form.columnDicts = form.columnDicts || []
  form.columnDicts.push({ columnName: "", dictCode: "", dateFormat: "", sortOrder: form.columnDicts.length })
}
async function loadColumnDicts(reportId: number) {
  try {
    const resp: any = await reportApi.listColumnDicts(reportId)
    form.columnDicts = (resp.data || []).map((d: any) => ({
      columnName: d.columnName, dictCode: d.dictCode || '', dateFormat: d.dateFormat || '', sortOrder: d.sortOrder
    }))
  } catch { form.columnDicts = [] }
}
async function saveColumnDicts(reportId: number, items?: any[]) {
  if (!items) return
  const valid = items.filter(i => i.columnName && i.columnName.trim())
  await reportApi.saveColumnDicts(reportId, valid)
}

onMounted(() => {
  // 从 SqlBuilder 回来的草稿
  const d = builder.takeDraft()
  if (d) {
    form.sqlTemplate = d.sql
    if (d.datasourceId) form.datasourceId = d.datasourceId
    if (d.params && d.params.length) form.params = d.params as any
    if (!dlgVisible.value) dlgVisible.value = true  // 让用户看到填充结果
  } loadRefs(); reload(); loadDatasetList() })

// ===== 导入导出报表定义 =====
const showImportDialog = ref(false)
const importUploadRef = ref()
const importData = ref<any>(null)
const importPreview = ref<any>(null)
const importing = ref(false)

async function exportOne(row: Report) {
  try {
    const resp: any = await publishApi.exportReport(row.id!)
    const json = JSON.stringify(resp.data, null, 2)
    const blob = new Blob([json], { type: 'application/json' })
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = `${row.code || row.name || 'report'}.json`
    a.click()
    URL.revokeObjectURL(url)
    ElMessage.success('导出成功')
  } catch { /* 拦截器已弹错 */ }
}

async function publishOne(row: Report) {
  try {
    if (row.status === 1) {
      await ElMessageBox.confirm(`确定归档报表「${row.name}」？归档后不再可执行。`, '归档确认', { type: 'warning' })
      await publishApi.archiveReport(row.id!)
      ElMessage.success('已归档')
    } else {
      await publishApi.publishReport(row.id!)
      ElMessage.success('已发布')
    }
    await reload()
  } catch (e: any) {
    if (e !== 'cancel' && e !== 'close') throw e
  }
}

async function submitForApproval(row: Report) {
  try {
    await ElMessageBox.confirm(`确定提交报表「${row.name}」审批？`, '提交审批', { type: 'info' })
    await publishApi.submitReport(row.id!)
    ElMessage.success('已提交审批')
    await reload()
  } catch (e: any) {
    if (e !== 'cancel' && e !== 'close') throw e
  }
}

async function approveReport(row: Report) {
  try {
    const { value } = await ElMessageBox.prompt('审批意见（可选）', '审批通过', { type: 'success', inputType: 'text' })
    await publishApi.approveReport(row.id!, value)
    ElMessage.success('已审批通过')
    await reload()
  } catch (e: any) {
    if (e !== 'cancel' && e !== 'close') throw e
  }
}

async function rejectReport(row: Report) {
  try {
    const { value } = await ElMessageBox.prompt('拒绝理由（可选）', '审批拒绝', { type: 'warning', inputType: 'text' })
    await publishApi.rejectReport(row.id!, value)
    ElMessage.success('已拒绝')
    await reload()
  } catch (e: any) {
    if (e !== 'cancel' && e !== 'close') throw e
  }
}

function onImportFileChange(file: any) {
  const reader = new FileReader()
  reader.onload = async (e) => {
    try {
      const data = JSON.parse(e.target?.result as string)
      importData.value = data
      const resp: any = await publishApi.previewImportReport(data)
      importPreview.value = resp.data
    } catch {
      resetImport()
    }
  }
  reader.readAsText(file.raw)
}

async function doImport() {
  if (!importData.value || !importPreview.value?.importable) return
  importing.value = true
  try {
    await publishApi.importReport(importData.value)
    ElMessage.success('发布包已导入')
    resetImport()
    reload()
  } catch { /* 拦截器已弹错 */ }
  finally { importing.value = false }
}

function resetImport() {
  showImportDialog.value = false
  importUploadRef.value?.clearFiles()
  importData.value = null
  importPreview.value = null
}
</script>

<style scoped>
.toolbar { margin-bottom: 12px; display: flex; gap: 8px; }
</style>
















