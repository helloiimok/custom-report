/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.common.contract;

/** 共享权限服务使用的报表访问引用，不暴露社区报表实体。 */
public interface ReportAccessReference {
    Long getId();

    Long getCategoryId();
}
