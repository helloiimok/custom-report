/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dashboard.dto;

import lombok.Data;

@Data
public class DashboardFilterRequest {
    private String fieldName;
    private String filterType;
    private Object defaultValue;
    private Boolean required;
    private Object configJson;
}
