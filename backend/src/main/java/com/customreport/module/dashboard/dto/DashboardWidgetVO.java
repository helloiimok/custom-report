/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dashboard.dto;

import lombok.Data;

@Data
public class DashboardWidgetVO {
    private Long id;
    private Long dashboardId;
    private String widgetType;
    private Long reportId;
    private Long chartConfigId;
    private String title;
    private Integer gridX;
    private Integer gridY;
    private Integer gridW;
    private Integer gridH;
    private Integer sortOrder;
    private Object configJson;
}
