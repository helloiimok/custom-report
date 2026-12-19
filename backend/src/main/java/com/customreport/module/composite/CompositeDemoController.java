/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.composite;

import com.customreport.common.R;
import com.customreport.module.composite.dto.SubReportRef;
import com.customreport.module.datasource.DatasourceService;
import com.customreport.module.datasource.dto.DatasourceRequest;
import com.customreport.module.datasource.entity.Datasource;
import com.customreport.module.datasource.mapper.DatasourceMapper;
import com.customreport.module.report.entity.ReportDefinition;
import com.customreport.module.report.entity.ReportParam;
import com.customreport.module.report.mapper.ReportDefinitionMapper;
import com.customreport.module.report.mapper.ReportParamMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.customreport.infra.datasource.DynamicDataSourceManager;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.context.annotation.Profile;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.prepost.PreAuthorize;

import java.time.LocalDateTime;
import java.util.*;

@Slf4j
@RestController
@RequestMapping("/api/demo/composite")
@Profile("dev")
@RequiredArgsConstructor
@Tag(name = "组合报表示例", description = "初始化组合报表示例数据 (演示用)")
public class CompositeDemoController {

    private final DynamicDataSourceManager dynamicDataSourceManager;
    private final DatasourceMapper datasourceMapper;
    private final DatasourceService datasourceService;
    private final ReportDefinitionMapper reportMapper;
    private final ReportParamMapper paramMapper;
    private final CompositeReportService compositeService;

    @Value("${app.composite-demo.jdbc-url}")
    private String demoJdbcUrl;

    @Value("${app.composite-demo.username}")
    private String demoUsername;

    @Value("${app.composite-demo.password}")
    private String demoPassword;

    @PostMapping("/init")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "初始化示例数据", description = "创建测试表+数据+数据源+3个子报表+1个合订报表, 幂等可重复调用")
    public R<Map<String, Object>> init() {
        Map<String, Object> result = new LinkedHashMap<>();
        Long datasourceId = ensureDatasource();
        result.put("datasourceId", datasourceId);
        JdbcTemplate demoJdbcTemplate = new JdbcTemplate(dynamicDataSourceManager.get(datasourceId));
        createDemoTables(demoJdbcTemplate);
        Long[] subIds = ensureSubReports(datasourceId);
        Long compositeId = ensureCompositeReport(subIds);
        result.put("subReportIds", Arrays.asList(subIds));
        result.put("compositeReportId", compositeId);
        result.put("url", "/reports/execute/" + compositeId);
        log.info("组合报表示例初始化完成: compositeReportId={}", compositeId);
        return R.ok(result);
    }

    private Long ensureDatasource() {
        Datasource existing = datasourceMapper.selectOne(
            new LambdaQueryWrapper<Datasource>().eq(Datasource::getName, "本地示例库"));
        if (existing != null) return existing.getId();

        DatasourceRequest req = new DatasourceRequest();
        req.setName("本地示例库");
        req.setDbType("postgresql");
        req.setJdbcUrl(demoJdbcUrl);
        req.setUsername(demoUsername);
        req.setPassword(demoPassword);
        return datasourceService.create(req);
    }

    private void createDemoTables(JdbcTemplate jdbcTemplate) {
        jdbcTemplate.execute("DROP TABLE IF EXISTS demo_low_insurance");
        jdbcTemplate.execute("DROP TABLE IF EXISTS demo_temp_relief");
        jdbcTemplate.execute("DROP TABLE IF EXISTS demo_poverty_monitor");
        jdbcTemplate.execute("CREATE TABLE demo_low_insurance (region_code BIGINT, region_name VARCHAR(50), household_count INT, total_amount DECIMAL(14,2))");
        jdbcTemplate.execute("CREATE TABLE demo_temp_relief (region_code BIGINT, region_name VARCHAR(50), person_count INT, total_amount DECIMAL(14,2))");
        jdbcTemplate.execute("CREATE TABLE demo_poverty_monitor (region_code BIGINT, region_name VARCHAR(50), risk_level VARCHAR(10), household_count INT, total_amount DECIMAL(14,2))");

        if (jdbcTemplate.queryForObject("SELECT COUNT(*) FROM demo_low_insurance", Integer.class) == 0) {
            jdbcTemplate.batchUpdate(
                "INSERT INTO demo_low_insurance VALUES ('360000','江西省',12500,45000000.00)",
                "INSERT INTO demo_low_insurance VALUES ('361000','抚州市',3200,11500000.00)",
                "INSERT INTO demo_low_insurance VALUES ('361100','上饶市',4100,14800000.00)",
                "INSERT INTO demo_low_insurance VALUES ('361200','赣州市',5800,21000000.00)"
            );
        }
        if (jdbcTemplate.queryForObject("SELECT COUNT(*) FROM demo_temp_relief", Integer.class) == 0) {
            jdbcTemplate.batchUpdate(
                "INSERT INTO demo_temp_relief VALUES ('360000','江西省',8900,12500000.00)",
                "INSERT INTO demo_temp_relief VALUES ('361000','抚州市',2100,3200000.00)",
                "INSERT INTO demo_temp_relief VALUES ('361100','上饶市',2800,4100000.00)",
                "INSERT INTO demo_temp_relief VALUES ('361200','赣州市',3500,4800000.00)"
            );
        }
        if (jdbcTemplate.queryForObject("SELECT COUNT(*) FROM demo_poverty_monitor", Integer.class) == 0) {
            jdbcTemplate.batchUpdate(
                "INSERT INTO demo_poverty_monitor VALUES ('360000','江西省','高',125,4500000.00)",
                "INSERT INTO demo_poverty_monitor VALUES ('360000','江西省','中',380,9200000.00)",
                "INSERT INTO demo_poverty_monitor VALUES ('360000','江西省','低',1200,18500000.00)",
                "INSERT INTO demo_poverty_monitor VALUES ('361000','抚州市','高',32,1180000.00)",
                "INSERT INTO demo_poverty_monitor VALUES ('361000','抚州市','中',95,2300000.00)",
                "INSERT INTO demo_poverty_monitor VALUES ('361000','抚州市','低',310,5200000.00)"
            );
        }
    }

    private Long[] ensureSubReports(Long datasourceId) {
        Long r1 = ensureReport("demo_low_insurance", "低保发放汇总(示例)",
            "SELECT region_name AS 地区, household_count AS 户数, total_amount AS 金额 FROM demo_low_insurance WHERE region_code = #{regionCode} ORDER BY household_count DESC",
            datasourceId);
        Long r2 = ensureReport("demo_temp_relief", "临时救助统计(示例)",
            "SELECT region_name AS 地区, person_count AS 救助人次, total_amount AS 金额 FROM demo_temp_relief WHERE region_code = #{regionCode} ORDER BY person_count DESC",
            datasourceId);
        Long r3 = ensureReport("demo_poverty_monitor", "防贫监测预警(示例)",
            "SELECT risk_level AS 风险等级, household_count AS 户数, total_amount AS 金额 FROM demo_poverty_monitor WHERE region_code = #{regionCode} ORDER BY household_count DESC",
            datasourceId);
        return new Long[]{r1, r2, r3};
    }

    private Long ensureReport(String code, String name, String sql, Long datasourceId) {
        ReportDefinition existing = reportMapper.selectOne(
            new LambdaQueryWrapper<ReportDefinition>().eq(ReportDefinition::getCode, code));
        if (existing != null) {
            existing.setName(name);
            existing.setSqlTemplate(sql);
            existing.setDatasourceId(datasourceId);
            existing.setUpdatedAt(LocalDateTime.now());
            reportMapper.updateById(existing);
            paramMapper.deleteByReportId(existing.getId());
            ensureParam(existing.getId());
            return existing.getId();
        }
        ReportDefinition d = new ReportDefinition();
        d.setCode(code);
        d.setName(name);
        d.setSqlTemplate(sql);
        d.setDatasourceId(datasourceId);
        d.setIsComposite(false);
        d.setStatus(1);
        d.setCreatorId(1L);
        d.setCreatedAt(LocalDateTime.now());
        d.setUpdatedAt(LocalDateTime.now());
        reportMapper.insert(d);
        ensureParam(d.getId());
        return d.getId();
    }

    private void ensureParam(Long reportId) {
        ReportParam p = new ReportParam();
        p.setReportId(reportId);
        p.setParamName("regionCode");
        p.setParamLabel("行政区划编码");
        p.setParamType("string");
        p.setIsRequired(true);
        p.setDefaultValue("360000");
        p.setSortOrder(0);
        paramMapper.insert(p);
    }

    private Long ensureCompositeReport(Long[] subIds) {
        ReportDefinition existing = reportMapper.selectOne(
            new LambdaQueryWrapper<ReportDefinition>().eq(ReportDefinition::getCode, "demo_composite_monthly"));
        Long compositeId;
        if (existing != null) {
            compositeId = existing.getId();
            existing.setName("民生运行月报(合订示例)");
            existing.setUpdatedAt(LocalDateTime.now());
            reportMapper.updateById(existing);
        } else {
            ReportDefinition d = new ReportDefinition();
            d.setCode("demo_composite_monthly");
            d.setName("民生运行月报(合订示例)");
            d.setIsComposite(true);
            d.setStatus(1);
            d.setCreatorId(1L);
            d.setCreatedAt(LocalDateTime.now());
            d.setUpdatedAt(LocalDateTime.now());
            reportMapper.insert(d);
            compositeId = d.getId();
        }
        List<Long> idList = new ArrayList<>();
        for (Long id : subIds) idList.add(id);
        compositeService.setSubReports(compositeId, idList);
        return compositeId;
    }
}
