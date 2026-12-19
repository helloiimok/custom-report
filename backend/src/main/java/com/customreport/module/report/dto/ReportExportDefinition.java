/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.report.dto;

import com.customreport.common.contract.ReportMaskingService.MaskRule;
import com.customreport.module.report.entity.ReportParam;
import lombok.Data;

import java.util.List;

/**
 * 报表定义导入导出 DTO
 * 包含报表基本信息 + 参数 + 脱敏规则 + 合订子报表
 */
@Data
public class ReportExportDefinition {
    private Long categoryId;
    private Long datasourceId;
    private String code;
    private String name;
    private String description;
    private Boolean isComposite;
    private String sqlTemplate;
    private Integer status;
    private List<ReportParam> params;
    private List<MaskRule> masks;
    private List<Long> subReportIds;
}