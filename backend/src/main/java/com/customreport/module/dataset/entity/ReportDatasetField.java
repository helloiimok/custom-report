/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dataset.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("report_dataset_field")
public class ReportDatasetField {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long datasetId;
    private String fieldName;
    private String fieldLabel;
    private String fieldType;
    private Boolean isDimension;
    private Boolean isMeasure;
    private Boolean isFilterable;
    private String maskRule;
    private Integer sortOrder;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
