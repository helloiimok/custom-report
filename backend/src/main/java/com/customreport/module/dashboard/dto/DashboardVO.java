/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dashboard.dto;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
public class DashboardVO {
    private Long id;
    private String name;
    private String code;
    private String description;
    private Long ownerId;
    private Long categoryId;
    private Integer status;
    private Integer versionNo;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private List<DashboardWidgetVO> widgets;
    private List<DashboardFilterVO> filters;
}
