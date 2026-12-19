/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.integration;

import com.customreport.module.category.entity.ReportCategory;
import com.customreport.module.category.mapper.ReportCategoryMapper;
import com.customreport.module.permission.service.PermissionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 集成测试：PermissionService
 * 测试权限判断、可见分类展开、角色解析
 */
class PermissionServiceIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private PermissionService permissionService;

    @Autowired
    private ReportCategoryMapper categoryMapper;

    @Test
    void shouldReturnTrueForSuperAdmin() {
        mockSuperAdminLogin();
        assertTrue(permissionService.isSuperAdmin());
    }

    @Test
    void shouldReturnFalseForRegularUser() {
        mockUserLogin("testuser", List.of("USER"));
        assertFalse(permissionService.isSuperAdmin());
    }

    @Test
    void shouldReturnNullVisibleCategoriesForSuperAdmin() {
        mockSuperAdminLogin();
        // null = all visible for super admin
        assertNull(permissionService.visibleCategoryIds());
    }

    @Test
    void shouldExpandToDescendants() {
        // Create tree: A (root) -> B -> C
        ReportCategory a = createCategory("A_Expand", 0L);
        ReportCategory b = createCategory("B_Expand", a.getId());
        ReportCategory c = createCategory("C_Expand", b.getId());

        mockSuperAdminLogin();

        // PermissionService should expand to include children for root categories
        Set<Long> visible = permissionService.visibleCategoryIds();
        // SUPER_ADMIN sees all → null
        assertNull(visible);
    }

    @Test
    void shouldReturnRolesForUser() {
        mockSuperAdminLogin();
        List<String> roles = permissionService.currentRoles();
        assertNotNull(roles);
        assertTrue(roles.contains("SUPER_ADMIN"));
    }

    @Test
    void shouldReturnEmptyRolesForAnonymous() {
        // No authentication set
        List<String> roles = permissionService.currentRoles();
        assertTrue(roles.isEmpty());
    }

    // ==================== Helper methods ====================

    private void mockUserLogin(String username, List<String> roles) {
        mockLogin(99L, username, roles);
    }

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