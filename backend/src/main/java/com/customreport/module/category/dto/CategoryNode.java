/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.category.dto;

import lombok.Data;
import java.util.List;

@Data
public class CategoryNode {
    private Long id;
    private Long parentId;
    private String name;
    private Integer sortOrder;
    private Long reportCount;          // 直接属于此分类的报表数
    private Long totalReportCount;     // 包含子分类的累计报表数
    private List<CategoryNode> children;
    /** includeReports=true 时填充：该分类直接下属的报表（叶子） */
    private List<ReportLeaf> reports;
    /** 节点类型：category / report / ungrouped(未分类虚拟节点) */
    private String type;

    @Data
    public static class ReportLeaf {
        private Long id;
        private String name;
        private String code;
        private String description;
        /** 1=启用 0=禁用，前端据此灰显 */
        private Integer status;
    }
}