/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.common.tenant.mapper;

import lombok.Data;

/**
 * 共享租户查询的行映射，仅用于 {@link EnabledTenantMapper} 的只读结果。
 */
@Data
public class TenantRow {
    private Long id;
    private String code;
    private Integer status;
    private String lifecycleStatus;
}
