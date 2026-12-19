/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.community;

import org.springframework.boot.autoconfigure.condition.ConditionalOnResource;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Locale;

/** 检查当前连接可解析的增强关系，避免社区端口静默忽略已有增强数据。 */
@Component
@ConditionalOnResource(resources = "classpath:META-INF/customreport/community-channel")
public class CommunitySchemaBoundary {
    private final JdbcTemplate jdbc;

    public CommunitySchemaBoundary(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void requireAbsent(String... relationNames) {
        String database = jdbc.execute((ConnectionCallback<String>) connection ->
                connection.getMetaData().getDatabaseProductName());
        for (String name : relationNames) {
            if (!Integer.valueOf(0).equals(relationExists(database, name))) {
                throw new IllegalStateException("社区版不支持包含 " + name + " 的数据库，请使用社区版数据库");
            }
        }
    }

    private Integer relationExists(String database, String name) {
        return switch (database) {
            case "PostgreSQL" -> jdbc.queryForObject(
                    "SELECT CASE WHEN pg_catalog.to_regclass(?) IS NULL THEN 0 ELSE 1 END", Integer.class, name);
            case "Oracle" -> {
                String oracleName = name.toUpperCase(Locale.ROOT);
                yield jdbc.queryForObject("""
                        SELECT COUNT(*) FROM (
                            SELECT 1 FROM ALL_OBJECTS
                            WHERE OWNER = SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA')
                              AND OBJECT_NAME = ?
                              AND OBJECT_TYPE IN ('TABLE', 'VIEW', 'MATERIALIZED VIEW')
                            UNION ALL
                            SELECT 1 FROM ALL_SYNONYMS
                            WHERE OWNER IN (SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA'), 'PUBLIC')
                              AND SYNONYM_NAME = ?
                        ) WHERE ROWNUM = 1
                        """, Integer.class, oracleName, oracleName);
            }
            default -> throw new IllegalStateException("无法检查社区版数据库边界，数据库类型不受支持");
        };
    }
}
