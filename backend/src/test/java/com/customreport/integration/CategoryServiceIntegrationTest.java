/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.integration;

import com.customreport.module.category.CategoryService;
import com.customreport.module.category.dto.CategoryNode;
import com.customreport.module.category.entity.ReportCategory;
import com.customreport.module.category.mapper.ReportCategoryMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 集成测试：CategoryService
 * 测试分类树构建、CRUD、移动操作
 */
class CategoryServiceIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private CategoryService categoryService;

    @Autowired
    private ReportCategoryMapper categoryMapper;

    @Test
    void shouldBuildTreeFromRoot() {
        mockSuperAdminLogin();

        ReportCategory root = createCategory("根分类", 0L);
        ReportCategory child = createCategory("子分类", root.getId());

        List<CategoryNode> tree = categoryService.tree();
        assertFalse(tree.isEmpty(), "Tree should not be empty");
    }

    @Test
    void shouldCreateCategory() {
        mockSuperAdminLogin();

        ReportCategory c = new ReportCategory();
        c.setParentId(0L);
        c.setName("新建分类");
        c.setSortOrder(99);
        Long id = categoryService.create(c);
        assertNotNull(id);

        ReportCategory saved = categoryMapper.selectById(id);
        assertNotNull(saved);
        assertEquals("新建分类", saved.getName());
        assertEquals(0L, saved.getParentId());
    }

    @Test
    void shouldUpdateCategory() {
        mockSuperAdminLogin();

        ReportCategory cat = createCategory("旧名称", 0L);
        cat.setName("新名称");
        categoryService.update(cat);

        ReportCategory saved = categoryMapper.selectById(cat.getId());
        assertEquals("新名称", saved.getName());
    }

    @Test
    void shouldMoveCategory() {
        mockSuperAdminLogin();

        ReportCategory parent = createCategory("父分类", 0L);
        ReportCategory child = createCategory("子分类", parent.getId());

        categoryService.move(child.getId(), 0L, 0);

        ReportCategory moved = categoryMapper.selectById(child.getId());
        assertEquals(0L, moved.getParentId());
    }

    @Test
    void shouldNotMoveToOwnDescendant() {
        mockSuperAdminLogin();

        ReportCategory a = createCategory("A", 0L);
        ReportCategory b = createCategory("B", a.getId());
        ReportCategory c = createCategory("C", b.getId());

        assertThrows(com.customreport.common.BizException.class, () -> {
            categoryService.move(a.getId(), c.getId(), 0);
        });
    }

    // ==================== Helper methods ====================

    private ReportCategory createCategory(String name, Long parentId) {
        ReportCategory cat = new ReportCategory();
        cat.setParentId(parentId);
        cat.setName(name);
        cat.setSortOrder(0);
        cat.setCreatedAt(LocalDateTime.now());
        categoryMapper.insert(cat);
        return cat;
    }
}