/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.user.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class DepartmentVO {
    private Long id;
    private Long parentId;
    private String name;
    private Integer sortOrder;
    private Long userCount;
    private List<DepartmentVO> children = new ArrayList<>();
}
