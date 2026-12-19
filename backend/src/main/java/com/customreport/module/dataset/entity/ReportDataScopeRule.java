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
@TableName("report_data_scope_rule")
public class ReportDataScopeRule {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long datasetId;
    private Long roleId;
    private String logicOp;
    private String fieldName;
    private String operator;
    private String valueExpr;
    private String description;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}