/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.chart.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("report_chart_config")
public class ReportChartConfig {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long reportId;
    private String name;
    private String chartType;
    @JsonProperty("xColumn")
    private String xColumn;
    @JsonProperty("yColumns")
    private String yColumns;
    private String seriesColumn;
    private Boolean stack;
    private Boolean smooth;
    private String aggregation;
    private String extraConfig;
    private Integer sortOrder;
    private Long creatorId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
