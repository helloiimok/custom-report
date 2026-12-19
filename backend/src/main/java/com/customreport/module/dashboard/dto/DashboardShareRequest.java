/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dashboard.dto;

import lombok.Data;

@Data
public class DashboardShareRequest {
    private String shareType;   // 'user' | 'role'
    private Long shareToId;
    private String permission;  // 'view'
}