/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dataset.service;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.Map;

/**
 * Phase 2c/3: 查询计划结果。
 * 包含最终可执行 SQL 模板、对应的数据源 ID，以及行级权限参数。
 */
@Data
@AllArgsConstructor
public class QueryPlanResult {
    /** 最终 SQL 模板（含 #{name} 占位符） */
    private String sqlTemplate;
    /** 数据源 ID（取自 Dataset） */
    private Long datasourceId;
    /** 行级权限参数（Phase 3），合并到实际参数中执行 */
    private Map<String, Object> scopeParams;

    public QueryPlanResult(String sqlTemplate, Long datasourceId) {
        this(sqlTemplate, datasourceId, Map.of());
    }
}