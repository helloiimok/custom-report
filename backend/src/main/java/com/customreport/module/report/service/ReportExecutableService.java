/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.report.service;

import com.customreport.common.RuntimeContext;
import com.customreport.module.dataset.service.DatasetRefExpander;
import com.customreport.module.dataset.service.QueryPlanResult;
import com.customreport.module.dataset.service.QueryPlanService;
import com.customreport.module.report.entity.ReportDefinition;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * 统一执行入口：交互执行/定时/告警/订阅/导出一律经 build() 构建可执行 SQL。
 * 分支1 数据集模式 → QueryPlanService 查询计划（含行级权限装饰与参数）
 * 分支2 SQL 模式   → 报表原 SQL + RuntimeContext 运行时数据源覆盖
 * （Task 5 将在 SQL 分支加入 {ds:} 虚拟表展开）
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ReportExecutableService {

    private final QueryPlanService queryPlanService;
    private final DatasetRefExpander datasetRefExpander;

    /** 可执行 SQL：调用方合并 scopeParams 后做参数过滤，再交 SqlExecutor 执行 */
    public record ExecutableSql(Long datasourceId, String sql, Map<String, Object> scopeParams) {}

    public ExecutableSql build(ReportDefinition d, Long userId) {
        if (userId == null) {
            throw new com.customreport.common.BizException(401, "缺少可执行身份，无法应用行级数据权限");
        }
        if (d.getDatasetId() != null) {
            QueryPlanResult plan = queryPlanService.buildPlan(
                d.getDatasetId(), parseMetricIds(d.getMetricIds()), userId);
            Map<String, Object> scope = plan.getScopeParams() == null ? Map.of() : plan.getScopeParams();
            return new ExecutableSql(plan.getDatasourceId(), plan.getSqlTemplate(), scope);
        }
        String sql = d.getSqlTemplate() == null ? "" : d.getSqlTemplate();
        Long dsId = resolveDatasourceId(d);
        Map<String, Object> scope = Map.of();
        if (sql.contains("{ds:")) {
            DatasetRefExpander.Expanded ex = datasetRefExpander.expand(sql, dsId, userId);
            log.debug("【虚拟表展开】reportId={}, 引用数={}", d.getId(), countDsRefs(sql));
            sql = ex.sql();
            scope = ex.scopeParams();
        }
        return new ExecutableSql(dsId, sql, scope);
    }

    /** 统计 {ds: 引用个数 (供展开日志, spec §7: reportId + 引用数) */
    private static int countDsRefs(String sql) {
        int count = 0;
        int i = sql.indexOf("{ds:");
        while (i >= 0) {
            count++;
            i = sql.indexOf("{ds:", i + 4);
        }
        return count;
    }

    /** 运行时数据源覆盖(RuntimeContext) → 回退报表设计时数据源（自 ReportService 原样迁入） */
    private Long resolveDatasourceId(ReportDefinition d) {
        Object ctxDs = RuntimeContext.get("datasourceId");
        if (ctxDs != null) {
            try {
                Long overrideId = Long.valueOf(ctxDs.toString());
                log.debug("【运行时数据源】覆盖报表设计数据源: {} → {}", d.getDatasourceId(), overrideId);
                return overrideId;
            } catch (NumberFormatException e) {
                log.warn("【运行时数据源】datasourceId 格式非法: {}", ctxDs);
            }
        }
        return d.getDatasourceId();
    }

    /** 逗号分隔指标 ID → List<Long>（自 ReportService.parseMetricIds 原样迁入） */
    private List<Long> parseMetricIds(String metricIds) {
        if (metricIds == null || metricIds.isBlank()) return List.of();
        return Arrays.stream(metricIds.split(","))
            .map(String::trim)
            .filter(s -> !s.isEmpty())
            .map(Long::valueOf)
            .toList();
    }
}
