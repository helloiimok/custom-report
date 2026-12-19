/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.cellstyle.dto;

import com.customreport.module.cellstyle.entity.ReportColumnStyle;
import lombok.Data;

import java.util.List;

/**
 * 样本行试算请求（配置界面预览命中结果，不落库）
 * rows 为显示值（与执行结果同构，通常取当前结果前 N 行）
 */
@Data
public class CellStylePreviewRequest {
    /** 结果列 key 顺序（与 rows 每行下标对应） */
    private List<String> columns;
    /** 样本行（建议 ≤ 50 行，显示值） */
    private List<List<Object>> rows;
    /** 待试算规则（不落库，仅 targetColumn/conditionJson/styleJson/enabled 生效） */
    private List<ReportColumnStyle> rules;
}
