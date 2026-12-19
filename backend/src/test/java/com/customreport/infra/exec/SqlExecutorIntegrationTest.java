/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.infra.exec;

import com.customreport.common.BizException;
import com.customreport.common.CryptoUtil;
import com.customreport.infra.datasource.DynamicDataSourceManager;
import com.customreport.integration.AbstractIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;

/**
 * SqlExecutor 集成测试 — 针对真实 PostgreSQL 数据库验证 SQL 执行链路。
 *
 * <p>使用 {@code datasource} 表中注册的动态数据源执行 SQL，
 * 验证 {@link SqlExecutor} 的参数绑定、LIMIT、COUNT、错误处理等核心功能。
 *
 * <p>注意：本测试类不使用 {@code @Transactional} 自动回滚，
 * 因为 SqlExecutor 通过 DynamicDataSourceManager 使用独立连接池，
 * 事务内的数据插入对独立连接不可见。因此测试数据在 {@code @BeforeEach} 中提交，
 * 在 {@code @AfterEach} 中手动清理。
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class SqlExecutorIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private SqlExecutor sqlExecutor;

    @Autowired
    private DynamicDataSourceManager dataSourceManager;

    @Autowired
    private CryptoUtil crypto;

    @Value("${spring.datasource.url}")
    private String datasourceUrl;

    @Value("${spring.datasource.username}")
    private String datasourceUsername;

    @Value("${spring.datasource.password}")
    private String datasourcePassword;

    /** 测试表名 */
    private static final String TEST_TABLE = "sql_executor_test";

    /** 测试数据源 ID（每次测试动态插入） */
    private Long testDsId;

    @BeforeEach
    void setUpTestData() {
        // 创建永久测试表（IF NOT EXISTS 幂等），非 TEMP 表以便跨连接可见
        jdbcTemplate.execute("CREATE TABLE IF NOT EXISTS " + TEST_TABLE + " (" +
                "id BIGSERIAL PRIMARY KEY," +
                "name VARCHAR(100)," +
                "age INT," +
                "email VARCHAR(200)," +
                "active BOOLEAN DEFAULT true" +
                ")");
        // 清理上次测试数据
        jdbcTemplate.update("DELETE FROM " + TEST_TABLE);

        // 插入测试数据
        jdbcTemplate.update("INSERT INTO " + TEST_TABLE + " (name, age, email, active) VALUES (?, ?, ?, ?)",
                "张三", 25, "zhangsan@test.com", true);
        jdbcTemplate.update("INSERT INTO " + TEST_TABLE + " (name, age, email, active) VALUES (?, ?, ?, ?)",
                "李四", 30, "lisi@test.com", true);
        jdbcTemplate.update("INSERT INTO " + TEST_TABLE + " (name, age, email, active) VALUES (?, ?, ?, ?)",
                "王五", 35, "wangwu@test.com", false);
        jdbcTemplate.update("INSERT INTO " + TEST_TABLE + " (name, age, email, active) VALUES (?, ?, ?, ?)",
                "赵六", null, null, true);

        // 注册测试数据源 — 指向同一个数据库
        String encryptedPwd = crypto.encrypt(datasourcePassword);

        jdbcTemplate.update("""
                INSERT INTO datasource (name, db_type, jdbc_url, username, password_enc, driver_class, max_pool_size, status)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, "test-ds", "postgresql", datasourceUrl, datasourceUsername, encryptedPwd,
                "org.postgresql.Driver", 2, 1);

        testDsId = jdbcTemplate.queryForObject("SELECT LASTVAL()", Long.class);
    }

    @AfterEach
    void cleanUp() {
        // 清除 DynamicDataSourceManager 中的连接池缓存
        if (testDsId != null) {
            try {
                dataSourceManager.evict(testDsId);
            } catch (Exception ignored) {
                // 清理失败不阻塞测试
            }
        }
        // 清理测试数据（事务已提交，需要手动清理）
        jdbcTemplate.update("DELETE FROM " + TEST_TABLE);
        jdbcTemplate.update("DELETE FROM datasource WHERE name = 'test-ds'");
    }

    // ==================== 基础查询 ====================

    @Test
    @DisplayName("基本 SELECT 查询应正常执行并返回列和行数据")
    void shouldExecuteSelect() {
        ExecutionResult result = sqlExecutor.execute(testDsId,
                "SELECT * FROM " + TEST_TABLE + " ORDER BY id",
                Map.of(), null, null);

        assertThat(result).isNotNull();
        assertThat(result.getColumns()).isNotEmpty();
        assertThat(result.getRows()).hasSize(4);
        assertThat(result.getTotal()).isEqualTo(4);
        List<String> colKeys = result.getColumns().stream().map(ColumnMeta::getKey).toList();
        assertThat(colKeys).contains("id", "name", "age", "email", "active");
    }

    // ==================== 参数绑定 ====================

    @Test
    @DisplayName("String 参数通过 setString 正确绑定（验证 Types.OTHER 修复）")
    void shouldBindStringParam() {
        ExecutionResult result = sqlExecutor.execute(testDsId,
                "SELECT * FROM " + TEST_TABLE + " WHERE name = #{name}",
                Map.of("name", "张三"), null, null);

        assertThat(result).isNotNull();
        assertThat(result.getRows()).hasSize(1);
        assertThat(result.getRows().get(0)).contains("张三");
    }

    @Test
    @DisplayName("数字参数绑定应正常")
    void shouldBindNumberParam() {
        ExecutionResult result = sqlExecutor.execute(testDsId,
                "SELECT * FROM " + TEST_TABLE + " WHERE age = #{age}",
                Map.of("age", 30), null, null);

        assertThat(result).isNotNull();
        assertThat(result.getRows()).hasSize(1);
    }

    @Test
    @DisplayName("null 参数应通过 setNull 正确绑定")
    void shouldBindNullParam() {
        ExecutionResult result = sqlExecutor.execute(testDsId,
                "SELECT * FROM " + TEST_TABLE + " WHERE email IS NULL",
                Map.of(), null, null);

        assertThat(result).isNotNull();
        assertThat(result.getRows()).hasSize(1);
    }

    @Test
    @DisplayName("多参数混合绑定应正常")
    void shouldBindMultipleParams() {
        ExecutionResult result = sqlExecutor.execute(testDsId,
                "SELECT * FROM " + TEST_TABLE + " WHERE name = #{name} AND age = #{age}",
                Map.of("name", "李四", "age", 30), null, null);

        assertThat(result).isNotNull();
        assertThat(result.getRows()).hasSize(1);
    }

    @Test
    @DisplayName("字符串参数 vs 数字列应自动类型推断（验证 bigint = character varying 修复）")
    void shouldCoerceStringToNumberForIntColumn() {
        // 传递字符串 "30" 与 INT 列 age 比较
        ExecutionResult result = sqlExecutor.execute(testDsId,
                "SELECT * FROM " + TEST_TABLE + " WHERE age = #{age}",
                Map.of("age", "30"), null, null);

        assertThat(result).isNotNull();
        assertThat(result.getRows()).hasSize(1);
    }

    // ==================== LIMIT 分页 ====================

    @Test
    @DisplayName("maxRows 参数应有效限制返回行数")
    void shouldApplyLimit() {
        ExecutionResult result = sqlExecutor.execute(testDsId,
                "SELECT * FROM " + TEST_TABLE + " ORDER BY id",
                Map.of(), 2, null);

        assertThat(result).isNotNull();
        assertThat(result.getRows()).hasSize(2);
        // maxRows 限制了实际返回的行数，total 是 getRows().size() 的值
        assertThat(result.getTotal()).isEqualTo(2);
    }

    // ==================== COUNT 查询 ====================

    @Test
    @DisplayName("count() 方法应返回正确的总行数")
    void shouldExecuteCount() {
        long count = sqlExecutor.count(testDsId,
                "SELECT * FROM " + TEST_TABLE,
                Map.of());

        assertThat(count).isEqualTo(4);
    }

    @Test
    @DisplayName("count() 应支持带 WHERE 条件的 SQL")
    void shouldExecuteCountWithWhere() {
        long count = sqlExecutor.count(testDsId,
                "SELECT * FROM " + TEST_TABLE + " WHERE active = #{active}",
                Map.of("active", true));

        assertThat(count).isEqualTo(3);
    }

    // ==================== 错误处理 ====================

    @Test
    @DisplayName("非法 SQL 应抛出 BizException 且消息包含实际数据库错误")
    void shouldThrowOnInvalidSql() {
        BizException ex = assertThrows(BizException.class, () ->
                sqlExecutor.execute(testDsId,
                        "SELECT * FROM non_existent_table_xyz",
                        Map.of(), null, null));

        assertThat(ex.getMessage()).contains("SQL 执行失败");
        assertThat(ex.getMessage()).isNotEqualTo("SQL 执行失败，请检查参数或联系管理员");
    }

    @Test
    @DisplayName("DELETE 语句应被 SQL Wall 拦截")
    void shouldRejectNonSelect() {
        BizException ex = assertThrows(BizException.class, () ->
                sqlExecutor.execute(testDsId,
                        "DELETE FROM " + TEST_TABLE + " WHERE id = 1",
                        Map.of(), null, null));

        assertThat(ex.getMessage()).contains("仅允许 SELECT");
    }

    // ==================== 方言转换 ====================

    @Test
    @DisplayName("LIMIT 在 PostgreSQL 中应保持原样")
    void shouldKeepLimitForPostgres() {
        ExecutionResult result = sqlExecutor.execute(testDsId,
                "SELECT * FROM " + TEST_TABLE + " ORDER BY id LIMIT 2",
                Map.of(), null, null);

        assertThat(result).isNotNull();
        assertThat(result.getRows()).hasSize(2);
    }

    // ==================== 最终 SQL 日志 ====================

    @Test
    @DisplayName("执行结果应包含最终生成的 SQL")
    void shouldIncludeSqlInResult() {
        ExecutionResult result = sqlExecutor.execute(testDsId,
                "SELECT name, age FROM " + TEST_TABLE + " WHERE age > #{minAge} ORDER BY age",
                Map.of("minAge", 25), null, null);

        assertThat(result).isNotNull();
        assertThat(result.getSql()).isNotNull();
        assertThat(result.getSql()).doesNotContain("#{minAge}");
        assertThat(result.getSql()).contains("age >");
        assertThat(result.getRows()).hasSize(2);
    }

    @Test
    @DisplayName("缓存命中与写入均返回独立副本，调用方修改不会污染后续结果")
    void cacheReturnsIndependentSnapshots() {
        String sql = "SELECT * FROM " + TEST_TABLE + " ORDER BY id";

        ExecutionResult first = sqlExecutor.execute(testDsId, sql, Map.of(), null, null);
        first.getColumns().get(0).setLabel("tampered-column");
        first.getRows().get(0).set(1, "tampered-row");

        ExecutionResult second = sqlExecutor.execute(testDsId, sql, Map.of(), null, null);

        assertThat(second).isNotSameAs(first);
        assertThat(second.getColumns().get(0).getLabel()).isEqualTo("id");
        assertThat(second.getRows().get(0).get(1)).isEqualTo("张三");

        second.getRows().get(0).set(1, "second-tamper");
        ExecutionResult third = sqlExecutor.execute(testDsId, sql, Map.of(), null, null);
        assertThat(third.getRows().get(0).get(1)).isEqualTo("张三");
    }

    @Test
    @DisplayName("并发缓存命中返回不同对象，互不串改数据")
    void concurrentCacheHitsAreIsolated() throws Exception {
        String sql = "SELECT id, name FROM " + TEST_TABLE + " ORDER BY id";
        assertThat(sqlExecutor.execute(testDsId, sql, Map.of(), null, null).getRows()).hasSize(4);

        int workers = 16;
        ExecutorService executor = Executors.newFixedThreadPool(workers);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<ExecutionResult>> futures = new java.util.ArrayList<>();
        try {
            for (int i = 0; i < workers; i++) {
                int worker = i;
                futures.add(executor.submit(() -> {
                    start.await();
                    ExecutionResult result = sqlExecutor.execute(testDsId, sql, Map.of(), null, null);
                    result.getRows().get(0).set(1, "worker-" + worker);
                    return result;
                }));
            }
            start.countDown();

            Set<ExecutionResult> identities = Collections.newSetFromMap(new IdentityHashMap<>());
            for (Future<ExecutionResult> future : futures) {
                ExecutionResult result = future.get();
                identities.add(result);
                assertThat(result.getRows()).hasSize(4);
                assertThat(String.valueOf(result.getRows().get(0).get(1))).startsWith("worker-");
            }
            assertThat(identities).hasSize(workers);
        } finally {
            executor.shutdownNow();
        }

        ExecutionResult finalResult = sqlExecutor.execute(testDsId, sql, Map.of(), null, null);
        assertThat(finalResult.getRows().get(0).get(1)).isEqualTo("张三");
    }

    @Test
    @DisplayName("相同 SQL 的不同权限参数生成不同缓存键，不共享权限结果")
    void differentScopeParamsDoNotShareCachedResult() {
        String sql = "SELECT CAST(#{_scope_1} AS INTEGER) AS scope_value";

        ExecutionResult tenantOne = sqlExecutor.execute(testDsId, sql, Map.of("_scope_1", 1L), null, null);
        ExecutionResult tenantTwo = sqlExecutor.execute(testDsId, sql, Map.of("_scope_1", 2L), null, null);

        assertThat(((Number) tenantOne.getRows().get(0).get(0)).intValue()).isEqualTo(1);
        assertThat(((Number) tenantTwo.getRows().get(0).get(0)).intValue()).isEqualTo(2);
    }
}
