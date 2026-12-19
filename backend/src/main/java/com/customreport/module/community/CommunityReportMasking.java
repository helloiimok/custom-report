/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.community;

import com.customreport.common.BizException;
import com.customreport.common.contract.ReportMaskingService;
import com.customreport.infra.exec.ExecutionResult;
import org.springframework.boot.autoconfigure.condition.ConditionalOnResource;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/** 仅用于经过启动检查、没有增强脱敏存储的社区数据库。 */
public class CommunityReportMasking implements ReportMaskingService {
    @Override
    public ExecutionResult applyMasks(Long reportId, ExecutionResult result) {
        return result;
    }

    @Override
    public List<MaskRule> listMasks(Long reportId) {
        return List.of();
    }

    @Override
    public void replaceMasks(Long reportId, List<MaskRule> masks) {
        if (masks != null && !masks.isEmpty()) {
            throw new BizException(400, "社区版不支持导入带字段脱敏规则的报表");
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnResource(resources = "classpath:META-INF/customreport/community-channel")
    public static class ChannelConfiguration {
        @Bean
        @DependsOnDatabaseInitialization
        ReportMaskingService communityReportMasking(CommunitySchemaBoundary schema) {
            schema.requireAbsent("report_column_mask");
            return new CommunityReportMasking();
        }
    }
}
