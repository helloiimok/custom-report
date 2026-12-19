/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.menu.entity;

import com.baomidou.mybatisplus.annotation.*;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import java.time.LocalDateTime;
import java.util.List;

@Data
@TableName("sys_menu")
public class SysMenu {
    @TableId(type = IdType.AUTO)
    private Long id;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long parentId;
    private String code;
    private String title;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String path;
    private String icon;
    private String category;
    private String menuType;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String featureKey;
    private String requiredRoles;
    private Boolean platformOnly;
    private Integer sortOrder;
    private Boolean visible;
    private Boolean enabled;
    private Boolean builtin;
    private String lockedBehavior;
    private String remark;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    @TableField(exist = false)
    private boolean accessible;
    @TableField(exist = false)
    private boolean locked;
    @TableField(exist = false)
    private List<SysMenu> children = List.of();
    /** 仅用于内置菜单定义中的父级引用（按 code），不落库、不对外输出。 */
    @TableField(exist = false)
    @JsonIgnore
    private String parentCode;
}
