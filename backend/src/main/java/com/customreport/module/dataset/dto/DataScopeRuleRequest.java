/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dataset.dto;

import lombok.Data;

@Data
public class DataScopeRuleRequest {
    private String fieldName;
    private String operator;     // = | IN | LIKE
    private String valueExpr;    // #{userId} | #{deptId} | #{roleCode} | 固定值
    private String description;
    private Long roleId;         // 绑定的角色 ID，null=全局规则
    private String logicOp;      // AND | OR，默认 AND
}