/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.integration;

import com.customreport.module.dataset.dto.DatasetSaveRequest;
import com.customreport.module.dataset.service.DatasetService;
import com.customreport.module.datasource.entity.Datasource;
import com.customreport.module.datasource.mapper.DatasourceMapper;
import com.customreport.module.report.ReportService;
import com.customreport.module.report.dto.ExecuteRequest;
import com.customreport.module.report.dto.ExecuteResponse;
import com.customreport.module.report.dto.ReportRequest;
import com.customreport.module.report.mapper.ReportDefinitionMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 特征保护: 数据集模式报表交互执行 —— 重构 ReportService 执行链前后行为不变。
 * Ruling(task3): 数据源自建（库内无种子行, 且 passwordEnc 需为 crypto 密文才能通过
 * DynamicDataSourceManager 解密建连）, 不依赖预置行。
 */
class ReportDatasetExecuteIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private ReportService reportService;
    @Autowired
    private ReportDefinitionMapper reportMapper;
    @Autowired
    private DatasetService datasetService;
    @Autowired
    private DatasourceMapper datasourceMapper;
    /** 自建可执行数据源: 指向测试 PG 容器, 密码以 CryptoUtil 密文存储 */
    private Long createExecutableDatasource() {
        Datasource ds = executablePostgresDatasource("ExecTestDS " + System.nanoTime());
        datasourceMapper.insert(ds);
        return ds.getId();
    }

    @Test
    void datasetModeReportExecutesInteractively() {
        mockSuperAdminLogin();
        Long dsId = createExecutableDatasource();

        DatasetSaveRequest dsReq = new DatasetSaveRequest();
        dsReq.setName("执行特征测试集");
        dsReq.setCode("IT_EXEC_" + System.nanoTime());
        dsReq.setDatasourceId(dsId);
        dsReq.setSqlTemplate("SELECT 1 AS v");
        dsReq.setDescription("exec characterization");
        dsReq.setFields(List.of());
        Long datasetId = datasetService.create(dsReq);
        jdbcTemplate.update("UPDATE report_dataset SET status = 1 WHERE id = ?", datasetId);

        ReportRequest req = new ReportRequest();
        req.setCode("IT_DS_EXEC_" + System.nanoTime());
        req.setName("数据集模式执行特征报表");
        req.setIsComposite(false);
        req.setDatasetId(datasetId);
        req.setSqlTemplate("");
        req.setStatus(1);
        Long reportId = reportService.create(req);

        ExecuteResponse resp = reportService.execute(reportId, new ExecuteRequest(), null, null);

        assertThat(resp).isNotNull();
        assertThat(reportMapper.selectById(reportId).getDatasetId()).isEqualTo(datasetId);
    }
}
