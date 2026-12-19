/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dataset.dto;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class DataScopeRuleVO {
    private Long id;
    private Long datasetId;
    private Long roleId;
    private String roleName;
    private String logicOp;
    private String fieldName;
    private String operator;
    private String valueExpr;
    private String description;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}