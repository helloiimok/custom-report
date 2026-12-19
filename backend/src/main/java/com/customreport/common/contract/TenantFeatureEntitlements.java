/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.common.contract;

import java.util.Set;

/** 提供租户可用的功能键，以及当前租户的套餐校验。 */
public interface TenantFeatureEntitlements {
    Set<String> activeFeatureKeys(long tenantId);

    void requireFeature(String featureKey);

    /** 渠道可校验菜单请求的租户范围；完整版沿用现有租户认证和订阅规则。 */
    default void requireMenuTenant() {}

    /** 渠道页面范围与商业功能键独立；目录仍由调用方按祖先和可见子项规则处理。 */
    default boolean allowsMenu(String code, String path, boolean directory) {
        return true;
    }
}
