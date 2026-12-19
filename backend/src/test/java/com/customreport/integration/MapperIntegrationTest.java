/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.integration;

import com.customreport.module.category.entity.ReportCategory;
import com.customreport.module.category.mapper.ReportCategoryMapper;
import com.customreport.module.report.entity.ReportDefinition;
import com.customreport.module.report.mapper.ReportDefinitionMapper;
import com.customreport.module.datasource.entity.Datasource;
import com.customreport.module.datasource.mapper.DatasourceMapper;
import com.customreport.module.user.entity.SysRole;
import com.customreport.module.user.entity.SysUser;
import com.customreport.module.user.mapper.SysRoleMapper;
import com.customreport.module.user.mapper.SysUserMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 集成测试：MyBatis-Plus Mapper 层
 * 验证实体 CRUD 操作在真实数据库上工作正常
 */
class MapperIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private ReportCategoryMapper categoryMapper;

    @Autowired
    private ReportDefinitionMapper reportMapper;

    @Autowired
    private DatasourceMapper datasourceMapper;

    @Autowired
    private SysUserMapper sysUserMapper;

    @Autowired
    private SysRoleMapper roleMapper;

    @Test
    void shouldCRUD_ReportCategory() {
        // Create
        ReportCategory cat = new ReportCategory();
        cat.setParentId(0L);
        cat.setName("Integration Test Category");
        cat.setSortOrder(10);
        cat.setCreatedAt(LocalDateTime.now());
        categoryMapper.insert(cat);
        assertNotNull(cat.getId(), "Category ID should be generated");

        // Read
        ReportCategory found = categoryMapper.selectById(cat.getId());
        assertNotNull(found);
        assertEquals("Integration Test Category", found.getName());

        // Update
        found.setName("Updated Category");
        categoryMapper.updateById(found);
        ReportCategory updated = categoryMapper.selectById(cat.getId());
        assertEquals("Updated Category", updated.getName());

        // Delete
        categoryMapper.deleteById(cat.getId());
        ReportCategory deleted = categoryMapper.selectById(cat.getId());
        assertNull(deleted, "Deleted category should not exist");
    }

    @Test
    void shouldCRUD_ReportDefinition() {
        // Create
        ReportDefinition def = new ReportDefinition();
        def.setCategoryId(1L);
        def.setDatasourceId(1L);
        def.setCode("INT_TEST_DEF");
        def.setName("Integration Test Definition");
        def.setSqlTemplate("SELECT 1");
        def.setStatus(1);
        def.setCreatedAt(LocalDateTime.now());
        reportMapper.insert(def);
        assertNotNull(def.getId(), "Definition ID should be generated");

        // Read
        ReportDefinition found = reportMapper.selectById(def.getId());
        assertNotNull(found);
        assertEquals("INT_TEST_DEF", found.getCode());

        // Update
        found.setName("Updated Definition");
        reportMapper.updateById(found);
        ReportDefinition updated = reportMapper.selectById(def.getId());
        assertEquals("Updated Definition", updated.getName());

        // Delete
        reportMapper.deleteById(def.getId());
        ReportDefinition deleted = reportMapper.selectById(def.getId());
        assertNull(deleted, "Deleted definition should not exist");
    }

    @Test
    void shouldSelectDataSources() {
        // Datasources are created through UI, not seed data. Just verify the table is accessible.
        Long count = datasourceMapper.selectCount(null);
        assertNotNull(count);
        assertTrue(count >= 0, "Datasource count should be non-negative");
    }

    @Test
    void shouldSelectUsers() {
        SysUser user = sysUserMapper.selectById(1L);
        assertNotNull(user, "User with id=1 should exist");
        assertEquals("admin", user.getUsername());
    }

    @Test
    void shouldSelectRoles() {
        SysRole role = roleMapper.selectById(1L);
        assertNotNull(role, "Role with id=1 should exist");
        assertNotNull(role.getCode(), "Role code should not be null");
    }
}