/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dashboard.dto;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class DashboardShareVO {
    private Long id;
    private Long dashboardId;
    private String shareType;
    private Long shareToId;
    private String shareToName;  // 用户名或角色名
    private String permission;
    private LocalDateTime createdAt;
}