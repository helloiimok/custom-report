/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.integration;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 集成测试：验证数据库连接 + Flyway 迁移
 * - 支持直接 JDBC 连接到已运行的 PostgreSQL（Docker / 本地）
 * - 也支持 Testcontainers JDBC URL（需 Docker 自动发现）
 * - Flyway 自动迁移
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class DatabaseIntegrationTest extends AbstractIntegrationTest {

    @Test
    void shouldConnectToPostgres() throws Exception {
        try (Connection conn = jdbcTemplate.getDataSource().getConnection()) {
            DatabaseMetaData meta = conn.getMetaData();
            assertNotNull(meta.getURL(), "JDBC URL should not be null");
            assertTrue(meta.getURL().contains("custom_report"), "URL should contain database name");
            assertNotNull(meta.getDriverName(), "Driver name should not be null");
            System.out.println("Connected via: " + meta.getDriverName() + " - " + meta.getURL());
        }
    }

    @Test
    void shouldRunFlywayMigrations() throws Exception {
        // Flyway 应该已经创建了所有表
        List<String> tables = new ArrayList<>();

        try (Connection conn = jdbcTemplate.getDataSource().getConnection();
             ResultSet rs = conn.getMetaData().getTables(null, null, "%", new String[]{"TABLE"})) {
            while (rs.next()) {
                tables.add(rs.getString("TABLE_NAME"));
            }
        }

        // 验证核心表已创建
        assertTrue(tables.contains("sys_user"), "sys_user table should exist");
        assertTrue(tables.contains("sys_role"), "sys_role table should exist");
        assertTrue(tables.contains("report_category"), "report_category table should exist");
        assertTrue(tables.contains("report_definition"), "report_definition table should exist");
        assertTrue(tables.contains("report_param"), "report_param table should exist");
        assertTrue(tables.contains("datasource"), "datasource table should exist");
        assertTrue(tables.contains("audit_log"), "audit_log table should exist");
    }

    @Test
    void shouldHaveSeedData() throws Exception {
        // V2 迁移应该创建了角色和默认用户
        try (Connection conn = jdbcTemplate.getDataSource().getConnection();
             var stmt = conn.prepareStatement("SELECT COUNT(*) FROM sys_role");
             ResultSet rs = stmt.executeQuery()) {
            rs.next();
            int count = rs.getInt(1);
            assertTrue(count >= 3, "Should have at least 3 seed roles (SUPER_ADMIN, REPORT_ADMIN, USER)");
        }

        try (Connection conn = jdbcTemplate.getDataSource().getConnection();
             var stmt = conn.prepareStatement("SELECT username FROM sys_user WHERE username = 'admin'");
             ResultSet rs = stmt.executeQuery()) {
            assertTrue(rs.next(), "admin user should exist after migration");
            assertEquals("admin", rs.getString("username"));
        }
    }

    @Test
    void shouldAllowBasicCRUD() throws Exception {
        // 插入、查询、删除一个测试分类
        try (Connection conn = jdbcTemplate.getDataSource().getConnection()) {
            // Insert
            try (var stmt = conn.prepareStatement(
                    "INSERT INTO report_category (parent_id, name, sort_order) VALUES (0, 'Test Integration', 999)")) {
                stmt.executeUpdate();
            }

            // Query
            Long id;
            try (var stmt = conn.prepareStatement(
                    "SELECT id FROM report_category WHERE name = 'Test Integration'")) {
                ResultSet rs = stmt.executeQuery();
                assertTrue(rs.next(), "Inserted category should be found");
                id = rs.getLong("id");
            }

            // Delete
            try (var stmt = conn.prepareStatement(
                    "DELETE FROM report_category WHERE id = ?")) {
                stmt.setLong(1, id);
                stmt.executeUpdate();
            }

            // Verify deletion
            try (var stmt = conn.prepareStatement(
                    "SELECT COUNT(*) FROM report_category WHERE id = ?")) {
                stmt.setLong(1, id);
                ResultSet rs = stmt.executeQuery();
                rs.next();
                assertEquals(0, rs.getInt(1), "Category should be deleted");
            }
        }
    }
}