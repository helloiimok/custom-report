/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.menu.dto;

import jakarta.validation.constraints.*;
import lombok.Data;

@Data
public class MenuRequest {
    @Positive
    private Long parentId;
    @NotBlank @Pattern(regexp = "[a-z][a-z0-9_-]{0,63}")
    private String code;
    @NotBlank @Size(max = 64)
    private String title;
    @Size(max = 200)
    private String path;
    @NotBlank @Pattern(regexp = "[A-Za-z][A-Za-z0-9]{0,63}")
    private String icon = "Menu";
    @NotNull @Pattern(regexp = "COMMON|ADMIN|VIP")
    private String category = "COMMON";
    @NotNull @Pattern(regexp = "MENU|DIR")
    private String menuType = "MENU";
    @Size(max = 64)
    private String featureKey;
    @NotNull @Size(max = 1000)
    private String requiredRoles = "";
    @NotNull
    private Boolean platformOnly = false;
    @NotNull @Min(0) @Max(100000)
    private Integer sortOrder = 0;
    @NotNull
    private Boolean visible = true;
    @NotNull
    private Boolean enabled = true;
    @NotNull @Pattern(regexp = "LOCK|HIDE")
    private String lockedBehavior = "LOCK";
    @NotNull @Size(max = 200)
    private String remark = "";
}
