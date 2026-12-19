/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.auth.dto;

/**
 * 登录页所需的部署级选项，不包含租户列表或内部标识。
 */
public record LoginOptionsResponse(String tenantMode, boolean tenantRequired) {
}
