/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.unit;

import com.alibaba.druid.sql.ast.SQLStatement;
import com.alibaba.druid.sql.ast.statement.SQLSelectStatement;
import com.customreport.common.BizException;
import com.customreport.common.contract.DatasourceRuntimeStore;
import com.customreport.common.contract.DatasourceRuntimeStore.DatasourceRuntimeDescriptor;
import com.customreport.infra.datasource.DynamicDataSourceManager;
import com.customreport.infra.dialect.DialectFactory;
import com.customreport.infra.dialect.SqlDialect;
import com.customreport.infra.exec.ExecutionResult;
import com.customreport.infra.exec.SqlExecutor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * SqlExecutor 单元测试 — 核心逻辑验证
 *
 * 覆盖:
 * - replacePlaceholders: #{name} → ? 参数替换
 * - validateSelectOnly: SELECT-only 白名单
 * - coerceForJdbc: 字符串数字自动转换
 * - fixUnquotedIdentifiers: 别名自动修复
 * - transformSqlByDialect: 方言转换 (含 Oracle LIMIT → ROWNUM)
 * - 非 SELECT 语句拒绝 (INSERT/UPDATE/DELETE/DROP)
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("SqlExecutor — SQL 执行核心逻辑")
class SqlExecutorTest {

    @Mock
    private DynamicDataSourceManager dataSourceManager;

    @Mock
    private DialectFactory dialectFactory;

    @Mock
    private DatasourceRuntimeStore datasourceStore;

    private SqlExecutor sqlExecutor;

    @Mock
    private SqlDialect postgresqlDialect;

    @Mock
    private SqlDialect oracleDialect;

    @Mock
    private SqlDialect genericDialect;

    @BeforeEach
    void setUp() {
        datasourceStore = mock(DatasourceRuntimeStore.class);
        sqlExecutor = new SqlExecutor(dataSourceManager, dialectFactory, datasourceStore);

        // 默认: PostgreSQL 方言
        when(postgresqlDialect.name()).thenReturn("postgresql");
        when(postgresqlDialect.parseStatements(anyString())).thenAnswer(invocation -> {
            String sql = invocation.getArgument(0, String.class);
            return com.alibaba.druid.sql.SQLUtils.parseStatements(sql, com.alibaba.druid.DbType.postgresql);
        });

        when(oracleDialect.name()).thenReturn("oracle");
        when(oracleDialect.parseStatements(anyString())).thenAnswer(invocation -> {
            String sql = invocation.getArgument(0, String.class);
            return com.alibaba.druid.sql.SQLUtils.parseStatements(sql, com.alibaba.druid.DbType.oracle);
        });
        when(oracleDialect.wrapPage(anyString(), anyLong(), anyLong())).thenAnswer(invocation -> {
            String innerSql = invocation.getArgument(0, String.class);
            long offset = invocation.getArgument(1, Long.class);
            long limit = invocation.getArgument(2, Long.class);
            return "SELECT * FROM (" + innerSql + ") _t WHERE ROWNUM <= " + (offset + limit);
        });

        when(genericDialect.name()).thenReturn("generic");
        when(genericDialect.parseStatements(anyString())).thenAnswer(invocation -> {
            String sql = invocation.getArgument(0, String.class);
            return com.alibaba.druid.sql.SQLUtils.parseStatements(sql, com.alibaba.druid.DbType.other);
        });

        when(dialectFactory.of(anyLong())).thenReturn(postgresqlDialect);
    }

    // ===== 通过反射调用 private 方法 (纯函数可直接测试) =====

    private Object invokeReplacePlaceholdersResult(String template, Map<String, Object> params)
            throws Exception {
        Method m = SqlExecutor.class.getDeclaredMethod(
            "replacePlaceholders", String.class, Map.class);
        m.setAccessible(true);
        return m.invoke(sqlExecutor, template, params);
    }

    private String invokeReplacePlaceholders(String template) throws Exception {
        return invokeReplacePlaceholders(template, Map.of());
    }

    private String invokeReplacePlaceholders(String template, Map<String, Object> params)
            throws Exception {
        Object result = invokeReplacePlaceholdersResult(template, params);
        // ReplaceResult is a private record: record ReplaceResult(String sql, List<String> paramNames)
        // 需要通过字段访问 (record 字段与组件同名)
        java.lang.reflect.Field sqlField = result.getClass().getDeclaredField("sql");
        sqlField.setAccessible(true);
        return (String) sqlField.get(result);
    }

    @SuppressWarnings("unchecked")
    private List<String> invokeReplacePlaceholdersNames(String template) throws Exception {
        Object result = invokeReplacePlaceholdersResult(template, Map.of());
        java.lang.reflect.Field namesField = result.getClass().getDeclaredField("paramNames");
        namesField.setAccessible(true);
        return (List<String>) namesField.get(result);
    }

    @SuppressWarnings("unchecked")
    private List<Object> invokeReplacePlaceholdersValues(String template,
                                                          Map<String, Object> params) throws Exception {
        Object result = invokeReplacePlaceholdersResult(template, params);
        java.lang.reflect.Field valuesField = result.getClass().getDeclaredField("paramValues");
        valuesField.setAccessible(true);
        return (List<Object>) valuesField.get(result);
    }

    private String invokeFixUnquotedIdentifiers(String sql) throws Exception {
        Method m = SqlExecutor.class.getDeclaredMethod("fixUnquotedIdentifiers", String.class);
        m.setAccessible(true);
        return (String) m.invoke(sqlExecutor, sql);
    }

    private Object invokeCoerceForJdbc(Object v) throws Exception {
        Method m = SqlExecutor.class.getDeclaredMethod("coerceForJdbc", Object.class);
        m.setAccessible(true);
        return m.invoke(sqlExecutor, v);
    }

    private String invokeTransformSqlByDialect(Long datasourceId, String sql) throws Exception {
        Method m = SqlExecutor.class.getDeclaredMethod("transformSqlByDialect", Long.class, String.class);
        m.setAccessible(true);
        return (String) m.invoke(sqlExecutor, datasourceId, sql);
    }

    @Nested
    @DisplayName("参数替换 replacePlaceholders")
    class PlaceholderTests {

        @Test
        @DisplayName("单参数替换: #{userId} → ?")
        void singleParamReplacement() throws Exception {
            String sql = invokeReplacePlaceholders("SELECT * FROM users WHERE id = #{userId}");
            assertThat(sql).isEqualTo("SELECT * FROM users WHERE id = ?");
            List<String> names = invokeReplacePlaceholdersNames("SELECT * FROM users WHERE id = #{userId}");
            assertThat(names).containsExactly("userId");
        }

        @Test
        @DisplayName("多参数替换: 保持出现顺序")
        void multiParamReplacement() throws Exception {
            String template = "SELECT * FROM t WHERE a = #{x} AND b = #{y} OR c = #{z}";
            assertThat(invokeReplacePlaceholders(template))
                .isEqualTo("SELECT * FROM t WHERE a = ? AND b = ? OR c = ?");
            assertThat(invokeReplacePlaceholdersNames(template))
                .containsExactly("x", "y", "z");
        }

        @Test
        @DisplayName("无占位符: SQL 原样返回")
        void noPlaceholder() throws Exception {
            String template = "SELECT 1";
            assertThat(invokeReplacePlaceholders(template)).isEqualTo(template);
            assertThat(invokeReplacePlaceholdersNames(template)).isEmpty();
        }

        @Test
        @DisplayName("空字符串模板")
        void emptyTemplate() throws Exception {
            assertThat(invokeReplacePlaceholders("")).isEqualTo("");
            assertThat(invokeReplacePlaceholdersNames("")).isEmpty();
        }

        @Test
        @DisplayName("占位符含空格: #{ userId } → 去空格后提取名称")
        void placeholderWithSpaces() throws Exception {
            assertThat(invokeReplacePlaceholdersNames("SELECT * WHERE id = #{ userId }"))
                .containsExactly("userId");
        }

        @Test
        @DisplayName("同一参数多次出现: 每次都替换为 ?，名称列表含重复")
        void repeatedPlaceholder() throws Exception {
            String template = "SELECT * FROM t WHERE a = #{x} OR a = #{x}";
            assertThat(invokeReplacePlaceholders(template, Map.of("x", 7L)))
                .isEqualTo("SELECT * FROM t WHERE a = ? OR a = ?");
            Object result = invokeReplacePlaceholdersResult(template, Map.of("x", 7L));
            java.lang.reflect.Field namesField = result.getClass().getDeclaredField("paramNames");
            namesField.setAccessible(true);
            java.lang.reflect.Field valuesField = result.getClass().getDeclaredField("paramValues");
            valuesField.setAccessible(true);
            assertThat((List<String>) namesField.get(result)).containsExactly("x", "x");
            assertThat((List<Object>) valuesField.get(result)).containsExactly(7L, 7L);
        }

        @Test
        @DisplayName("集合参数展开为多个 JDBC 参数")
        void collectionExpandsIntoMultipleParameters() throws Exception {
            Map<String, Object> params = Map.of("ids", List.of(1L, 2L, 3L));
            String template = "SELECT * FROM t WHERE id IN (#{ids})";

            assertThat(invokeReplacePlaceholders(template, params))
                .isEqualTo("SELECT * FROM t WHERE id IN (?, ?, ?)");
            assertThat(invokeReplacePlaceholdersValues(template, params))
                .containsExactly(1L, 2L, 3L);
        }

        @Test
        @DisplayName("数组参数展开为多个 JDBC 参数")
        void arrayExpandsIntoMultipleParameters() throws Exception {
            Map<String, Object> params = Map.of("ids", new int[]{4, 5});
            String template = "SELECT * FROM t WHERE id IN (#{ids})";

            assertThat(invokeReplacePlaceholders(template, params))
                .isEqualTo("SELECT * FROM t WHERE id IN (?, ?)");
            assertThat(invokeReplacePlaceholdersValues(template, params))
                .containsExactly(4, 5);
        }

        @Test
        @DisplayName("空集合生成 IN (NULL)，且不绑定参数")
        void emptyCollectionFailsClosedWithoutParameters() throws Exception {
            Map<String, Object> params = Map.of("ids", List.of());
            String template = "SELECT * FROM t WHERE id IN (#{ids})";

            assertThat(invokeReplacePlaceholders(template, params))
                .isEqualTo("SELECT * FROM t WHERE id IN (NULL)");
            assertThat(invokeReplacePlaceholdersValues(template, params)).isEmpty();
        }
    }

    @Nested
    @DisplayName("SQL 白名单验证 validateSelectOnly")
    class SelectOnlyTests {

        @Test
        @DisplayName("SELECT 语句通过验证")
        void selectPasses() {
            when(datasourceStore.findRuntime(anyLong())).thenReturn(null);
            // SELECT 语句不会抛异常 (会到连接层失败，因为 mock 没有 HikariDataSource)
            // 但不会抛 BizException "仅允许 SELECT"
            assertThatThrownBy(() -> sqlExecutor.execute(1L,
                "SELECT * FROM users WHERE id = #{id}",
                Map.of("id", 1), null, null))
                .isNotInstanceOf(BizException.class);
        }

        @Test
        @DisplayName("INSERT 语句被拒绝")
        void insertRejected() {
            when(datasourceStore.findRuntime(anyLong())).thenReturn(null);
            assertThatThrownBy(() -> sqlExecutor.execute(1L,
                "INSERT INTO users (name) VALUES (#{name})",
                Map.of("name", "test"), null, null))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("仅允许 SELECT");
        }

        @Test
        @DisplayName("UPDATE 语句被拒绝")
        void updateRejected() {
            when(datasourceStore.findRuntime(anyLong())).thenReturn(null);
            assertThatThrownBy(() -> sqlExecutor.execute(1L,
                "UPDATE users SET name = #{name} WHERE id = #{id}",
                Map.of("name", "test", "id", 1), null, null))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("仅允许 SELECT");
        }

        @Test
        @DisplayName("DELETE 语句被拒绝")
        void deleteRejected() {
            when(datasourceStore.findRuntime(anyLong())).thenReturn(null);
            assertThatThrownBy(() -> sqlExecutor.execute(1L,
                "DELETE FROM users WHERE id = #{id}",
                Map.of("id", 1), null, null))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("仅允许 SELECT");
        }

        @Test
        @DisplayName("DROP TABLE 被拒绝")
        void dropRejected() {
            when(datasourceStore.findRuntime(anyLong())).thenReturn(null);
            assertThatThrownBy(() -> sqlExecutor.execute(1L,
                "DROP TABLE users", null, null, null))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("仅允许 SELECT");
        }

        @Test
        @DisplayName("TRUNCATE 被拒绝")
        void truncateRejected() {
            when(datasourceStore.findRuntime(anyLong())).thenReturn(null);
            assertThatThrownBy(() -> sqlExecutor.execute(1L,
                "TRUNCATE TABLE users", null, null, null))
                .isInstanceOf(BizException.class);
        }

        @Test
        @DisplayName("ALTER TABLE 被拒绝")
        void alterRejected() {
            when(datasourceStore.findRuntime(anyLong())).thenReturn(null);
            assertThatThrownBy(() -> sqlExecutor.execute(1L,
                "ALTER TABLE users ADD COLUMN x INT", null, null, null))
                .isInstanceOf(BizException.class);
        }

        @Test
        @DisplayName("多语句拼接被拒绝")
        void multipleStatementsRejected() {
            assertThatThrownBy(() -> sqlExecutor.validateSelectOnlySql(
                1L, "SELECT * FROM users; DELETE FROM users"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("单条 SELECT");
        }

        @Test
        @DisplayName("注释后跟 DML 被拒绝")
        void commentThenDmlRejected() {
            assertThatThrownBy(() -> sqlExecutor.validateSelectOnlySql(
                1L, "-- SELECT\nDELETE FROM users"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("仅允许 SELECT");
        }

        @Test
        @DisplayName("大小写混合 SELECT 通过")
        void mixedCaseSelectPasses() {
            assertThatCode(() -> sqlExecutor.validateSelectOnlySql(
                1L, "sElEcT id FROM users"))
                .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("普通 CTE 查询通过")
        void plainCtePasses() {
            assertThatCode(() -> sqlExecutor.validateSelectOnlySql(
                1L, "WITH active AS (SELECT id FROM users WHERE enabled = 1) SELECT * FROM active"))
                .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("含写操作的数据修改 CTE 被拒绝")
        void dataModifyingCteRejected() {
            assertThatThrownBy(() -> sqlExecutor.validateSelectOnlySql(1L,
                "WITH deleted AS (DELETE FROM users RETURNING id) SELECT * FROM deleted"))
                .isInstanceOf(BizException.class);
        }

        @Test
        @DisplayName("Oracle 特殊字符别名修复后通过")
        void oracleAliasRepairPasses() {
            when(dialectFactory.of(1L)).thenReturn(oracleDialect);
            assertThatCode(() -> sqlExecutor.validateSelectOnlySql(
                1L, "SELECT name AS 统计（人次） FROM users"))
                .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("所有解析器失败时 fail-closed")
        void parserFailureRejected() {
            when(postgresqlDialect.parseStatements(anyString()))
                .thenThrow(new IllegalArgumentException("parser unavailable"));

            assertThatThrownBy(() -> sqlExecutor.validateSelectOnlySql(
                1L, "SELECT FROM users"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("无法完成只读安全校验");
        }

        @Test
        @DisplayName("解析失败但以 SELECT 开头也必须拒绝")
        void selectPrefixDoesNotBypassParserFailure() {
            when(postgresqlDialect.parseStatements(anyString()))
                .thenThrow(new IllegalArgumentException("parser unavailable"));

            assertThatThrownBy(() -> sqlExecutor.validateSelectOnlySql(
                1L, "SELECT FROM /* unparsable */ users"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("无法完成只读安全校验");
        }
    }

    @Nested
    @DisplayName("方言转换 transformSqlByDialect")
    class DialectTransformTests {

        @Test
        @DisplayName("PostgreSQL: 含 LIMIT 不转换 (原生支持)")
        void postgresLimitNotTransformed() throws Exception {
            when(datasourceStore.findRuntime(anyLong())).thenReturn(
                new DatasourceRuntimeDescriptor(1L, "fixture", "postgresql", "jdbc:postgresql://fixture", "fixture", "", "org.postgresql.Driver", 1, 1));
            when(dialectFactory.of(anyLong())).thenReturn(postgresqlDialect);
            String sql = "SELECT * FROM users LIMIT 100";
            String result = invokeTransformSqlByDialect(1L, sql);
            // PostgreSQL 原生支持 LIMIT，不应包装 ROWNUM
            assertThat(result).contains("LIMIT 100");
            assertThat(result).doesNotContain("ROWNUM");
        }

        @Test
        @DisplayName("Oracle: LIMIT 被转换为 ROWNUM")
        void oracleLimitTransformedToRownum() throws Exception {
            when(datasourceStore.findRuntime(anyLong())).thenReturn(
                new DatasourceRuntimeDescriptor(1L, "fixture", "postgresql", "jdbc:postgresql://fixture", "fixture", "", "org.postgresql.Driver", 1, 1));
            when(dialectFactory.of(anyLong())).thenReturn(oracleDialect);
            String sql = "SELECT * FROM users LIMIT 100";
            String result = invokeTransformSqlByDialect(1L, sql);
            // 应调用 wrapPage，结果含 ROWNUM
            assertThat(result).contains("ROWNUM");
            assertThat(result).doesNotContain("LIMIT 100");
            verify(oracleDialect).wrapPage(anyString(), eq(0L), eq(100L));
        }

        @Test
        @DisplayName("Oracle: LIMIT + OFFSET 都转换")
        void oracleLimitOffsetTransformed() throws Exception {
            when(datasourceStore.findRuntime(anyLong())).thenReturn(
                new DatasourceRuntimeDescriptor(1L, "fixture", "postgresql", "jdbc:postgresql://fixture", "fixture", "", "org.postgresql.Driver", 1, 1));
            when(dialectFactory.of(anyLong())).thenReturn(oracleDialect);
            String sql = "SELECT * FROM users LIMIT 50 OFFSET 10";
            String result = invokeTransformSqlByDialect(1L, sql);
            assertThat(result).contains("ROWNUM");
            assertThat(result).doesNotContain("LIMIT 50");
            verify(oracleDialect).wrapPage(anyString(), eq(10L), eq(50L));
        }

        @Test
        @DisplayName("无 LIMIT 子句: 不触发方言转换")
        void noLimitNoTransform() throws Exception {
            when(datasourceStore.findRuntime(anyLong())).thenReturn(
                new DatasourceRuntimeDescriptor(1L, "fixture", "postgresql", "jdbc:postgresql://fixture", "fixture", "", "org.postgresql.Driver", 1, 1));
            when(dialectFactory.of(anyLong())).thenReturn(oracleDialect);
            String sql = "SELECT * FROM users WHERE id = 1";
            String result = invokeTransformSqlByDialect(1L, sql);
            assertThat(result).doesNotContain("ROWNUM");
            assertThat(result).isEqualTo(sql);
        }

        @Test
        @DisplayName("数据源为 null: 返回别名修复后的 SQL (不转换)")
        void nullDatasourceReturnsFixedSql() throws Exception {
            when(datasourceStore.findRuntime(anyLong())).thenReturn(null);
            String sql = "SELECT * FROM users LIMIT 100";
            String result = invokeTransformSqlByDialect(1L, sql);
            // 数据源为 null 直接返回 (别名修复后)
            assertThat(result).contains("LIMIT 100");
        }

        @Test
        @DisplayName("LIMIT 大小写不敏感: limit/Limit 都能匹配")
        void limitCaseInsensitive() throws Exception {
            when(datasourceStore.findRuntime(anyLong())).thenReturn(
                new DatasourceRuntimeDescriptor(1L, "fixture", "postgresql", "jdbc:postgresql://fixture", "fixture", "", "org.postgresql.Driver", 1, 1));
            when(dialectFactory.of(anyLong())).thenReturn(oracleDialect);
            String sql = "SELECT * FROM users limit 100";
            String result = invokeTransformSqlByDialect(1L, sql);
            assertThat(result).contains("ROWNUM");
            verify(oracleDialect).wrapPage(anyString(), eq(0L), eq(100L));
        }
    }

    @Nested
    @DisplayName("别名修复 fixUnquotedIdentifiers")
    class FixUnquotedIdentifiersTests {

        @Test
        @DisplayName("英文括号别名: AS xxx(xxx) → AS \"xxx(xxx)\"")
        void fixEnglishParentheses() throws Exception {
            String sql = "SELECT name AS 中文(含括号) FROM users";
            String result = invokeFixUnquotedIdentifiers(sql);
            assertThat(result).contains("AS \"中文(含括号)\"");
        }

        @Test
        @DisplayName("中文圆括号别名: AS xxx（...） → AS \"xxx（...）\"")
        void fixChineseParentheses() throws Exception {
            String sql = "SELECT name AS 统计（人次） FROM users";
            String result = invokeFixUnquotedIdentifiers(sql);
            assertThat(result).contains("AS \"统计（人次）\"");
        }

        @Test
        @DisplayName("中文方括号别名: AS xxx【...】 → AS \"xxx【...】\"")
        void fixChineseBrackets() throws Exception {
            String sql = "SELECT name AS 数据【月】 FROM users";
            String result = invokeFixUnquotedIdentifiers(sql);
            assertThat(result).contains("AS \"数据【月】\"");
        }

        @Test
        @DisplayName("无特殊字符别名: 原样返回")
        void noSpecialChars() throws Exception {
            String sql = "SELECT name AS username FROM users";
            assertThat(invokeFixUnquotedIdentifiers(sql)).isEqualTo(sql);
        }

        @Test
        @DisplayName("已加引号别名: 不重复加引号")
        void alreadyQuoted() throws Exception {
            String sql = "SELECT name AS \"中文(含括号)\" FROM users";
            String result = invokeFixUnquotedIdentifiers(sql);
            // 已有引号的不应被再次处理
            assertThat(result).isEqualTo(sql);
        }

        @Test
        @DisplayName("null/空字符串: 原样返回")
        void nullOrEmpty() throws Exception {
            assertThat(invokeFixUnquotedIdentifiers(null)).isNull();
            assertThat(invokeFixUnquotedIdentifiers("")).isEqualTo("");
        }
    }

    @Nested
    @DisplayName("JDBC 参数类型转换 coerceForJdbc")
    class CoerceForJdbcTests {

        @Test
        @DisplayName("字符串整数 → Long")
        void stringIntegerToLong() throws Exception {
            assertThat(invokeCoerceForJdbc("123")).isInstanceOf(Long.class).isEqualTo(123L);
            assertThat(invokeCoerceForJdbc("-1")).isInstanceOf(Long.class).isEqualTo(-1L);
            assertThat(invokeCoerceForJdbc("13800001234")).isInstanceOf(Long.class).isEqualTo(13800001234L);
        }

        @Test
        @DisplayName("字符串浮点 → Double")
        void stringFloatToDouble() throws Exception {
            assertThat(invokeCoerceForJdbc("3.14")).isInstanceOf(Double.class).isEqualTo(3.14);
            assertThat(invokeCoerceForJdbc("-0.5")).isInstanceOf(Double.class).isEqualTo(-0.5);
        }

        @Test
        @DisplayName("非数字字符串: 原样返回")
        void nonNumericStringUnchanged() throws Exception {
            String s = "hello";
            Object result = invokeCoerceForJdbc(s);
            assertThat(result).isEqualTo(s);
        }

        @Test
        @DisplayName("空字符串: 原样返回")
        void emptyStringUnchanged() throws Exception {
            Object result = invokeCoerceForJdbc("");
            assertThat(result).isEqualTo("");
        }

        @Test
        @DisplayName("null: 原样返回")
        void nullUnchanged() throws Exception {
            assertThat(invokeCoerceForJdbc(null)).isNull();
        }

        @Test
        @DisplayName("非字符串类型 (Integer/Long/Boolean): 原样返回")
        void nonStringTypesUnchanged() throws Exception {
            Integer i = 42;
            assertThat(invokeCoerceForJdbc(i)).isSameAs(i);
            Boolean b = Boolean.TRUE;
            assertThat(invokeCoerceForJdbc(b)).isSameAs(b);
        }
    }
}
