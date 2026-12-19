/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dashboard.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("dashboard_share")
public class DashboardShare {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long dashboardId;
    private String shareType;
    private Long shareToId;
    private String permission;
    private LocalDateTime createdAt;
}