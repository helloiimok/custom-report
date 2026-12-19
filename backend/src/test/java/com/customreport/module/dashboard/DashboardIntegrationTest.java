/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dashboard;

import com.customreport.common.CryptoUtil;
import com.customreport.integration.AbstractIntegrationTest;
import com.customreport.module.dashboard.dto.DashboardCopyRequest;
import com.customreport.module.dashboard.dto.DashboardFilterRequest;
import com.customreport.module.dashboard.dto.DashboardSaveRequest;
import com.customreport.module.dashboard.dto.DashboardVO;
import com.customreport.module.dashboard.dto.DashboardWidgetRequest;
import com.customreport.module.dashboard.service.DashboardService;
import com.customreport.module.report.entity.ReportDefinition;
import com.customreport.module.report.mapper.ReportDefinitionMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class DashboardIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private DashboardService dashboardService;

    @Autowired
    private ReportDefinitionMapper reportMapper;

    @Autowired
    private CryptoUtil crypto;

    @Test
    void shouldSaveDashboardWithEmptyFilterDefaultValue() {
        mockSuperAdminLogin();
        ReportDefinition report = createReport();

        DashboardSaveRequest request = new DashboardSaveRequest();
        request.setName("空筛选值看板");
        request.setCode("DASHBOARD_EMPTY_FILTER_IT_" + System.nanoTime());
        request.setWidgets(List.of(widget(report.getId())));

        DashboardFilterRequest filter = new DashboardFilterRequest();
        filter.setFieldName("region");
        filter.setFilterType("text");
        filter.setDefaultValue("");
        filter.setRequired(false);
        request.setFilters(List.of(filter));

        Long id = dashboardService.create(request);
        DashboardVO detail = dashboardService.get(id);

        assertThat(detail.getFilters()).hasSize(1);
        assertThat(detail.getFilters().get(0).getDefaultValue()).isNull();
    }

    @Test
    void shouldSaveDashboardWithCompositeReportWidget() {
        mockSuperAdminLogin();
        ReportDefinition composite = createCompositeReport();

        DashboardSaveRequest request = new DashboardSaveRequest();
        request.setName("合订报表看板");
        request.setCode("DASHBOARD_COMPOSITE_IT_" + System.nanoTime());
        request.setWidgets(List.of(widget(composite.getId())));

        Long id = dashboardService.create(request);
        DashboardVO detail = dashboardService.get(id);

        assertThat(detail.getWidgets()).hasSize(1);
        assertThat(detail.getWidgets().get(0).getReportId()).isEqualTo(composite.getId());
    }

    @Test
    void shouldCrudDashboardWithWidgetsAndFilters() {
        mockSuperAdminLogin();
        ReportDefinition report = createReport();

        DashboardSaveRequest request = new DashboardSaveRequest();
        request.setName("集成测试看板");
        request.setCode("DASHBOARD_IT_" + System.nanoTime());
        request.setDescription("dashboard integration");
        request.setWidgets(List.of(widget(report.getId())));
        request.setFilters(List.of(filter()));

        Long id = dashboardService.create(request);
        DashboardVO detail = dashboardService.get(id);
        assertThat(detail.getWidgets()).hasSize(1);
        assertThat(detail.getWidgets().get(0).getReportId()).isEqualTo(report.getId());
        assertThat(detail.getWidgets().get(0).getConfigJson()).isInstanceOf(Map.class);
        assertThat(detail.getFilters()).hasSize(1);
        assertThat(detail.getFilters().get(0).getDefaultValue()).isInstanceOf(List.class);

        request.setName("集成测试看板-更新");
        dashboardService.update(id, request);
        assertThat(dashboardService.get(id).getVersionNo()).isEqualTo(2);

        DashboardCopyRequest copyRequest = new DashboardCopyRequest();
        copyRequest.setName("集成测试看板-复制");
        copyRequest.setCode("DASHBOARD_COPY_IT_" + System.nanoTime());
        Long copyId = dashboardService.copy(id, copyRequest);
        assertThat(dashboardService.get(copyId).getWidgets()).hasSize(1);

        dashboardService.delete(copyId);
        dashboardService.delete(id);
    }

    private ReportDefinition createReport() {
        Long datasourceId = createDatasource();
        ReportDefinition report = new ReportDefinition();
        report.setDatasourceId(datasourceId);
        report.setCode("DASHBOARD_REPORT_IT_" + System.nanoTime());
        report.setName("Dashboard Integration Report");
        report.setSqlTemplate("SELECT 1");
        report.setStatus(1);
        reportMapper.insert(report);
        return report;
    }

    private Long createDatasource() {
        jdbcTemplate.update("""
                INSERT INTO datasource
                    (name, db_type, jdbc_url, username, password_enc, driver_class,
                     max_pool_size, status)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """,
            "dashboard-it-ds-" + System.nanoTime(),
            "postgresql",
            "jdbc:postgresql://localhost:5432/custom_report",
            "test",
            crypto.encrypt("test"),
            "org.postgresql.Driver",
            2,
            1
        );
        return jdbcTemplate.queryForObject("SELECT LASTVAL()", Long.class);
    }

    private ReportDefinition createCompositeReport() {
        ReportDefinition report = new ReportDefinition();
        report.setCode("DASHBOARD_COMPOSITE_REPORT_IT_" + System.nanoTime());
        report.setName("Dashboard Composite Report");
        report.setIsComposite(true);
        report.setStatus(1);
        reportMapper.insert(report);
        return report;
    }

    private DashboardWidgetRequest widget(Long reportId) {
        DashboardWidgetRequest widget = new DashboardWidgetRequest();
        widget.setWidgetType("metric");
        widget.setReportId(reportId);
        widget.setTitle("总数");
        widget.setGridW(3);
        widget.setConfigJson(Map.of("format", "integer"));
        return widget;
    }

    private DashboardFilterRequest filter() {
        DashboardFilterRequest filter = new DashboardFilterRequest();
        filter.setFieldName("region");
        filter.setFilterType("select");
        filter.setDefaultValue(List.of("north"));
        filter.setRequired(true);
        filter.setConfigJson(Map.of("options", List.of("north", "south")));
        return filter;
    }
}
