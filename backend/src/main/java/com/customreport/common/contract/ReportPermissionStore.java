/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.common.contract;

import java.util.List;

/** 共享权限服务读取社区报表分类树所需的最小端口。 */
public interface ReportPermissionStore {
    List<CategoryReference> findAllCategories();

    record CategoryReference(Long id, Long parentId) {
    }
}
