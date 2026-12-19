/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.composite.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("composite_report_item")
public class CompositeReportItem {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long compositeReportId;
    private Long subReportId;
    private Integer sortOrder;
}
