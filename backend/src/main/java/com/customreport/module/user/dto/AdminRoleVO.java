/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.user.dto;

import lombok.Data;

@Data
public class AdminRoleVO {
    private Long id;
    private String code;
    private String name;
    private String description;
    private Long userCount;
    private Boolean builtIn;
}
