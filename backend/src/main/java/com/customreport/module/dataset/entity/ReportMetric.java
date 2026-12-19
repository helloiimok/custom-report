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
@TableName("report_metric")
public class ReportMetric {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long datasetId;
    private String name;
    private String code;
    private String expression;
    private String aggregation;
    private String formatPattern;
    private String description;
    private Long ownerId;
    private Integer status;
    private Integer versionNo;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
