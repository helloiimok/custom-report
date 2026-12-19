/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.user.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("sys_user")
public class SysUser {
    public static final String AUTH_SOURCE_PASSWORD = "PASSWORD";
    public static final String AUTH_SOURCE_OIDC = "OIDC";
    public static final String AUTH_SOURCE_SCIM = "SCIM";

    @TableId(type = IdType.AUTO)
    private Long id;
    private String username;
    private String passwordHash;
    private String authSource;
    private Long identityProviderId;
    private String scimExternalId;
    private String realName;
    private String email;
    private String phone;
    private Long deptId;
    private Integer status;
    private Integer permissionVersion;
    private Boolean passwordChangeRequired;
    private LocalDateTime lastLoginAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
