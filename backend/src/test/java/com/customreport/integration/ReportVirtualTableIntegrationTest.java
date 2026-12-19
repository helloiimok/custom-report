/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.integration;

import com.customreport.common.BizException;
import com.customreport.infra.datasource.DynamicDataSourceManager;
import com.customreport.module.dataset.dto.DatasetSaveRequest;
import com.customreport.module.dataset.service.DatasetService;
import com.customreport.module.datasource.DatasourceService;
import com.customreport.module.datasource.dto.DatasourceRequest;
import com.customreport.module.report.ReportService;
import com.customreport.module.report.dto.ExecuteRequest;
import com.customreport.module.report.dto.ExecuteResponse;
import com.customreport.module.report.dto.ReportRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * P1 验收: {ds:} 虚拟表 —— 保存闸拒错、执行闸兜底、端到端可执行 (spec §9 验收 1/2/4)。
 */
class ReportVirtualTableIntegrationTest extends AbstractIntegrationTest {

    @Autowired private ReportService reportService;
    @Autowired private DatasetService datasetService;
    @Autowired private DatasourceService datasourceService;
    @Autowired private DynamicDataSourceManager dataSourceManager;

    @Value("${spring.datasource.url}")
    private String datasourceUrl;
    @Value("${spring.datasource.username}")
    private String datasourceUsername;
    @Value("${spring.datasource.password}")
    private String datasourcePassword;

    private Long testDatasourceId;

    @AfterEach
    void evictTestDatasource() {
        if (testDatasourceId != null) {
            dataSourceManager.evict(testDatasourceId);
        }
    }

    private Long createTestDatasource() {
        DatasourceRequest request = new DatasourceRequest();
        request.setName("virtual-table-it-" + System.nanoTime());
        request.setDbType("postgresql");
        request.setJdbcUrl(datasourceUrl);
        request.setUsername(datasourceUsername);
        request.setPassword(datasourcePassword);
        request.setMaxPoolSize(1);
        request.setStatus(1);
        testDatasourceId = datasourceService.create(request);
        return testDatasourceId;
    }

    private void createDataset(Long dsId, String code) {
        DatasetSaveRequest r = new DatasetSaveRequest();
        r.setName("虚拟表测试集");
        r.setCode(code);
        r.setDatasourceId(dsId);
        r.setSqlTemplate("SELECT 1 AS v");
        r.setDescription("virtual table it");
        r.setFields(List.of());
        Long id = datasetService.create(r);
        jdbcTemplate.update("UPDATE report_dataset SET status = 1 WHERE id = ?", id);
    }

    private ReportRequest reportReq(Long dsId, String sql) {
        ReportRequest req = new ReportRequest();
        req.setCode("IT_VT_" + System.nanoTime());
        req.setName("虚拟表报表");
        req.setIsComposite(false);
        req.setDatasourceId(dsId);
        req.setSqlTemplate(sql);
        req.setStatus(1);
        return req;
    }

    @Test
    void rejectsUnknownDatasetRefOnSave() {
        mockSuperAdminLogin();
        Long dsId = createTestDatasource();

        assertThatThrownBy(() -> reportService.create(reportReq(dsId,
                "SELECT a.v FROM {ds:not_exists_code} a")))
            .isInstanceOf(BizException.class)
            .hasMessage("数据集不存在或已禁用: not_exists_code");
    }

    @Test
    void savesAndExecutesValidVirtualTableRef() {
        mockSuperAdminLogin();
        Long dsId = createTestDatasource();
        String code = "VT_OK_" + System.nanoTime();
        createDataset(dsId, code);

        Long reportId = reportService.create(reportReq(dsId,
            "SELECT a.v FROM {ds:" + code + "} a"));

        ExecuteResponse resp = reportService.execute(reportId, new ExecuteRequest(), null, null);
        assertThat(resp).isNotNull();
        // 库中原样保存含 {ds:} 的用户 SQL (spec §5.1 保存期只校验不落展开结果)
        assertThat(jdbcTemplate.queryForObject(
            "SELECT sql_template FROM report_definition WHERE id = ?", String.class, reportId))
            .contains("{ds:");
    }

    @Test
    void executeFailsWhenDatasetDisabledAfterSave() {
        mockSuperAdminLogin();
        Long dsId = createTestDatasource();
        String code = "VT_DIS_" + System.nanoTime();
        createDataset(dsId, code);

        Long reportId = reportService.create(reportReq(dsId,
            "SELECT a.v FROM {ds:" + code + "} a"));
        // 保存后数据集被禁用 → 执行期第二道闸必须报错 (Review Focus 4)
        jdbcTemplate.update("UPDATE report_dataset SET status = 0 WHERE id = ?",
            jdbcTemplate.queryForObject("SELECT id FROM report_dataset WHERE code = ?", Long.class, code));

        assertThatThrownBy(() -> reportService.execute(reportId, new ExecuteRequest(), null, null))
            .isInstanceOf(BizException.class)
            .hasMessage("数据集不存在或已禁用: " + code);
    }
}
