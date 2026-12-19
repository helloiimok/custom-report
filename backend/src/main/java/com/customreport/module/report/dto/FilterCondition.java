/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.report.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * 用户自定义筛选条件（针对报表结果集二次过滤）。
 *
 * <p>服务端必须校验：
 * <ul>
 *   <li>{@code field} 必须等于 {@code ExecuteResponse.columns[*].key}（结果集原始列名）</li>
 *   <li>{@code op} 必须是 {@code = != LIKE > < IN IS NULL IS NOT NULL} 之一</li>
 *   <li>{@code value} 通过参数化绑定 ({@code #{}}) 注入 SQL，不参与字符串拼接</li>
 * </ul>
 *
 * <p>{@code IS NULL} / {@code IS NOT NULL} 时 {@code value} 被忽略。
 */
@Data
public class FilterCondition {

    /** 结果集列名（来自 ExecuteResponse.columns[*].key） */
    @NotBlank
    private String field;

    /** 操作符；只允许 = != LIKE > < IN IS NULL IS NOT NULL */
    @NotBlank
    @Pattern(regexp = "^(=|!=|LIKE|>|<|IN|IS NULL|IS NOT NULL)$",
             message = "操作符必须是 = != LIKE > < IN IS NULL IS NOT NULL 之一")
    private String op;

    /** 值；IS NULL / IS NOT NULL 时可为空；IN 时可为多行文本（每行一个值） */
    private String value;
}