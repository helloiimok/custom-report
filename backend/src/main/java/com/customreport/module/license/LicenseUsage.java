/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.license;

/**
 * Current billable resource usage together with the signed limits.
 * Negative limits mean unlimited.
 */
public record LicenseUsage(
    long usersUsed,
    long maxUsers,
    long datasourcesUsed,
    long maxDatasources
) {
}
