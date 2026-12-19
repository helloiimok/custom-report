/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.common;

/**
 * 租户上下文缺失或跨租户访问被拒绝。
 */
public class TenantAccessException extends IllegalStateException {

    public TenantAccessException(String message) {
        super(message);
    }
}
