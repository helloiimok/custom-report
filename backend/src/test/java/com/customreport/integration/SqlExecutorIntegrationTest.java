/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.integration;

import com.customreport.common.CryptoUtil;
import com.customreport.infra.exec.ExecutionResult;
import com.customreport.infra.exec.SqlExecutor;
import com.customreport.module.datasource.entity.Datasource;
import com.customreport.module.datasource.mapper.DatasourceMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * SqlExecutor 集合参数的真实 JDBC 回归。
 *
 * <p>单元测试只验证占位符文本展开；本测试确认展开后的多个 {@code ?}
 * 在 PostgreSQL PreparedStatement 上绑定顺序正确，并验证空集合 fail-closed。</p>
 */
class SqlExecutorIntegrationTest extends AbstractIntegrationTest {

    @Autowired private SqlExecutor sqlExecutor;
    @Autowired private DatasourceMapper datasourceMapper;
    @Autowired private CryptoUtil crypto;

    @Value("${spring.datasource.url}")
    private String datasourceUrl;

    @Value("${spring.datasource.username}")
    private String datasourceUsername;

    @Value("${spring.datasource.password}")
    private String datasourcePassword;

    private Long createExecutableDatasource() {
        Datasource ds = new Datasource();
        ds.setName("SqlExecSetDS " + System.nanoTime());
        ds.setDbType("postgresql");
        ds.setJdbcUrl(datasourceUrl);
        ds.setUsername(datasourceUsername);
        ds.setPasswordEnc(crypto.encrypt(datasourcePassword));
        ds.setDriverClass("org.postgresql.Driver");
        ds.setMaxPoolSize(5);
        ds.setStatus(1);
        ds.setCreatedAt(LocalDateTime.now());
        ds.setUpdatedAt(LocalDateTime.now());
        datasourceMapper.insert(ds);
        return ds.getId();
    }

    @Test
    void collectionParameterExpandsIntoRealJdbcPlaceholders() {
        Long datasourceId = createExecutableDatasource();
        String sql = """
            SELECT x FROM
              (SELECT 1 AS x UNION ALL SELECT 2 UNION ALL SELECT 3) t
            WHERE x IN (#{ids}) ORDER BY x
            """;

        ExecutionResult result = sqlExecutor.execute(
            datasourceId, sql, Map.of("ids", List.of(1, 3)), 10, 10, null, false);

        assertThat(result.getTotal()).isEqualTo(2);
        assertThat(result.getRows())
            .extracting(row -> ((Number) row.get(0)).intValue())
            .containsExactly(1, 3);
    }

    @Test
    void emptyCollectionReturnsNoRowsInsteadOfAllRows() {
        Long datasourceId = createExecutableDatasource();
        String sql = """
            SELECT x FROM
              (SELECT 1 AS x UNION ALL SELECT 2 UNION ALL SELECT 3) t
            WHERE x IN (#{ids}) ORDER BY x
            """;

        ExecutionResult result = sqlExecutor.execute(
            datasourceId, sql, Map.of("ids", List.of()), 10, 10, null, false);

        assertThat(result.getTotal()).isZero();
        assertThat(result.getRows()).isEmpty();
    }
}
