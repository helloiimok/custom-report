/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.composite.dto;

import lombok.Data;

import java.util.Map;

@Data
public class CompareChartRequest {
    private Map<String, Object> params;
    @com.fasterxml.jackson.annotation.JsonProperty("xColumn")
    private String xColumn;
    @com.fasterxml.jackson.annotation.JsonProperty("yColumn")
    private String yColumn;
    private String aggregation = "sum";
    private String chartType = "bar";
}
