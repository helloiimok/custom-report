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
@TableName(value = "report_dashboard_widget", autoResultMap = true)
public class ReportDashboardWidget {
    @TableId(type = IdType.AUTO)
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
    @TableField(typeHandler = PostgresJsonbTypeHandler.class)
    private String configJson;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
