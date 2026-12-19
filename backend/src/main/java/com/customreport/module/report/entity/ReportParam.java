/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.report.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.customreport.module.exporttask.handler.PostgresJsonbTypeHandler;
import lombok.Data;

@Data
@TableName(value = "report_param", autoResultMap = true)
public class ReportParam {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long reportId;
    private String paramName;
    private String paramLabel;
    private String paramType;     // string/number/date/daterange/select
    private Boolean isRequired;
    private String defaultValue;
    private String dictType;
    private Integer sortOrder;
    private String validationRegex;
    private String dictCode;      // 关联动态字典 (M8)
    @TableField(typeHandler = PostgresJsonbTypeHandler.class)
    private String manualOptions; // 手动配置下拉 JSON: [{"value","label"}]
    private Boolean allowUrlPreset; // M9: 是否允许被外部 (embed/POST/invokeId) 预填
    private Boolean urlLocked;      // M9: URL 预填后用户不可改 (前端表单 disabled)
}
