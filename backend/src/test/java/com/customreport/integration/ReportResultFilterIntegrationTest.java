/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.integration;

import com.customreport.common.BizException;
import com.customreport.module.datasource.entity.Datasource;
import com.customreport.module.datasource.mapper.DatasourceMapper;
import com.customreport.module.report.ReportService;
import com.customreport.module.report.dto.ExecuteRequest;
import com.customreport.module.report.dto.ExecuteResponse;
import com.customreport.module.report.dto.FilterCondition;
import com.customreport.module.report.dto.ReportRequest;
import com.customreport.module.report.entity.ReportDefinition;
import com.customreport.module.report.mapper.ReportDefinitionMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 集成测试: 报表结果集用户自定义二次筛选 (任务 add-custom-result-filter 2.2/2.3/2.4)
 *
 * <p>被测报告 SQL: {@code SELECT n AS id, 'name_' || n AS name FROM generate_series(1,5) AS n}
 * <br>输出 5 行: (1,name_1)..(5,name_5),列名 {@code id, name}
 *
 * <p>每次执行都重跑 SQL,过滤效果可观察 (first 执行拿列白名单,second 执行带 WHERE)
 */
class ReportResultFilterIntegrationTest extends AbstractIntegrationTest {

    @Autowired private ReportService reportService;
    @Autowired private ReportDefinitionMapper reportMapper;
    @Autowired private DatasourceMapper datasourceMapper;

    private Long reportId;

    @BeforeEach
    void setUp() {
        mockSuperAdminLogin();
        Long dsId = createExecutableDatasource();
        reportId = createFilterTestReport(dsId);
    }

    private Long createExecutableDatasource() {
        Datasource ds = executablePostgresDatasource("FilterTestDS " + System.nanoTime());
        datasourceMapper.insert(ds);
        return ds.getId();
    }

    private Long createFilterTestReport(Long dsId) {
        ReportRequest req = new ReportRequest();
        req.setCode("FILTER_TEST_" + System.nanoTime());
        req.setName("筛选测试报表");
        req.setIsComposite(false);
        req.setDatasourceId(dsId);
        req.setSqlTemplate("SELECT * FROM (SELECT n AS id, 'name_' || n AS name FROM generate_series(1,5) AS n) t");
        req.setStatus(1);
        return reportService.create(req);
    }

    private FilterCondition cond(String field, String op, String value) {
        FilterCondition c = new FilterCondition();
        c.setField(field);
        c.setOp(op);
        c.setValue(value);
        return c;
    }

    /** 任务 2.3 主路径: 单条等值过滤应显著减少行数 */
    @Test
    void validFilterReducesRows() {
        ExecuteResponse baseline = reportService.execute(reportId, new ExecuteRequest(), null, null);
        assertThat(baseline.getRows()).hasSize(5);

        ExecuteRequest req = new ExecuteRequest();
        req.setFilters(List.of(cond("id", "=", "3")));
        ExecuteResponse filtered = reportService.execute(reportId, req, null, null);

        assertThat(filtered.getRows()).hasSize(1);
        assertThat(filtered.getRows().get(0)).containsExactly(3, "name_3");
        assertThat(filtered.getTotal()).isEqualTo(1);
    }

    /** 任务 2.2: 非白名单字段应被拒绝 (400) */
    @Test
    void badFieldReturns400() {
        ExecuteRequest req = new ExecuteRequest();
        req.setFilters(List.of(cond("secret_column", "=", "anything")));
        assertThatThrownBy(() -> reportService.execute(reportId, req, null, null))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("secret_column")
            .hasMessageContaining("id")
            .hasMessageContaining("name");
    }

    /** 任务 2.4: SQL 注入 payload 必须被参数化中和,作为字面量参与匹配,不破坏 schema */
    @Test
    void sqlInjectionNeutralized() {
        ExecuteRequest req = new ExecuteRequest();
        // 经典注入尝试: 关闭引号、注入 DROP TABLE、用注释断尾
        req.setFilters(List.of(cond("name", "=", "'; DROP TABLE report_definition; --")));
        ExecuteResponse resp = reportService.execute(reportId, req, null, null);
        // 字面字符串 name 列无匹配 -> 0 行,但表依然存在(下文断言)
        assertThat(resp.getRows()).isEmpty();
        // 验证 schema 未被破坏
        ReportDefinition stillThere = reportMapper.selectById(reportId);
        assertThat(stillThere).isNotNull();
        assertThat(stillThere.getName()).isEqualTo("筛选测试报表");
    }

    /** 多条件 + AND: 应只保留同时满足的行 */
    @Test
    void multipleConditionsJoinedByAnd() {
        ExecuteRequest req = new ExecuteRequest();
        req.setFilterLogic("AND");
        req.setFilters(List.of(
            cond("id", ">", "2"),
            cond("name", "LIKE", "name_4")
        ));
        ExecuteResponse resp = reportService.execute(reportId, req, null, null);
        assertThat(resp.getRows()).hasSize(1);
        assertThat(resp.getRows().get(0)).containsExactly(4, "name_4");
    }

    /** 多条件 + OR: 应保留任一满足的行 */
    @Test
    void multipleConditionsJoinedByOr() {
        ExecuteRequest req = new ExecuteRequest();
        req.setFilterLogic("OR");
        req.setFilters(List.of(
            cond("id", "=", "1"),
            cond("id", "=", "5")
        ));
        ExecuteResponse resp = reportService.execute(reportId, req, null, null);
        assertThat(resp.getRows()).hasSize(2);
    }

    /** LIKE 自动包 %: value=name_2 -> %name_2% -> 仅匹配 name_2 一行 */
    @Test
    void likeAutoWrapsPercent() {
        ExecuteRequest req = new ExecuteRequest();
        req.setFilters(List.of(cond("name", "LIKE", "_3")));
        ExecuteResponse resp = reportService.execute(reportId, req, null, null);
        // %_3% -> %name_3% -> 单行
        assertThat(resp.getRows()).hasSize(1);
        assertThat(resp.getRows().get(0)).containsExactly(3, "name_3");
    }

    /** IN 操作符: 多行文本换行拆分 */
    @Test
    void inOperatorSplitsOnNewlines() {
        ExecuteRequest req = new ExecuteRequest();
        req.setFilters(List.of(cond("id", "IN", "1\n3\n5")));
        ExecuteResponse resp = reportService.execute(reportId, req, null, null);
        assertThat(resp.getRows()).hasSize(3);
    }

    /** 边界: filters=空列表与 legacy 行为一致 */
    @Test
    void emptyFiltersBehavesLikeLegacy() {
        ExecuteRequest req = new ExecuteRequest();
        req.setFilters(List.of());  // 空列表 -> legacy 路径
        ExecuteResponse resp = reportService.execute(reportId, req, null, null);
        assertThat(resp.getRows()).hasSize(5);
    }

    /**
     * 字典反查: 库里存 '1'/'2', 页面显示"男"/"女"。
     * 用户按显示值筛选 ("性别 = 女") 必须被反查回存储值 ('2') 才能命中;
     * 直接输入原始存储值 ('2') 也应命中 (label 未精确命中 -> 原样下推)。
     */
    @Test
    void dictLabelFilterMapsBackToStorageValue() {
        String dictCode = "tg_" + System.nanoTime();
        jdbcTemplate.update(
            "INSERT INTO dynamic_dict(code, name, source_type, manual_options, status) VALUES (?,?,?,?::jsonb,1)",
            dictCode, "测试性别", "manual",
            "[{\"label\":\"男\",\"value\":\"1\"},{\"label\":\"女\",\"value\":\"2\"}]");

        Long dsId = createExecutableDatasource();
        ReportRequest dictReq = new ReportRequest();
        dictReq.setCode("DICT_TEST_" + System.nanoTime());
        dictReq.setName("字典反查测试报表");
        dictReq.setIsComposite(false);
        dictReq.setDatasourceId(dsId);
        // id 1,3,5 -> gender_code='1'(男); id 2,4 -> gender_code='2'(女)
        dictReq.setSqlTemplate("SELECT * FROM (SELECT n AS id, "
            + "CASE WHEN n % 2 = 0 THEN '2' ELSE '1' END AS gender_code "
            + "FROM generate_series(1,5) AS n) t");
        dictReq.setStatus(1);
        Long dictReportId = reportService.create(dictReq);

        jdbcTemplate.update(
            "INSERT INTO report_column_dict(report_id, column_name, dict_code, sort_order) VALUES (?,?,?,0)",
            dictReportId, "gender_code", dictCode);

        // 1) 按显示值"女"筛选 -> 反查 '2' -> id 2,4
        ExecuteRequest byLabel = new ExecuteRequest();
        byLabel.setFilters(List.of(cond("gender_code", "=", "女")));
        ExecuteResponse respLabel = reportService.execute(dictReportId, byLabel, null, null);
        assertThat(respLabel.getRows()).hasSize(2);
        assertThat(respLabel.getRows().stream().map(r -> r.get(0)))
            .containsExactlyInAnyOrder(2, 4);

        // 2) 直接输入原始存储值 '2' -> label 未命中 -> 原样下推 -> 同样 id 2,4
        ExecuteRequest byRaw = new ExecuteRequest();
        byRaw.setFilters(List.of(cond("gender_code", "=", "2")));
        ExecuteResponse respRaw = reportService.execute(dictReportId, byRaw, null, null);
        assertThat(respRaw.getRows()).hasSize(2);
        assertThat(respRaw.getRows().stream().map(r -> r.get(0)))
            .containsExactlyInAnyOrder(2, 4);
    }
}
