/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dataset.service;

import com.customreport.common.BizException;
import com.customreport.infra.exec.SqlExecutor;
import com.customreport.common.contract.AssetDatasetQueryService;
import com.customreport.common.contract.AssetDatasetQueryService.AssetDatasetPlan;
import com.customreport.module.dataset.entity.ReportDataset;
import com.customreport.module.dataset.entity.ReportDatasetField;
import com.customreport.module.dataset.entity.ReportMetric;
import com.customreport.module.dataset.mapper.ReportDatasetFieldMapper;
import com.customreport.module.dataset.mapper.ReportDatasetMapper;
import com.customreport.module.dataset.mapper.ReportMetricMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Phase 2c/3: Dataset 查询计划服务。
 * 将 Dataset SQL 模板 + 指标表达式 → 最终可执行 SQL。
 * <p>
 * Phase 3 扩展: 自动追加行级数据权限 WHERE 条件。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class QueryPlanService {

    private final ReportDatasetMapper datasetMapper;
    private final ReportMetricMapper metricMapper;
    private final ReportDatasetFieldMapper fieldMapper;
    private final DataScopeService dataScopeService;
    private final AssetDatasetQueryService assetDatasetQueryService;

    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");
    private static final int MAX_DIMS = 5;
    private static final int MAX_METRICS = 6;
    private static final int MAX_FILTER_FIELDS = 20;
    private static final int MAX_FILTER_VALUES = 200;

    /** 数据集可绑定字段白名单，供大屏筛选器判断作用域。 */
    public Set<String> fieldNames(Long datasetId) {
        return fieldMapper.selectByDatasetId(datasetId).stream()
            .map(ReportDatasetField::getFieldName)
            .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /**
     * 大屏聚合查询计划：维度 GROUP BY + 指标表达式 + 筛选条件 + 行级权限。
     * 所有字段名先通过数据集字段白名单校验，值使用 #{name} 参数占位。
     */
    public QueryPlanResult buildAggregatePlan(Long datasetId, List<String> dims, List<Long> metricIds,
                                              Map<String, List<String>> filters, Long userId) {
        return buildAggregatePlan(datasetId, dims, metricIds, filters, Map.of(), userId);
    }

    public QueryPlanResult buildAggregatePlan(Long datasetId, List<String> dims, List<Long> metricIds,
                                              Map<String, List<String>> filters,
                                              Map<String, Object> datasetParams, Long userId) {
        ReportDataset dataset = requireDataset(datasetId);
        List<ReportDatasetField> fields = fieldMapper.selectByDatasetId(datasetId);
        Map<String, ReportDatasetField> byName = fields.stream()
            .collect(Collectors.toMap(ReportDatasetField::getFieldName, f -> f, (a, b) -> a, LinkedHashMap::new));

        List<String> safeDims = validateDims(dims, byName);
        Map<String, List<String>> safeFilters = validateFilters(filters, byName);
        List<ReportMetric> metrics = loadMetrics(datasetId, metricIds);

        AssetDatasetPlan assetPlan = assetPlan(datasetId, dataset);
        String inner = assetPlan == null ? dataset.getSqlTemplate() : assetPlan.sql();
        ResolvedDataScope scope = dataScopeService.resolve(datasetId, userId);
        inner = dataScopeService.decorateSql(inner, scope);

        List<String> select = new ArrayList<>(safeDims);
        for (ReportMetric metric : metrics) {
            String alias = IDENTIFIER.matcher(metric.getCode()).matches()
                ? metric.getCode() : "m_" + metric.getId();
            select.add(buildMetricExpression(metric) + " AS " + alias);
        }
        if (select.isEmpty()) {
            select.add("COUNT(*) AS _count");
        }

        Map<String, Object> params = new HashMap<>(scope.params());
        // 数据集 SQL 参数：${name} 统一改写为 #{name} 走预编译绑定，避免字符串拼接注入
        inner = normalizeDatasetParams(inner, datasetParams, params);
        if (assetPlan != null) {
            // 资产内部绑定值（尤其 _dcTenantId）必须覆盖调用方同名参数。
            params.putAll(assetPlan.params());
        }

        List<String> where = new ArrayList<>();
        int index = 0;
        for (Map.Entry<String, List<String>> entry : safeFilters.entrySet()) {
            List<String> values = entry.getValue();
            if (values.isEmpty()) continue;
            ReportDatasetField filterField = byName.get(entry.getKey());
            boolean numeric = isNumericType(filterField);
            List<String> placeholders = new ArrayList<>(values.size());
            for (String value : values) {
                String key = "sf_" + (index++);
                placeholders.add("#{" + key + "}");
                params.put(key, numeric ? value : new SqlExecutor.RawString(value));
            }
            where.add(entry.getKey() + " IN (" + String.join(", ", placeholders) + ")");
        }

        StringBuilder sql = new StringBuilder("SELECT ")
            .append(String.join(", ", select))
            .append(" FROM (").append(inner).append(") ds");
        if (!where.isEmpty()) {
            sql.append(" WHERE ").append(String.join(" AND ", where));
        }
        if (!safeDims.isEmpty()) {
            sql.append(" GROUP BY ").append(String.join(", ", safeDims));
            sql.append(" ORDER BY ").append(String.join(", ", safeDims));
        }
        return new QueryPlanResult(sql.toString(), dataset.getDatasourceId(), params);
    }

    /** 列 key → 展示名，供大屏表格/图例使用。 */
    public Map<String, String> describeColumns(Long datasetId, List<String> dims, List<Long> metricIds) {
        Map<String, String> labels = new LinkedHashMap<>();
        Map<String, ReportDatasetField> fields = fieldMapper.selectByDatasetId(datasetId).stream()
            .collect(Collectors.toMap(ReportDatasetField::getFieldName, f -> f, (a, b) -> a, LinkedHashMap::new));
        if (dims != null) {
            for (String dim : dims) {
                ReportDatasetField field = fields.get(dim);
                labels.put(dim, field == null || field.getFieldLabel() == null ? dim : field.getFieldLabel());
            }
        }
        if (metricIds != null && !metricIds.isEmpty()) {
            for (ReportMetric metric : metricMapper.selectBatchIds(metricIds)) {
                String key = IDENTIFIER.matcher(metric.getCode()).matches() ? metric.getCode() : "m_" + metric.getId();
                labels.put(key, metric.getName());
            }
        }
        return labels;
    }

    /** 筛选器候选值：去重查询，复用行级权限。 */
    public QueryPlanResult buildDistinctPlan(Long datasetId, String field, Long userId) {
        return buildDistinctPlan(datasetId, field, Map.of(), userId);
    }

    public QueryPlanResult buildDistinctPlan(Long datasetId, String field,
                                             Map<String, Object> datasetParams, Long userId) {
        ReportDataset dataset = requireDataset(datasetId);
        List<ReportDatasetField> fields = fieldMapper.selectByDatasetId(datasetId);
        ReportDatasetField target = fields.stream()
            .filter(f -> f.getFieldName().equals(field))
            .findFirst()
            .orElseThrow(() -> new BizException("字段不属于该数据集: " + field));
        if (Boolean.FALSE.equals(target.getIsFilterable())) {
            throw new BizException("字段不允许筛选: " + field);
        }
        if (!IDENTIFIER.matcher(field).matches()) {
            throw new BizException("非法字段名: " + field);
        }

        AssetDatasetPlan assetPlan = assetPlan(datasetId, dataset);
        String inner = assetPlan == null ? dataset.getSqlTemplate() : assetPlan.sql();
        ResolvedDataScope scope = dataScopeService.resolve(datasetId, userId);
        inner = dataScopeService.decorateSql(inner, scope);

        Map<String, Object> params = new HashMap<>(scope.params());
        inner = normalizeDatasetParams(inner, datasetParams, params);
        if (assetPlan != null) {
            // 资产内部绑定值（尤其 _dcTenantId）必须覆盖调用方同名参数。
            params.putAll(assetPlan.params());
        }
        String sql = "SELECT DISTINCT " + field + " AS v FROM (" + inner + ") ds ORDER BY " + field;
        return new QueryPlanResult(sql, dataset.getDatasourceId(), params);
    }

    private ReportDataset requireDataset(Long datasetId) {
        ReportDataset dataset = datasetMapper.selectById(datasetId);
        if (dataset == null) throw new BizException("Dataset 不存在: " + datasetId);
        if (dataset.getStatus() == null || dataset.getStatus() != 1) {
            throw new BizException("Dataset 已禁用: " + datasetId);
        }
        return dataset;
    }

    private AssetDatasetPlan assetPlan(Long datasetId, ReportDataset dataset) {
        if ("DATA_COLLECTION_ASSET".equals(dataset.getSourceType())) {
            return assetDatasetQueryService.renderAssetDatasetSql(datasetId);
        }
        return null;
    }

    /** 把 ${name} 归一为 #{name}，合并显式参数，并为缺失占位符补 null（支持可选参数 SQL）。 */
    private String normalizeDatasetParams(String inner, Map<String, Object> datasetParams,
                                          Map<String, Object> params) {
        String sql = inner.replaceAll("\\$\\{([A-Za-z_][A-Za-z0-9_]*)}", "#{$1}");
        if (datasetParams != null) {
            for (Map.Entry<String, Object> entry : datasetParams.entrySet()) {
                String name = entry.getKey();
                if (name == null || !IDENTIFIER.matcher(name).matches()) continue;
                if (sql.contains("#{" + name + "}")) {
                    params.put(name, entry.getValue());
                }
            }
        }
        for (String name : SqlExecutor.placeholderNames(sql)) {
            params.putIfAbsent(name, null);
        }
        return sql;
    }

    private boolean isNumericType(ReportDatasetField field) {
        if (field == null || field.getFieldType() == null) return false;
        String type = field.getFieldType().toLowerCase(Locale.ROOT);
        return type.contains("int") || type.contains("number") || type.contains("numeric")
            || type.contains("decimal") || type.contains("double") || type.contains("float")
            || type.contains("bigint") || type.contains("smallint");
    }

    private List<String> validateDims(List<String> dims, Map<String, ReportDatasetField> byName) {
        if (dims == null || dims.isEmpty()) return List.of();
        if (dims.size() > MAX_DIMS) throw new BizException("维度数量超过上限: " + MAX_DIMS);
        List<String> result = new ArrayList<>();
        for (String dim : dims) {
            if (dim == null || !IDENTIFIER.matcher(dim).matches()) {
                throw new BizException("非法维度字段: " + dim);
            }
            ReportDatasetField field = byName.get(dim);
            if (field == null) throw new BizException("维度字段不属于该数据集: " + dim);
            if (Boolean.TRUE.equals(field.getIsMeasure()) && !Boolean.TRUE.equals(field.getIsDimension())) {
                throw new BizException("字段不是维度: " + dim);
            }
            if (!result.contains(dim)) result.add(dim);
        }
        return result;
    }

    private Map<String, List<String>> validateFilters(Map<String, List<String>> filters,
                                                      Map<String, ReportDatasetField> byName) {
        if (filters == null || filters.isEmpty()) return Map.of();
        if (filters.size() > MAX_FILTER_FIELDS) throw new BizException("筛选字段数量超过上限: " + MAX_FILTER_FIELDS);
        Map<String, List<String>> result = new LinkedHashMap<>();
        for (Map.Entry<String, List<String>> entry : filters.entrySet()) {
            String field = entry.getKey();
            if (field == null || !IDENTIFIER.matcher(field).matches()) {
                throw new BizException("非法筛选字段: " + field);
            }
            ReportDatasetField meta = byName.get(field);
            if (meta == null) throw new BizException("筛选字段不属于该数据集: " + field);
            if (Boolean.FALSE.equals(meta.getIsFilterable())) {
                throw new BizException("字段不允许筛选: " + field);
            }
            List<String> values = entry.getValue();
            if (values == null || values.isEmpty()) continue;
            if (values.size() > MAX_FILTER_VALUES) {
                throw new BizException("筛选值数量超过上限: " + MAX_FILTER_VALUES);
            }
            result.put(field, values);
        }
        return result;
    }

    private List<ReportMetric> loadMetrics(Long datasetId, List<Long> metricIds) {
        if (metricIds == null || metricIds.isEmpty()) return List.of();
        if (metricIds.size() > MAX_METRICS) throw new BizException("指标数量超过上限: " + MAX_METRICS);
        List<ReportMetric> metrics = metricMapper.selectBatchIds(metricIds);
        if (metrics.isEmpty()) throw new BizException("指标不存在: " + metricIds);
        for (ReportMetric metric : metrics) {
            if (!datasetId.equals(metric.getDatasetId())) {
                throw new BizException("指标 " + metric.getCode() + " 不属于 Dataset " + datasetId);
            }
        }
        return metrics;
    }

    /**
     * 构建查询计划。
     *
     * @param datasetId 数据集 ID
     * @param metricIds 可选指标 ID 列表（null 或空 = 查询原始数据）
     * @param userId 执行身份；后台任务必须传任务所有者
     * @return 查询计划结果
     */
    public QueryPlanResult buildPlan(Long datasetId, List<Long> metricIds, Long userId) {
        ReportDataset dataset = datasetMapper.selectById(datasetId);
        if (dataset == null) throw new BizException("Dataset 不存在: " + datasetId);
        if (dataset.getStatus() == null || dataset.getStatus() != 1) {
            throw new BizException("Dataset 已禁用: " + datasetId);
        }

        AssetDatasetPlan assetPlan = null;
        if ("DATA_COLLECTION_ASSET".equals(dataset.getSourceType())) {
            assetPlan = assetDatasetQueryService.renderAssetDatasetSql(datasetId);
        }
        String sql = buildSql(dataset, metricIds,
            assetPlan == null ? dataset.getSqlTemplate() : assetPlan.sql());

        ResolvedDataScope scope = dataScopeService.resolve(dataset.getId(), userId);
        sql = dataScopeService.decorateSql(sql, scope);
        Map<String, Object> scopeParams = new HashMap<>(scope.params());
        if (assetPlan != null) {
            scopeParams.putAll(assetPlan.params());
        }
        log.debug("【DataScope】datasetId={}, userId={}, mode={}, params={}",
            datasetId, userId, scope.explanation().mode(), scopeParams);

        log.debug("【QueryPlan】datasetId={}, metricIds={}, sql={}", datasetId, metricIds, sql);
        return new QueryPlanResult(sql, dataset.getDatasourceId(), scopeParams);
    }

    /**
     * 构建可执行 SQL 模板。
     * <p>
     * 无指标：{@code SELECT * FROM (dataset.sqlTemplate) ds}
     * 有指标：{@code SELECT metricExpr1 AS code1, ... FROM (dataset.sqlTemplate) ds}
     */
    String buildSql(ReportDataset dataset, List<Long> metricIds) {
        return buildSql(dataset, metricIds, dataset.getSqlTemplate());
    }

    String buildSql(ReportDataset dataset, List<Long> metricIds, String innerTemplate) {
        String innerSql = innerTemplate.trim();
        String alias = "ds";

        if (metricIds == null || metricIds.isEmpty()) {
            return "SELECT * FROM (" + innerSql + ") " + alias;
        }

        List<ReportMetric> metrics = metricMapper.selectBatchIds(metricIds);
        if (metrics.isEmpty()) {
            throw new BizException("指标不存在: " + metricIds);
        }

        // 校验所有指标都属于同一个 Dataset
        for (ReportMetric m : metrics) {
            if (!m.getDatasetId().equals(dataset.getId())) {
                throw new BizException("指标 " + m.getCode() + " 不属于 Dataset " + dataset.getId());
            }
        }

        List<String> selectItems = new ArrayList<>();
        for (ReportMetric m : metrics) {
            String expr = buildMetricExpression(m);
            selectItems.add(expr + " AS " + m.getCode());
        }

        String selectClause = String.join(", ", selectItems);
        return "SELECT " + selectClause + " FROM (" + innerSql + ") " + alias;
    }

    /**
     * 根据指标定义构建表达式。
     * <p>
     * 聚合规则：
     * <ul>
     *   <li>{@code sum} / {@code count} / {@code avg} / {@code min} / {@code max} → 包裹聚合函数</li>
     *   <li>{@code none} → 原始表达式</li>
     * </ul>
     */
    String buildMetricExpression(ReportMetric metric) {
        String agg = metric.getAggregation() == null ? "none" : metric.getAggregation().toLowerCase(Locale.ROOT);
        String expr = metric.getExpression().trim();
        return switch (agg) {
            case "sum", "count", "avg", "min", "max" -> agg.toUpperCase(Locale.ROOT) + "(" + expr + ")";
            default -> expr; // "none" 或其它
        };
    }
}
