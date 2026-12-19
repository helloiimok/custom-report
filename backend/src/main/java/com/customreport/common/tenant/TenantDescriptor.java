/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.common.tenant;

/**
 * 共享边界内的最小租户标识，避免认证/安全代码依赖增强的租户实体。
 */
public record TenantDescriptor(long id, String code) {
}
