/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dataset.dto;

import lombok.Data;

@Data
public class MetricSaveRequest {
    private Long datasetId;
    private String name;
    private String code;
    private String expression;
    private String aggregation;
    private String formatPattern;
    private String description;
    private Integer status;
}
