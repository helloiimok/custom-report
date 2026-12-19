/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.report.dto;

import com.customreport.module.report.entity.ReportParam;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.List;

@Data
public class ReportRequest {
    private Long id;
    private Long categoryId;
    private Long datasourceId;  // 非合订必填（service 校验）
    private String code;
    @NotBlank(message = "名称不能为空")
    private String name;
    private String description;
    private Boolean isComposite = false;
    private Long datasetId;
    private List<Long> metricIds;
    private String sqlTemplate;
    private Integer status = 1;
    private List<ReportParam> params;
    private List<Long> subReportIds;
}



