/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.report.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.customreport.common.contract.ReportAccessReference;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("report_definition")
public class ReportDefinition implements ReportAccessReference {
    @TableId(type = IdType.AUTO)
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
}
