/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.datasource.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Data
public class DatasourceReferenceVO {
    private Long datasourceId;
    private int datasetCount;
    private int reportCount;
    private int dictCount;
    private List<Item> datasets = new ArrayList<>();
    private List<Item> reports = new ArrayList<>();
    private List<Item> dicts = new ArrayList<>();

    public int getTotal() {
        return datasetCount + reportCount + dictCount;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Item {
        private Long id;
        private String name;
        private String code;
    }
}
