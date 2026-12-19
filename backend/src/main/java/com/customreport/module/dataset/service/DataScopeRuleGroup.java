/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dataset.service;

import com.customreport.module.dataset.entity.ReportDataScopeRule;

import java.util.List;

/** 行级权限规则组：roleId 为空表示全局规则组，否则表示一个角色组。 */
public record DataScopeRuleGroup(
    Long roleId,
    String roleCode,
    String roleLabel,
    List<ReportDataScopeRule> rules
) {}
