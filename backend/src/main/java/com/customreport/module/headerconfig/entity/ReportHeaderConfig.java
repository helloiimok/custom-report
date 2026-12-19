/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.headerconfig.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("report_header_config")
public class ReportHeaderConfig {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long reportId;
    private String columnName;
    private String displayLabel;
    private String groupName;
    private String parentGroupName;
    private Boolean isVisible;
    private Integer sortOrder;
    private Long creatorId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
