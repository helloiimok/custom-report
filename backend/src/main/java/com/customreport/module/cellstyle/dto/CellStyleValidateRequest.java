/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.cellstyle.dto;

import lombok.Data;

/**
 * 表达式校验请求（配置界面实时语法校验，不执行报表）
 * mode=expr: text 为表达式文本
 * mode=band: field/low/high 描述单档 [low, high)，low/high 可空 (-∞/+∞)
 */
@Data
public class CellStyleValidateRequest {
    private String mode = "expr";
    private String text;
    private String field;
    private String low;
    private String high;
}
