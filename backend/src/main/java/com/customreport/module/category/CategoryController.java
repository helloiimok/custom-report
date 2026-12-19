/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.category;

import com.customreport.common.R;
import com.customreport.module.category.dto.CategoryNode;
import com.customreport.module.category.entity.ReportCategory;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/categories")
@RequiredArgsConstructor
@Tag(name = "报表分类管理", description = "树形分类的增删改查、移动、排序")
public class CategoryController {

    private final CategoryService service;

    @GetMapping("/tree")
    @Operation(summary = "获取分类树", description = "返回树形分类结构，可选包含报表叶子节点")
    public R<List<CategoryNode>> tree(@RequestParam(defaultValue = "false") boolean includeReports) {
        return R.ok(service.tree(includeReports));
    }

    @PostMapping
    @Operation(summary = "创建分类", description = "创建报表分类，支持指定父级和排序")
    public R<Long> create(@RequestBody ReportCategory c) {
        return R.ok(service.create(c));
    }

    @PutMapping("/{id}")
    @Operation(summary = "更新分类", description = "更新分类名称、父级、排序等信息")
    @ApiResponse(responseCode = "404", description = "分类不存在")
    public R<Void> update(@PathVariable Long id, @RequestBody ReportCategory c) {
        c.setId(id);
        service.update(c);
        return R.ok();
    }

    /** M6: 移动分类到新父级 + 改排序 */
    @PatchMapping("/{id}/move")
    @Operation(summary = "移动分类", description = "将分类移动到新的父级下，支持同时修改排序。包含循环引用检测")
    @ApiResponse(responseCode = "400", description = "不能移动到自身或其后代分类下")
    public R<Void> move(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Long newParentId = body.get("parentId") == null ? null
            : Long.valueOf(body.get("parentId").toString());
        Integer newSortOrder = body.get("sortOrder") == null ? null
            : Integer.valueOf(body.get("sortOrder").toString());
        service.move(id, newParentId, newSortOrder);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "删除分类", description = "删除分类。如果分类下有子分类则拒绝删除")
    @ApiResponse(responseCode = "400", description = "分类下存在子分类，无法删除")
    public R<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return R.ok();
    }
}