/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.integration;

import com.customreport.infra.expr.ExprJson;
import com.customreport.infra.expr.ExprParser;
import com.customreport.module.datasource.entity.Datasource;
import com.customreport.module.datasource.mapper.DatasourceMapper;
import com.customreport.module.report.ReportService;
import com.customreport.module.report.dto.ExecuteRequest;
import com.customreport.module.report.dto.ExecuteResponse;
import com.customreport.module.report.dto.ReportRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

class ReportPostProcessingCacheIsolationIntegrationTest extends AbstractIntegrationTest {

    @Autowired private ReportService reportService;
    @Autowired private DatasourceMapper datasourceMapper;

    @BeforeEach
    void setUp() {
        mockSuperAdminLogin();
    }

    @Test
    @DisplayName("同 SQL 报表的脱敏、字典和样式不会污染无后处理报表的缓存结果")
    void postProcessingDoesNotPolluteCachedRawResult() {
        Long datasourceId = createDatasource();
        String uniqueSql = "SELECT '1' AS code, '13800001234' AS phone, 'A' AS grade "
            + "/* cache-isolation-" + System.nanoTime() + " */";
        Long processedReportId = createReport(datasourceId, uniqueSql);
        Long rawReportId = createReport(datasourceId, uniqueSql);

        String dictCode = "cache_isolation_dict_" + System.nanoTime();
        jdbcTemplate.update(
            "INSERT INTO dynamic_dict(code, name, source_type, manual_options, status) "
                + "VALUES (?,?,?,?::jsonb,1)",
            dictCode, "缓存隔离字典", "manual", "[{\"label\":\"已转换\",\"value\":\"1\"}]");
        jdbcTemplate.update(
            "INSERT INTO report_column_dict(report_id, column_name, dict_code, sort_order) "
                + "VALUES (?,?,?,0)",
            processedReportId, "code", dictCode);
        jdbcTemplate.update(
            "INSERT INTO report_column_mask(report_id, column_name, mask_type, sort_order) "
                + "VALUES (?,?,?,0)",
            processedReportId, "phone", "ALL");
        jdbcTemplate.update(
            "INSERT INTO report_column_style(report_id, target_column, condition_json, priority, "
                + "style_json, enabled) VALUES (?,?,?,?,?,true)",
            processedReportId, "grade",
            ExprJson.write(ExprParser.parse("grade = 'A'")), 0, "{\"color\":\"#ff0000\"}");

        ExecuteResponse processed = reportService.execute(
            processedReportId, new ExecuteRequest(), null, null);
        assertThat(processed.getRows()).hasSize(1);
        assertThat(processed.getRows().get(0)).containsExactly("已转换", "******", "A");
        assertThat(processed.getStyleDefs()).hasSize(1);
        assertThat(processed.getCellStyles()).containsOnlyKeys("grade");

        ExecuteResponse raw = reportService.execute(
            rawReportId, new ExecuteRequest(), null, null);
        assertThat(raw.getRows()).hasSize(1);
        assertThat(raw.getRows().get(0)).containsExactly("1", "13800001234", "A");
        assertThat(raw.getStyleDefs()).isNull();
        assertThat(raw.getCellStyles()).isNull();
    }

    private Long createDatasource() {
        Datasource datasource = executablePostgresDatasource(
            "CacheIsolationDS " + System.nanoTime());
        datasourceMapper.insert(datasource);
        return datasource.getId();
    }

    private Long createReport(Long datasourceId, String sql) {
        ReportRequest request = new ReportRequest();
        request.setCode("CACHE_ISOLATION_" + System.nanoTime());
        request.setName("缓存隔离报表");
        request.setIsComposite(false);
        request.setDatasourceId(datasourceId);
        request.setSqlTemplate(sql);
        request.setStatus(1);
        return reportService.create(request);
    }
}
