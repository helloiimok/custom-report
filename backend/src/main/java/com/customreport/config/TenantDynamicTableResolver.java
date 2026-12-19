/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.config;

import com.customreport.common.SchemaSummaryHash;
import com.customreport.common.TenantAccessException;
import com.customreport.common.TenantContext;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Resolves dynamic collection tables from committed registry metadata.
 *
 * <p>A {@code dc_*} name alone is never trusted. Access requires a matching
 * tenant registry row, a usable lifecycle state and an unchanged structure
 * summary. Lookups use JDBC directly so this guard cannot recurse through the
 * MyBatis tenant interceptor.</p>
 */
@Component
@RequiredArgsConstructor
public class TenantDynamicTableResolver implements TenantDynamicTablePolicy {

    /**
     * 采集物理表名：主表 {@code <prefix><code>_v<NNN>}，
     * 明细表在主表名后追加 {@code _detail}。
     * 前缀由租户采集设置决定（默认 {@code dc_collect_}），这里只约束标识符形态；
     * 是否可读写仍由下面的 registry 查询决定。
     */
    private static final Pattern TABLE_NAME =
        Pattern.compile("^[a-z][a-z0-9_]{0,49}_v[0-9]{3}(_detail)?$");
    private static final Set<String> READABLE_STATUSES =
        Set.of("PUBLISHED", "READ_ONLY");

    private final JdbcTemplate jdbcTemplate;

    @Override
    public boolean isCollectionTable(String tableName) {
        return TABLE_NAME.matcher(TenantTablePolicy.normalize(tableName)).matches();
    }

    @Override
    public void assertAccessible(String tableName) {
        String normalized = TenantTablePolicy.normalize(tableName);
        if (!TABLE_NAME.matcher(normalized).matches()) {
            throw new TenantAccessException("非法采集物理表名: " + normalized);
        }
        long tenantId = TenantContext.requireTenantId();
        List<RegistryAccess> rows = jdbcTemplate.query("""
                SELECT r.table_status, r.schema_hash, v.status AS version_status,
                       v.schema_summary
                FROM dc_table_registry r
                JOIN dc_template_version v
                  ON v.id = r.version_id AND v.tenant_id = r.tenant_id
                WHERE r.tenant_id = ? AND LOWER(r.physical_table_name) = ?
                """,
            (rs, rowNum) -> new RegistryAccess(
                rs.getString("table_status"),
                rs.getString("version_status"),
                rs.getString("schema_hash"),
                rs.getString("schema_summary")),
            tenantId, normalized);
        if (rows.isEmpty()) {
            throw new TenantAccessException("采集物理表未登记或不属于当前租户: " + normalized);
        }
        RegistryAccess access = rows.get(0);
        if (!READABLE_STATUSES.contains(upper(access.tableStatus()))
            || !READABLE_STATUSES.contains(upper(access.versionStatus()))) {
            throw new TenantAccessException("采集物理表当前不允许访问: " + normalized);
        }
        String actualHash = SchemaSummaryHash.of(access.schemaSummary());
        if (actualHash == null || !actualHash.equalsIgnoreCase(access.schemaHash())) {
            throw new TenantAccessException("采集物理表结构摘要不一致: " + normalized);
        }
    }

    private String upper(String value) {
        return value == null ? "" : value.toUpperCase(Locale.ROOT);
    }

    private record RegistryAccess(
        String tableStatus,
        String versionStatus,
        String schemaHash,
        String schemaSummary
    ) {
    }
}
