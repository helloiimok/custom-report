/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dataset.dto;

import lombok.Data;

import java.util.List;

@Data
public class DatasetSaveRequest {
    private String name;
    private String code;
    private Long datasourceId;
    private String sqlTemplate;
    private String description;
    private Integer status;
    private List<DatasetFieldRequest> fields;
}
