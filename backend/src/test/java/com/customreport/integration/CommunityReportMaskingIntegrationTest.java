/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.integration;

import com.customreport.common.BizException;
import com.customreport.common.contract.ReportMaskingService;
import com.customreport.common.contract.ReportMaskingService.MaskRule;
import com.customreport.module.community.CommunityReportMasking;
import com.customreport.module.community.CommunitySchemaBoundary;
import com.customreport.module.report.ReportService;
import com.customreport.module.report.dto.ReportExportDefinition;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Import(CommunityReportMaskingIntegrationTest.MaskingWiring.class)
class CommunityReportMaskingIntegrationTest extends AbstractIntegrationTest {
    @Autowired private ReportService reports;
    @Autowired private PlatformTransactionManager transactions;

    @Test
    void candidateRefusesDatabaseWithLegacyMaskStorage() {
        candidateContext().run(context -> assertThat(context.getStartupFailure())
                .hasRootCauseInstanceOf(IllegalStateException.class)
                .hasStackTraceContaining("report_column_mask"));
    }

    @Test
    void candidateWiresReportMaskingWithoutRequiringExtendedStorage() {
        jdbcTemplate.execute("DROP TABLE report_column_mask");
        candidateContext().run(context -> assertThat(context).hasSingleBean(ReportMaskingService.class));
    }

    @Test
    void maskedDefinitionCannotOverwriteExistingReport() {
        jdbcTemplate.execute("DROP TABLE report_column_mask");
        mockSuperAdminLogin();
        var definition = new ReportExportDefinition();
        definition.setName("原报表");
        definition.setCode("community-mask-import");
        definition.setIsComposite(false);
        definition.setStatus(1);
        definition.setSqlTemplate("SELECT 1 AS fixture");
        long reportId = (Long) reports.importDefinition(definition).get("reportId");
        assertThat(reports.exportDefinition(reportId).getMasks()).isEmpty();

        definition.setName("不能写入的报表");
        definition.setMasks(List.of(new MaskRule("fixture", "ALL", null, 0)));
        var nested = new TransactionTemplate(transactions);
        nested.setPropagationBehavior(TransactionDefinition.PROPAGATION_NESTED);
        assertThatThrownBy(() -> nested.execute(status -> reports.importDefinition(definition)))
                .isInstanceOfSatisfying(BizException.class, error -> assertThat(error.getCode()).isEqualTo(400));
        assertThat(reports.exportDefinition(reportId).getName()).isEqualTo("原报表");
    }

    private ApplicationContextRunner candidateContext() {
        return new ApplicationContextRunner()
                .withInitializer(context -> context.addProtocolResolver((path, loader) ->
                        path.equals("classpath:META-INF/customreport/community-channel")
                                ? new ByteArrayResource(new byte[0]) : null))
                .withBean(JdbcTemplate.class, () -> jdbcTemplate)
                .withUserConfiguration(CommunitySchemaBoundary.class, CommunityReportMasking.ChannelConfiguration.class);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class MaskingWiring {
        @Bean
        @Primary
        ReportMaskingService communityReportMaskingForIntegrationTest() {
            return new CommunityReportMasking();
        }
    }
}
