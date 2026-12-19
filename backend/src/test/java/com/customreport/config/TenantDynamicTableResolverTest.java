/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.config;

import com.customreport.common.TenantAccessException;
import com.customreport.common.TenantContext;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TenantDynamicTableResolverTest {

    private static final long TENANT_ID = 12L;
    private static final String TABLE = "dc_collect_sample_v001";
    private static final String SUMMARY = "{\"name\":\"采集\",\"b\":[2,1],\"a\":{\"z\":0,\"a\":1}}";
    private static final String PUBLISHED_HASH =
            "B549A5EB6A43146329522E9F80B9DBA8F3D388D6D27AC4457DC0AE72CF1980D5";

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final TenantDynamicTableResolver resolver = new TenantDynamicTableResolver(jdbc);

    @Test
    void acceptsExistingHashAndReadableStatesInCurrentTenant() throws SQLException {
        registryRow("read_only", "published", SUMMARY);

        assertThatCode(() -> check(TABLE)).doesNotThrowAnyException();
    }

    @Test
    void rejectsAnUnregisteredTableForCurrentTenant() {
        when(jdbc.<Object>query(registryLookup(), any(RowMapper.class), eq(TENANT_ID), eq(TABLE)))
                .thenReturn(List.of());

        assertThatThrownBy(() -> check(TABLE))
                .isInstanceOf(TenantAccessException.class)
                .hasMessageContaining("未登记或不属于当前租户");
    }

    @Test
    void rejectsUnreadableVersionEvenWhenRegistryIsReadable() throws SQLException {
        registryRow("PUBLISHED", "DRAFT", SUMMARY);

        assertThatThrownBy(() -> check(TABLE))
                .isInstanceOf(TenantAccessException.class)
                .hasMessageContaining("当前不允许访问");
    }

    @Test
    void rejectsChangedSummaryEvenWhenBothStatesAreReadable() throws SQLException {
        registryRow("PUBLISHED", "PUBLISHED", "{\"changed\":true}");

        assertThatThrownBy(() -> check(TABLE))
                .isInstanceOf(TenantAccessException.class)
                .hasMessageContaining("结构摘要不一致");
    }

    private void check(String table) {
        TenantContext.runAs(TENANT_ID, "sample", () -> resolver.assertAccessible(table));
    }

    private void registryRow(String tableStatus, String versionStatus, String summary) throws SQLException {
        ResultSet row = mock(ResultSet.class);
        when(row.getString("table_status")).thenReturn(tableStatus);
        when(row.getString("version_status")).thenReturn(versionStatus);
        when(row.getString("schema_hash")).thenReturn(PUBLISHED_HASH);
        when(row.getString("schema_summary")).thenReturn(summary);
        when(jdbc.<Object>query(registryLookup(), any(RowMapper.class), eq(TENANT_ID), eq(TABLE)))
                .thenAnswer(invocation -> List.of(invocation.<RowMapper<Object>>getArgument(1).mapRow(row, 0)));
    }

    private static String registryLookup() {
        return argThat(sql -> sql.contains("v.tenant_id = r.tenant_id")
                && sql.contains("r.tenant_id = ?"));
    }
}
