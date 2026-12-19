/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.config;

/** 由支持动态业务表的模块登记表名并校验其租户访问权限。 */
public interface TenantDynamicTablePolicy {
    boolean isCollectionTable(String tableName);

    void assertAccessible(String tableName);
}
