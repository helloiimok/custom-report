/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.common.contract;

/** 在当前租户的资源创建事务中检查新增准入。 */
public interface ResourceCreationQuota {
    void assertCanAddUser();

    void assertCanAddDatasource();

    void assertCanAddReport();

    void assertCanAddDashboard();
}
