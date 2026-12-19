/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dataset.dto;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class MetricVO {
    private Long id;
    private Long datasetId;
    private String datasetName;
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
