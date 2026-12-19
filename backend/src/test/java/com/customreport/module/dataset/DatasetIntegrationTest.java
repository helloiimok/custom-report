/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dataset;

import com.customreport.common.BizException;
import com.customreport.common.CryptoUtil;
import com.customreport.integration.AbstractIntegrationTest;
import com.customreport.module.dataset.dto.DatasetFieldRequest;
import com.customreport.module.dataset.dto.DatasetSaveRequest;
import com.customreport.module.dataset.dto.DatasetVO;
import com.customreport.module.dataset.dto.MetricSaveRequest;
import com.customreport.module.dataset.dto.MetricVO;
import com.customreport.module.dataset.service.DatasetService;
import com.customreport.module.dataset.service.MetricService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DatasetIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private DatasetService datasetService;

    @Autowired
    private MetricService metricService;

    @Autowired
    private CryptoUtil crypto;

    @Test
    void shouldCreateDatasetWithFieldsAndMetric() {
        mockSuperAdminLogin();
        Long datasetId = datasetService.create(datasetRequest("DATASET_IT_" + System.nanoTime()));

        DatasetVO dataset = datasetService.get(datasetId);
        assertThat(dataset.getName()).isEqualTo("Dataset 集成测试");
        assertThat(dataset.getFields()).hasSize(2);
        assertThat(dataset.getFields().get(0).getFieldName()).isEqualTo("region_code");

        MetricSaveRequest metricRequest = new MetricSaveRequest();
        metricRequest.setDatasetId(datasetId);
        metricRequest.setName("总金额");
        metricRequest.setCode("METRIC_TOTAL_AMOUNT_" + System.nanoTime());
        metricRequest.setExpression("SUM(total_amount)");
        metricRequest.setAggregation("sum");
        metricRequest.setFormatPattern("#,##0.00");

        Long metricId = metricService.create(metricRequest);
        MetricVO metric = metricService.get(metricId);
        assertThat(metric.getDatasetId()).isEqualTo(datasetId);
        assertThat(metric.getDatasetName()).isEqualTo("Dataset 集成测试");
        assertThat(metric.getExpression()).isEqualTo("SUM(total_amount)");

        assertThatThrownBy(() -> datasetService.delete(datasetId))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("指标引用");

        metricService.delete(metricId);
        datasetService.delete(datasetId);
    }

    @Test
    void shouldRejectUnsafeDatasetSqlAndMetricExpression() {
        mockSuperAdminLogin();
        DatasetSaveRequest dataset = datasetRequest("DATASET_INVALID_" + System.nanoTime());
        dataset.setSqlTemplate("DELETE FROM demo_table");

        assertThatThrownBy(() -> datasetService.create(dataset))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("SELECT");

        Long datasetId = datasetService.create(datasetRequest("DATASET_METRIC_INVALID_" + System.nanoTime()));
        MetricSaveRequest metric = new MetricSaveRequest();
        metric.setDatasetId(datasetId);
        metric.setName("危险指标");
        metric.setCode("METRIC_INVALID_" + System.nanoTime());
        metric.setExpression("SUM(amount); DROP TABLE users");

        assertThatThrownBy(() -> metricService.create(metric))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("不允许");
    }

    private DatasetSaveRequest datasetRequest(String code) {
        Long datasourceId = createDatasource();
        DatasetSaveRequest request = new DatasetSaveRequest();
        request.setName("Dataset 集成测试");
        request.setCode(code);
        request.setDatasourceId(datasourceId);
        request.setSqlTemplate("SELECT region_code, total_amount FROM demo_table");
        request.setDescription("dataset integration");
        request.setFields(List.of(field("region_code", "地区编码", "string", true, false),
            field("total_amount", "金额", "number", false, true)));
        return request;
    }

    private Long createDatasource() {
        jdbcTemplate.update("""
                INSERT INTO datasource
                    (name, db_type, jdbc_url, username, password_enc, driver_class,
                     max_pool_size, status)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """,
            "dataset-it-ds-" + System.nanoTime(),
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

    private DatasetFieldRequest field(String name, String label, String type,
                                      boolean dimension, boolean measure) {
        DatasetFieldRequest field = new DatasetFieldRequest();
        field.setFieldName(name);
        field.setFieldLabel(label);
        field.setFieldType(type);
        field.setIsDimension(dimension);
        field.setIsMeasure(measure);
        field.setIsFilterable(true);
        return field;
    }

    @Test
    void shouldRejectNestedVirtualTableRefInDatasetSql() {
        mockSuperAdminLogin();
        DatasetSaveRequest dataset = datasetRequest("DATASET_NESTED_" + System.nanoTime());
        dataset.setSqlTemplate("SELECT * FROM {ds:other_dataset} a");

        assertThatThrownBy(() -> datasetService.create(dataset))
            .isInstanceOf(BizException.class)
            .hasMessage("数据集[" + dataset.getName() + "]的SQL不允许嵌套引用虚拟表");
    }
}
