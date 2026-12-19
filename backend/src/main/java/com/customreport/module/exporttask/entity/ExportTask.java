/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.exporttask.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.TableField;
import com.customreport.module.exporttask.handler.PostgresJsonbTypeHandler;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName(value = "export_task", autoResultMap = true)
public class ExportTask {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long reportId;
    private String reportName;
    private Long userId;
    private String username;
    private String format;
    @TableField(typeHandler = PostgresJsonbTypeHandler.class)
    private String params;
    @TableField(typeHandler = PostgresJsonbTypeHandler.class)
    private String headerConfig;
    private String status;
    private Integer rowCount;
    private String fileName;
    @JsonIgnore
    private String filePath;
    private Long fileSize;
    private String errorMsg;
    private Integer progress;
    private String paramHash;
    private LocalDateTime createdAt;
    private LocalDateTime finishedAt;
}
