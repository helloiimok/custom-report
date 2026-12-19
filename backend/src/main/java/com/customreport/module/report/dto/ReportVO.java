/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.report.dto;

import com.customreport.common.contract.CompositeSubReportRef;
import com.customreport.module.report.entity.ReportParam;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
public class ReportVO {
    private Long id;
    private Long categoryId;
    private Long datasourceId;
    private String code;
    private String name;
    private String description;
    private Boolean isComposite;
    private Long datasetId;
    private String metricIds;
    private String sqlTemplate;
    private Integer status;
    private Long creatorId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private List<ReportParam> params;
    private List<CompositeSubReportRef> subReports;
}

