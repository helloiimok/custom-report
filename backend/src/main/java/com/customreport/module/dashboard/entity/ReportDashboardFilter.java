/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dashboard.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.customreport.module.exporttask.handler.PostgresJsonbTypeHandler;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName(value = "report_dashboard_filter", autoResultMap = true)
public class ReportDashboardFilter {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long dashboardId;
    private String fieldName;
    private String filterType;
    @TableField(typeHandler = PostgresJsonbTypeHandler.class)
    private String defaultValue;
    private Boolean required;
    @TableField(typeHandler = PostgresJsonbTypeHandler.class)
    private String configJson;
    private Integer sortOrder;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
