/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.integration;

import com.customreport.common.contract.ReportScheduleLifecycleService;
import com.customreport.common.contract.ReportVersionLifecycleService;
import com.customreport.module.community.CommunityReportLifecycleConfiguration;
import com.customreport.module.community.CommunitySchemaBoundary;
import com.customreport.module.report.ReportService;
import com.customreport.module.report.dto.ReportExportDefinition;
import com.customreport.module.report.dto.ReportRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

@Import(CommunityReportLifecycleIntegrationTest.LifecycleWiring.class)
class CommunityReportLifecycleIntegrationTest extends AbstractIntegrationTest {
    @Autowired private ReportService reports;

    @Test
    void candidateRejectsExtendedScheduleStorage() {
        jdbcTemplate.execute("DROP TABLE report_version");
        candidateContext().run(context -> assertThat(context.getStartupFailure())
                .hasStackTraceContaining("report_schedule"));
    }

    @Test
    void candidateWiresLifecycleWithoutScheduleStorage() {
        dropScheduleTables();
        jdbcTemplate.execute("DROP TABLE report_version");
        candidateContext().run(context -> assertThat(context).hasSingleBean(ReportScheduleLifecycleService.class));
    }

    @Test
    void basicReportDeletionWorksWithoutScheduleTables() {
        dropScheduleTables();
        mockSuperAdminLogin();
        var definition = new ReportExportDefinition();
        definition.setName("基础报表");
        definition.setCode("community-lifecycle");
        definition.setIsComposite(false);
        definition.setStatus(1);
        definition.setSqlTemplate("SELECT 1 AS fixture");
        long reportId = (Long) reports.importDefinition(definition).get("reportId");

        reports.delete(reportId);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM report_definition WHERE id = ?", Long.class, reportId)).isZero();
    }

    @Test
    void candidateRejectsExtendedVersionStorage() {
        dropScheduleTables();
        candidateContext().run(context -> assertThat(context.getStartupFailure())
                .hasStackTraceContaining("report_version"));
    }

    @Test
    void basicReportUpdateWorksWithoutVersionHistory() {
        dropScheduleTables();
        jdbcTemplate.execute("DROP TABLE report_version");
        candidateContext().run(context -> assertThat(context).hasSingleBean(ReportVersionLifecycleService.class));
        mockSuperAdminLogin();
        long datasourceId = jdbcTemplate.queryForObject("""
                INSERT INTO datasource (name, db_type, jdbc_url, username, password_enc, status, tenant_id)
                VALUES ('社区版本测试', 'postgresql', 'jdbc:postgresql://localhost/unused', 'fixture', 'fixture', 1, 1)
                RETURNING id
                """, Long.class);
        var request = new ReportRequest();
        request.setDatasourceId(datasourceId);
        request.setName("原报表");
        request.setCode("community-version");
        request.setStatus(1);
        request.setSqlTemplate("SELECT 1 AS fixture");
        long reportId = reports.create(request);
        request.setId(reportId);
        request.setSqlTemplate("SELECT 2 AS fixture");
        reports.update(request);
        assertThat(reports.exportDefinition(reportId).getSqlTemplate()).isEqualTo("SELECT 2 AS fixture");
    }

    private void dropScheduleTables() {
        jdbcTemplate.execute("DROP TABLE report_schedule_log, report_schedule");
    }

    private ApplicationContextRunner candidateContext() {
        return new ApplicationContextRunner()
                .withInitializer(context -> context.addProtocolResolver((path, loader) ->
                        path.equals("classpath:META-INF/customreport/community-channel")
                                ? new ByteArrayResource(new byte[0]) : null))
                .withBean(JdbcTemplate.class, () -> jdbcTemplate)
                .withUserConfiguration(CommunitySchemaBoundary.class, CommunityReportLifecycleConfiguration.class);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class LifecycleWiring {
        @Bean
        @Primary
        ReportScheduleLifecycleService communityScheduleForTest(JdbcTemplate jdbc) {
            return reportId -> new CommunityReportLifecycleConfiguration()
                    .communityScheduleLifecycle(new CommunitySchemaBoundary(jdbc))
                    .deleteSchedulesForReport(reportId);
        }

        @Bean
        @Primary
        ReportVersionLifecycleService communityVersionsForTest(JdbcTemplate jdbc) {
            return (reportId, type, summary) -> new CommunityReportLifecycleConfiguration()
                    .communityVersionLifecycle(new CommunitySchemaBoundary(jdbc))
                    .createSnapshot(reportId, type, summary);
        }
    }
}
