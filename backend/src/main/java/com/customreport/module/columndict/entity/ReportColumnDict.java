/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.columndict.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("report_column_dict")
public class ReportColumnDict {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long reportId;
    private String columnName;
    private String dictCode;
    private String dateFormat;
    private Integer sortOrder;
}