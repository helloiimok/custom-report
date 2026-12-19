/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.user.dto;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
public class AdminUserVO {
    private Long id;
    private String username;
    private String authSource;
    private String realName;
    private String email;
    private String phone;
    private Long deptId;
    private String deptName;
    private Integer status;
    private Boolean passwordChangeRequired;
    private LocalDateTime lastLoginAt;
    private LocalDateTime createdAt;
    private List<RoleVO> roles;
}
