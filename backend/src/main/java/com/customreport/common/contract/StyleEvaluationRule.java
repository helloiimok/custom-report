/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.common.contract;

/** 条件样式求值所需的规则字段，输入顺序即求值顺序。 */
public record StyleEvaluationRule(Long id, String targetColumn, String conditionJson,
                                  String styleJson, Boolean enabled) {
}
