/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dataset.service;

import java.util.List;
import java.util.Map;

/** 一次行级权限解析的不可变结果，供 SQL 装饰与解释接口共用。 */
public record ResolvedDataScope(
    List<DataScopeRuleGroup> groups,
    Map<String, Object> params,
    DataScopeExplanation explanation
) {}
