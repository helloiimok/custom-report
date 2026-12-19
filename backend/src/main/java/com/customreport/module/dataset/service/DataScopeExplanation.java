/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dataset.service;

import java.util.List;
import java.util.Map;

/**
 * 行级权限解释。与 SQL 装饰、参数解析共用同一次规则解析结果，便于审计和排障。
 */
public record DataScopeExplanation(
    String mode,
    boolean bypass,
    List<String> effectiveRoles,
    String roleMerge,
    String globalMerge,
    String finalSemantics,
    List<Group> groups,
    String whereClause,
    Map<String, Object> params
) {
    public record Group(
        String key,
        String label,
        Long roleId,
        String roleCode,
        String logicOp,
        List<Rule> rules,
        String sql
    ) {}

    public record Rule(
        Long id,
        String fieldName,
        String operator,
        String valueExpr,
        String logicOp,
        Object resolvedValue,
        String sql
    ) {}
}
