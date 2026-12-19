/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dataset.dto;

import com.customreport.module.dataset.entity.ReportDatasetField;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
public class DatasetVO {
    private Long id;
    private String name;
    private String code;
    private Long datasourceId;
    private String sqlTemplate;
    private String description;
    private Long ownerId;
    private Integer status;
    private Integer versionNo;
    private String sourceType;
    private String sourceKey;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private List<ReportDatasetField> fields;
}
