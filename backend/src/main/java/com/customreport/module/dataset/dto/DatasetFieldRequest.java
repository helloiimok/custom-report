/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dataset.dto;

import lombok.Data;

@Data
public class DatasetFieldRequest {
    private Long id;
    private String fieldName;
    private String fieldLabel;
    private String fieldType;
    private Boolean isDimension;
    private Boolean isMeasure;
    private Boolean isFilterable;
    private String maskRule;
}
