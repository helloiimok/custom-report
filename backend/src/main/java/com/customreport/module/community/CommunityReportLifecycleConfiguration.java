/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.community;

import com.customreport.common.contract.ReportScheduleLifecycleService;
import com.customreport.common.contract.ReportVersionLifecycleService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnResource;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@ConditionalOnResource(resources = "classpath:META-INF/customreport/community-channel")
public class CommunityReportLifecycleConfiguration {
    @Bean
    @DependsOnDatabaseInitialization
    public ReportScheduleLifecycleService communityScheduleLifecycle(CommunitySchemaBoundary schema) {
        schema.requireAbsent("report_schedule", "report_schedule_log");
        return reportId -> 0;
    }

    @Bean
    @DependsOnDatabaseInitialization
    public ReportVersionLifecycleService communityVersionLifecycle(CommunitySchemaBoundary schema) {
        schema.requireAbsent("report_version");
        // 社区基础编辑不生成依赖增强存储的历史快照。
        return (reportId, changeType, changeSummary) -> {};
    }
}
