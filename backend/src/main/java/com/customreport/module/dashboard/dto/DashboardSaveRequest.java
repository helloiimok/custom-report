/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dashboard.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.List;

@Data
public class DashboardSaveRequest {
    @NotBlank(message = "Dashboard 名称不能为空")
    private String name;
    @NotBlank(message = "Dashboard 编码不能为空")
    private String code;
    private String description;
    private Long categoryId;
    private Integer status;
    @Valid
    private List<DashboardWidgetRequest> widgets;
    @Valid
    private List<DashboardFilterRequest> filters;
}
