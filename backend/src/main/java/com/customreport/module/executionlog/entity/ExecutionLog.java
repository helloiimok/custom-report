/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.executionlog.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.TableField;
import com.customreport.module.exporttask.handler.PostgresJsonbTypeHandler;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName(value = "report_execution_log", autoResultMap = true)
public class ExecutionLog {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long reportId;
    private String reportName;
    private Long userId;
    private String username;
    private String triggerType;
    @TableField(typeHandler = PostgresJsonbTypeHandler.class)
    private String params;
    private String sqlTemplate;
    private Integer rowCount;
    private Integer durationMs;
    private String status;
    private String errorMsg;
    private String ip;
    private LocalDateTime executedAt;
}