/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.cellstyle.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 报表条件样式规则 (OpenSpec add-conditional-cell-styles)
 * 按结果列配置"条件 -> 样式", 有序、首命中生效
 */
@Data
@TableName("report_column_style")
public class ReportColumnStyle {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long reportId;
    /** 目标结果列 key (与执行结果列名一致) */
    private String targetColumn;
    /** 条件 AST JSON (保存时解析好的统一中间表示, 求值期直接执行) */
    private String conditionJson;
    /** 求值顺序, 小者先, 首命中生效 */
    private Integer priority;
    /** 样式定义 JSON: {color, background, bold} */
    private String styleJson;
    private Boolean enabled;
    /** 预留: 字典级颜色复用 (本期不做) */
    private String dictCode;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
