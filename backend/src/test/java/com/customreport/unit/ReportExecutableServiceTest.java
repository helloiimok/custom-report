/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.unit;

import com.customreport.common.BizException;
import com.customreport.common.RuntimeContext;
import com.customreport.module.dataset.service.QueryPlanResult;
import com.customreport.module.dataset.service.QueryPlanService;
import com.customreport.module.report.entity.ReportDefinition;
import com.customreport.module.report.service.ReportExecutableService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReportExecutableServiceTest {

    private static final Long USER_ID = 42L;

    @Mock
    private QueryPlanService queryPlanService;

    @Mock
    private com.customreport.module.dataset.service.DatasetRefExpander datasetRefExpander;

    @InjectMocks
    private ReportExecutableService service;

    @AfterEach
    void cleanup() {
        RuntimeContext.clear();
    }

    @Test
    @DisplayName("数据集模式: 解析 metricIds 后委托 buildPlan, 透传 sql/datasource/scopeParams")
    void datasetModeDelegatesToBuildPlan() {
        ReportDefinition d = new ReportDefinition();
        d.setDatasetId(9L);
        d.setMetricIds("3, 4");
        when(queryPlanService.buildPlan(9L, List.of(3L, 4L), USER_ID))
            .thenReturn(new QueryPlanResult("SELECT 1 AS x", 7L, Map.of("k", "v")));

        ReportExecutableService.ExecutableSql exe = service.build(d, USER_ID);

        assertThat(exe.datasourceId()).isEqualTo(7L);
        assertThat(exe.sql()).isEqualTo("SELECT 1 AS x");
        assertThat(exe.scopeParams()).containsEntry("k", "v");
        verify(queryPlanService).buildPlan(eq(9L), eq(List.of(3L, 4L)), eq(USER_ID));
    }

    @Test
    @DisplayName("数据集模式: metricIds 为空 → buildPlan 收到空列表 (原始数据查询)")
    void datasetModeEmptyMetricsPassesEmptyList() {
        ReportDefinition d = new ReportDefinition();
        d.setDatasetId(9L);
        d.setMetricIds(null);
        when(queryPlanService.buildPlan(eq(9L), eq(List.of()), eq(USER_ID)))
            .thenReturn(new QueryPlanResult("SELECT * FROM t", 7L, Map.of()));

        ReportExecutableService.ExecutableSql exe = service.build(d, USER_ID);

        assertThat(exe.sql()).isEqualTo("SELECT * FROM t");
        assertThat(exe.scopeParams()).isEmpty();
    }

    @Test
    @DisplayName("SQL 模式: 原样透传 sqlTemplate 与报表数据源, 无 scopeParams")
    void sqlModePassesThrough() {
        ReportDefinition d = new ReportDefinition();
        d.setSqlTemplate("SELECT a FROM t WHERE b = #{p}");
        d.setDatasourceId(5L);

        ReportExecutableService.ExecutableSql exe = service.build(d, USER_ID);

        assertThat(exe.datasourceId()).isEqualTo(5L);
        assertThat(exe.sql()).isEqualTo("SELECT a FROM t WHERE b = #{p}");
        assertThat(exe.scopeParams()).isEmpty();
    }

    @Test
    @DisplayName("SQL 模式: RuntimeContext 运行时数据源覆盖优先于报表设计数据源")
    void runtimeDatasourceOverrideWins() {
        ReportDefinition d = new ReportDefinition();
        d.setSqlTemplate("SELECT 1");
        d.setDatasourceId(5L);
        RuntimeContext.set("datasourceId", "99");

        ReportExecutableService.ExecutableSql exe = service.build(d, USER_ID);

        assertThat(exe.datasourceId()).isEqualTo(99L);
    }

    @Test
    @DisplayName("SQL 模式: 非法覆盖值回退设计数据源")
    void invalidRuntimeOverrideFallsBack() {
        ReportDefinition d = new ReportDefinition();
        d.setSqlTemplate("SELECT 1");
        d.setDatasourceId(5L);
        RuntimeContext.set("datasourceId", "not-a-number");

        ReportExecutableService.ExecutableSql exe = service.build(d, USER_ID);

        assertThat(exe.datasourceId()).isEqualTo(5L);
    }

    @Test
    @DisplayName("SQL 模式含 {ds:} → 调用展开器(原SQL, 解析后数据源), 返回展开SQL与scopeParams")
    void sqlModeWithDatasetRefExpands() {
        ReportDefinition d = new ReportDefinition();
        d.setSqlTemplate("SELECT a FROM {ds:clue} x");
        d.setDatasourceId(5L);
        when(datasetRefExpander.expand("SELECT a FROM {ds:clue} x", 5L, USER_ID))
            .thenReturn(new com.customreport.module.dataset.service.DatasetRefExpander.Expanded(
                "SELECT a FROM (SELECT 1) x", Map.of("sk", "sv")));

        ReportExecutableService.ExecutableSql exe = service.build(d, USER_ID);

        assertThat(exe.sql()).isEqualTo("SELECT a FROM (SELECT 1) x");
        assertThat(exe.datasourceId()).isEqualTo(5L);
        assertThat(exe.scopeParams()).containsEntry("sk", "sv");
    }

    @Test
    @DisplayName("SQL 模式不含 {ds:} → 不触发展开器")
    void sqlModeWithoutRefDoesNotExpand() {
        ReportDefinition d = new ReportDefinition();
        d.setSqlTemplate("SELECT 1");
        d.setDatasourceId(5L);

        service.build(d, USER_ID);

        org.mockito.Mockito.verifyNoInteractions(datasetRefExpander);
    }

    @Test
    @DisplayName("缺少执行身份 → 401，不构建任何可执行 SQL")
    void missingIdentityIsRejected() {
        ReportDefinition d = new ReportDefinition();
        d.setDatasetId(9L);

        assertThatThrownBy(() -> service.build(d, null))
            .isInstanceOf(BizException.class)
            .satisfies(ex -> assertThat(((BizException) ex).getCode()).isEqualTo(401));

        org.mockito.Mockito.verifyNoInteractions(queryPlanService, datasetRefExpander);
    }
}
