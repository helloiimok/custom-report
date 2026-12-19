/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.composite.dto;

import com.customreport.infra.exec.ColumnMeta;
import lombok.Data;

import java.util.List;

@Data
public class CompareChartResult {
    private List<String> xLabels;
    private List<ChartSeries> series;
    private List<ColumnMeta> columns;
    private String aggregation;
    private String chartType;

    @Data
    public static class ChartSeries {
        private String name;
        private String code;
        private List<Object> data;
    }
}
