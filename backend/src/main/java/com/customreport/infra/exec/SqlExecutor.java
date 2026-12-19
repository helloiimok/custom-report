/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.infra.exec;

import com.alibaba.druid.sql.SQLUtils;
import com.alibaba.druid.DbType;
import com.alibaba.druid.sql.ast.SQLObject;
import com.alibaba.druid.sql.ast.SQLStatement;
import com.alibaba.druid.sql.ast.statement.SQLDeleteStatement;
import com.alibaba.druid.sql.ast.statement.SQLInsertStatement;
import com.alibaba.druid.sql.ast.statement.SQLMergeStatement;
import com.alibaba.druid.sql.ast.statement.SQLSelectStatement;
import com.alibaba.druid.sql.ast.statement.SQLUpdateStatement;
import com.alibaba.druid.sql.visitor.SQLASTVisitorAdapter;
import com.customreport.infra.dialect.DialectFactory;
import com.customreport.infra.dialect.SqlDialect;
import com.customreport.common.BizException;
import com.customreport.infra.datasource.DynamicDataSourceManager;
import com.customreport.common.contract.DatasourceRuntimeStore;
import com.customreport.common.contract.DatasourceRuntimeStore.DatasourceRuntimeDescriptor;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.fasterxml.jackson.databind.JsonNode;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Component
@RequiredArgsConstructor
public class SqlExecutor {

    private static final Pattern PLACEHOLDER = Pattern.compile("#\\{([^}]+)\\}");
    private static final Pattern LIMIT_PATTERN = Pattern.compile("\\bLIMIT\\s+(\\d+)(?:\\s+OFFSET\\s+(\\d+))?", Pattern.CASE_INSENSITIVE);
    private static final int DEFAULT_MAX_ROWS = 10000;
    private static final int DEFAULT_TIMEOUT_SEC = 30;

    private final DynamicDataSourceManager dataSourceManager;
    private final DialectFactory dialectFactory;
    private final DatasourceRuntimeStore datasourceStore;

    /** Phase 5: 查询结果缓存 */
    private Cache<String, ExecutionResult> queryCache;

    /** Phase 5: 缓存配置（外化到 application.yml 的 app.cache.*） */
    @Value("${app.cache.maximum-size:500}")
    private long cacheMaximumSize;
    @Value("${app.cache.expire-minutes:5}")
    private long cacheExpireMinutes;

    @PostConstruct
    void initCache() {
        queryCache = Caffeine.newBuilder()
            .maximumSize(cacheMaximumSize)
            .expireAfterWrite(cacheExpireMinutes, TimeUnit.MINUTES)
            .recordStats()
            .build();
        log.info("🔧 查询缓存初始化完成: maximumSize={}, expireAfterWrite={}min", cacheMaximumSize, cacheExpireMinutes);
    }

    /** 带缓存的执行入口 */
    public ExecutionResult execute(Long datasourceId, String sqlTemplate,
                                   Map<String, Object> params, Integer maxRows, Integer timeoutSec) {
        return execute(datasourceId, sqlTemplate, params, maxRows, timeoutSec, null, true);
    }

    public ExecutionResult execute(Long datasourceId, String sqlTemplate,
                                   Map<String, Object> params, Integer maxRows, Integer timeoutSec,
                                   Integer offset, boolean useCache) {
        if (useCache && queryCache != null) {
            String cacheKey = buildCacheKey(datasourceId, sqlTemplate, params, maxRows, offset);
            ExecutionResult cached = queryCache.getIfPresent(cacheKey);
            if (cached != null) {
                log.debug("【缓存命中】key={}", cacheKey);
                return copyExecutionResult(cached);
            }
            ExecutionResult result = doExecute(datasourceId, sqlTemplate, params, maxRows, timeoutSec, offset);
            // 缓存只保留数据库原始快照；调用方拿到独立副本做脱敏、字典与样式处理。
            queryCache.put(cacheKey, copyExecutionResult(result));
            return copyExecutionResult(result);
        }
        return doExecute(datasourceId, sqlTemplate, params, maxRows, timeoutSec, offset);
    }

    /** 实际的 SQL 执行逻辑 */
    private ExecutionResult doExecute(Long datasourceId, String sqlTemplate,
                                   Map<String, Object> params, Integer maxRows, Integer timeoutSec, Integer offset) {
        int limit = maxRows != null && maxRows > 0 ? Math.min(maxRows, DEFAULT_MAX_ROWS) : DEFAULT_MAX_ROWS;
        int timeout = timeoutSec != null && timeoutSec > 0 ? timeoutSec : DEFAULT_TIMEOUT_SEC;
        boolean useOffsetPagination = offset != null && offset > 0;

        // 1. 替换 #{name} → ?，并按出现顺序抽取参数名
        ReplaceResult replaced = replacePlaceholders(sqlTemplate, params);
        log.debug("【SQL 原始模板】：{}", sqlTemplate);
        log.debug("【SQL 参数替换后】：{}", replaced.sql);


        // 1.5. 游标分页：在 SQL 末尾追加 LIMIT n OFFSET m（方言转换会自动处理 Oracle）
        String sqlWithPagination = replaced.sql;
        if (useOffsetPagination) {
            sqlWithPagination = appendLimitOffset(replaced.sql, limit, offset);
            log.info("【游标分页】追加 LIMIT {} OFFSET {} -> {}", limit, offset, sqlWithPagination);
        }
        // 1.5. 数据库方言特定的SQL转换 (LIMIT -> ROWNUM 等)
        String transformedSql = transformSqlByDialect(datasourceId, sqlWithPagination);
        log.debug("【SQL 方言转换后】：{}", transformedSql);

        // 2. Druid 解析 + SQL Wall（白名单：只允许 SELECT）
        validateSelectOnly(datasourceId, transformedSql);
        log.debug("【SQL 验证通过】");

        // 3. 拿数据源连接
        HikariDataSource ds = dataSourceManager.get(datasourceId);

        long start = System.currentTimeMillis();
        try (Connection conn = ds.getConnection();
             PreparedStatement ps = conn.prepareStatement(transformedSql)) {
            ps.setQueryTimeout(timeout);
            if (!useOffsetPagination) {
                ps.setMaxRows(limit);
            }
            log.info("【SQL 最终执行】：{}", transformedSql);

            // 4. 按出现顺序绑定参数
            for (int i = 0; i < replaced.paramValues.size(); i++) {
                String name = replaced.paramNames.get(i);
                Object value = replaced.paramValues.get(i);
                bindParam(ps, i + 1, value);
                log.debug("【参数绑定】 位置:{}, 名称:{}, 值:{}", i + 1, name, value);
            }

            // 5. 执行
            try (ResultSet rs = ps.executeQuery()) {
                ResultSetMetaData meta = rs.getMetaData();
                int colCount = meta.getColumnCount();
                List<ColumnMeta> columns = new ArrayList<>();
                for (int i = 1; i <= colCount; i++) {
                    String label = meta.getColumnLabel(i);
                    columns.add(new ColumnMeta(label, label, meta.getColumnTypeName(i)));
                }
                List<List<Object>> rows = new ArrayList<>();
                while (rs.next()) {
                    List<Object> row = new ArrayList<>(colCount);
                    for (int i = 1; i <= colCount; i++) {
                        row.add(rs.getObject(i));
                    }
                    rows.add(row);
                }
                long duration = System.currentTimeMillis() - start;
                log.info("✅ SQL 执行完成 datasource={}, rows={}, duration={}ms, offset={}", datasourceId, rows.size(), duration, offset);
                return new ExecutionResult(columns, rows, rows.size(), duration, transformedSql);
            }
        } catch (SQLException e) {
            log.error("❌ SQL 执行失败 datasource={}", datasourceId, e);
            log.error("❌ 最终生成的SQL: {}", transformedSql);
            // 安全加固: 脱敏后向外传递数据库错误类型（去掉引号内的表名列名等 schema 细节）
            String cleanMsg = e.getMessage();
            if (cleanMsg == null) cleanMsg = "未知数据库错误";
            cleanMsg = cleanMsg.replaceAll("['\"][^'\"]*['\"]", "");
            throw new BizException(500, "SQL 执行失败: " + cleanMsg.trim(),
                    Map.of("sql", transformedSql));
        }
    }

    /** 在 SQL 末尾追加 LIMIT n OFFSET m 子句 */
    private String appendLimitOffset(String sql, int limit, Integer offset) {
        String trimmed = sql.trim();
        if (trimmed.endsWith(";")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1).trim();
        }
        Matcher m = LIMIT_PATTERN.matcher(trimmed);
        if (m.find()) {
            return trimmed;
        }
        return trimmed + " LIMIT " + limit + " OFFSET " + offset;
    }


    // ===== Phase 5: 查询缓存 =====

    public void clearCache() {
        if (queryCache != null) {
            queryCache.invalidateAll();
            // 重建 cache 以重置统计（Caffeine stats 累计不可单独清零）
            queryCache = Caffeine.newBuilder()
                .maximumSize(cacheMaximumSize)
                .expireAfterWrite(cacheExpireMinutes, TimeUnit.MINUTES)
                .recordStats()
                .build();
        }
        log.info("查询缓存已清空(统计已重置)");
    }

    /** 按数据源清缓存（数据源结构变更时用） */
    public void clearCacheByDatasource(Long datasourceId) {
        if (queryCache == null) return;
        String prefix = "cache:" + datasourceId + ":";
        queryCache.asMap().keySet().removeIf(k -> k.startsWith(prefix));
        log.info("已清空数据源 {} 的查询缓存", datasourceId);
    }

    /** 按 SQL 清缓存（报表定义变更时用） */
    public void clearCacheBySql(Long datasourceId, String sqlTemplate) {
        if (queryCache == null || sqlTemplate == null) return;
        String prefix = "cache:" + datasourceId + ":" + md5(sqlTemplate) + ":";
        queryCache.asMap().keySet().removeIf(k -> k.startsWith(prefix));
        log.info("已清空数据源 {} 指定 SQL 的查询缓存", datasourceId);
    }

    public Map<String, Object> cacheStats() {
        if (queryCache == null) return Map.of("status", "未初始化");
        var stats = queryCache.stats();
        Map<String, Object> result = new HashMap<>();
        result.put("size", queryCache.estimatedSize());
        result.put("hitCount", stats.hitCount());
        result.put("missCount", stats.missCount());
        result.put("hitRate", stats.hitRate());
        result.put("requestCount", stats.requestCount());
        result.put("evictionCount", stats.evictionCount());
        return result;
    }

    public List<String> cacheKeys() {
        if (queryCache == null) return List.of();
        return queryCache.asMap().keySet().stream().sorted().toList();
    }

    String buildCacheKey(Long datasourceId, String sqlTemplate,
                          Map<String, Object> params, Integer maxRows, Integer offset) {
        String sqlMd5 = md5(sqlTemplate);
        String paramMd5 = md5(sortedParamString(params));
        return "cache:" + datasourceId + ":" + sqlMd5 + ":" + paramMd5 + ":" + (maxRows != null ? maxRows : "default") + ":o" + (offset != null ? offset : 0);
    }

    private static String sortedParamString(Map<String, Object> params) {
        if (params == null || params.isEmpty()) return "";
        return params.entrySet().stream()
            .sorted(Map.Entry.comparingByKey())
            .map(e -> e.getKey() + "=" + (e.getValue() != null ? e.getValue().toString() : "null"))
            .collect(java.util.stream.Collectors.joining("&"));
    }

    private static String md5(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] digest = md.digest(input.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            return Integer.toHexString(input.hashCode());
        }
    }

    static ExecutionResult copyExecutionResult(ExecutionResult source) {
        if (source == null) return null;
        List<ColumnMeta> columns = new ArrayList<>();
        if (source.getColumns() != null) {
            for (ColumnMeta column : source.getColumns()) {
                if (column == null) {
                    columns.add(null);
                } else {
                    columns.add(new ColumnMeta(column.getKey(), column.getLabel(), column.getType()));
                }
            }
        }

        List<List<Object>> rows = new ArrayList<>();
        if (source.getRows() != null) {
            for (List<Object> row : source.getRows()) {
                rows.add(row == null ? null : new ArrayList<>(row));
            }
        }

        ExecutionResult copy = new ExecutionResult(
            columns,
            rows,
            source.getTotal(),
            source.getDurationMs(),
            source.getSql()
        );
        copy.setStyleDefs(copyStyleDefs(source.getStyleDefs()));
        copy.setCellStyles(copyCellStyles(source.getCellStyles()));
        return copy;
    }

    private static List<JsonNode> copyStyleDefs(List<JsonNode> styleDefs) {
        if (styleDefs == null) return null;
        List<JsonNode> copy = new ArrayList<>(styleDefs.size());
        for (JsonNode styleDef : styleDefs) {
            copy.add(styleDef == null ? null : styleDef.deepCopy());
        }
        return copy;
    }

    private static Map<String, List<int[]>> copyCellStyles(Map<String, List<int[]>> cellStyles) {
        if (cellStyles == null) return null;
        Map<String, List<int[]>> copy = new LinkedHashMap<>();
        for (Map.Entry<String, List<int[]>> entry : cellStyles.entrySet()) {
            List<int[]> cells = new ArrayList<>();
            if (entry.getValue() != null) {
                for (int[] cell : entry.getValue()) {
                    cells.add(cell == null ? null : cell.clone());
                }
            }
            copy.put(entry.getKey(), cells);
        }
        return copy;
    }

    /**
     * M7-C 大数据量导出: 游标流式查询, 逐批回调, 不全量加载进内存。
     * <p>
     * 关键点:
     * - autoCommit=true (PG 驱动要求, 否则 fetchSize 被忽略会全量拉取)
     * - setFetchSize(batchSize) 让驱动每批从服务器拉 batchSize 行
     * - 不设 setMaxRows / setQueryTimeout (导出场景不限行数, 超时由调用方控制)
     * - 列头通过 callback 传回, 行数据逐批传回
     *
     * @param datasourceId 数据源 ID
     * @param sqlTemplate  含 #{name} 占位符的 SQL 模板
     * @param params       参数
     * @param batchSize    每批行数 (建议 1000-2000)
     * @param consumer     逐批回调
     * @return 总行数
     */
    public int streamExecute(Long datasourceId, String sqlTemplate,
                             Map<String, Object> params, int batchSize,
                             RowConsumer consumer) {
        ReplaceResult replaced = replacePlaceholders(sqlTemplate, params);
        String transformedSql = transformSqlByDialect(datasourceId, replaced.sql);
        validateSelectOnly(datasourceId, transformedSql);

        HikariDataSource ds = dataSourceManager.get(datasourceId);
        int total = 0;
        try (Connection conn = ds.getConnection()) {
            boolean originalAutoCommit = conn.getAutoCommit();
            // PG 驱动: fetchSize 仅在 autoCommit=true 或事务内 setFetchSize 时生效
            if (!originalAutoCommit) conn.setAutoCommit(true);
            try (PreparedStatement ps = conn.prepareStatement(transformedSql,
                    ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)) {
                ps.setFetchSize(batchSize);
                for (int i = 0; i < replaced.paramValues.size(); i++) {
                    String name = replaced.paramNames.get(i);
                    Object value = replaced.paramValues.get(i);
                    bindParam(ps, i + 1, value);
                }
                try (ResultSet rs = ps.executeQuery()) {
                    ResultSetMetaData meta = rs.getMetaData();
                    int colCount = meta.getColumnCount();
                    List<ColumnMeta> columns = new ArrayList<>();
                    for (int i = 1; i <= colCount; i++) {
                        String label = meta.getColumnLabel(i);
                        columns.add(new ColumnMeta(label, label, meta.getColumnTypeName(i)));
                    }
                    // 先传列头
                    consumer.accept(columns, null, 0);
                    List<List<Object>> batch = new ArrayList<>(batchSize);
                    while (rs.next()) {
                        List<Object> row = new ArrayList<>(colCount);
                        for (int i = 1; i <= colCount; i++) {
                            row.add(rs.getObject(i));
                        }
                        batch.add(row);
                        total++;
                        if (batch.size() >= batchSize) {
                            consumer.accept(null, batch, total);
                            batch = new ArrayList<>(batchSize);
                        }
                    }
                    // 尾批
                    if (!batch.isEmpty()) {
                        consumer.accept(null, batch, total);
                    }
                }
            } finally {
                if (!originalAutoCommit) conn.setAutoCommit(false);
            }
        } catch (SQLException e) {
            log.error("❌ 流式 SQL 执行失败 datasource={}", datasourceId, e);
            String cleanMsg = e.getMessage();
            if (cleanMsg == null) cleanMsg = "未知数据库错误";
            cleanMsg = cleanMsg.replaceAll("['\"][^'\"]*['\"]", "");
            throw new BizException(500, "SQL 执行失败: " + cleanMsg.trim(),
                    Map.of("sql", transformedSql));
        } catch (Exception e) {
            if (e instanceof BizException be) throw be;
            // 安全加固: 不向客户端暴露内部异常详情
            throw new BizException("流式查询失败，请联系管理员");
        }
        log.info("✅ 流式 SQL 完成 datasource={}, rows={}", datasourceId, total);
        return total;
    }

    // ===== 写执行通道 (add-scheduled-task-types) =====

    /**
     * 写执行通道: 单条 DML、单事务、参数化绑定、影响行数熔断。
     * <p>与只读 {@link #execute} 分离, 不经过 SELECT-only 校验; 供 SQL_SCRIPT 任务使用。</p>
     *
     * @param maxAffectedRows 影响行数上限, null/&lt;=0 表示不限制; 超过则回滚并抛 400
     * @return 实际影响行数
     */
    public long executeUpdate(Long datasourceId, String sqlTemplate, Map<String, Object> params,
                              Integer timeoutSec, Long maxAffectedRows) {
        validateWriteSql(sqlTemplate);
        ReplaceResult replaced = replacePlaceholders(sqlTemplate, params);
        int timeout = timeoutSec != null && timeoutSec > 0 ? timeoutSec : DEFAULT_TIMEOUT_SEC;

        HikariDataSource ds = dataSourceManager.get(datasourceId);
        long start = System.currentTimeMillis();
        try (Connection conn = ds.getConnection()) {
            boolean originalAutoCommit = conn.getAutoCommit();
            try {
                conn.setAutoCommit(false);
                try (PreparedStatement ps = conn.prepareStatement(replaced.sql)) {
                    ps.setQueryTimeout(timeout);
                    for (int i = 0; i < replaced.paramValues.size(); i++) {
                        String name = replaced.paramNames.get(i);
                        Object value = replaced.paramValues.get(i);
                        bindParam(ps, i + 1, value);
                        log.debug("【写参数绑定】位置:{}, 名称:{}", i + 1, name);
                    }
                    log.info("【写 SQL 执行】datasource={}, sql={}", datasourceId, replaced.sql);

                    int affected = ps.executeUpdate();
                    if (maxAffectedRows != null && maxAffectedRows > 0 && affected > maxAffectedRows) {
                        conn.rollback();
                        throw new BizException(400,
                            "影响行数 " + affected + " 超过上限 " + maxAffectedRows + "，已回滚");
                    }
                    conn.commit();
                    log.info("✅ 写 SQL 提交 datasource={}, affected={}, duration={}ms",
                        datasourceId, affected, System.currentTimeMillis() - start);
                    return affected;
                }
            } catch (Exception e) {
                try {
                    conn.rollback();
                } catch (SQLException ignore) {
                }
                if (e instanceof BizException be) throw be;
                log.error("❌ 写 SQL 执行失败 datasource={}", datasourceId, e);
                String cleanMsg = e.getMessage();
                if (cleanMsg == null) cleanMsg = "未知数据库错误";
                cleanMsg = cleanMsg.replaceAll("['\"][^'\"]*['\"]", "");
                throw new BizException(500, "SQL 执行失败: " + cleanMsg.trim());
            } finally {
                try {
                    conn.setAutoCommit(originalAutoCommit);
                } catch (SQLException ignore) {
                }
            }
        } catch (SQLException e) {
            throw new BizException(500, "数据源连接失败: " + e.getMessage());
        }
    }

    /**
     * 保存期校验: 恰好一条语句, 且仅允许 INSERT / UPDATE / DELETE / MERGE。
     * (运行时 {@link #executeUpdate} 会再次校验, 纵深防御)
     */
    public void validateWriteSql(String sqlTemplate) {
        if (sqlTemplate == null || sqlTemplate.isBlank()) {
            throw new BizException(400, "SQL 不能为空");
        }
        List<SQLStatement> stmts;
        try {
            stmts = SQLUtils.parseStatements(sqlTemplate, DbType.other);
        } catch (Exception e) {
            throw new BizException(400, "SQL 解析失败: " + e.getMessage());
        }
        if (stmts.isEmpty()) {
            throw new BizException(400, "SQL 为空");
        }
        if (stmts.size() > 1) {
            throw new BizException(400, "仅允许单条语句，禁止多语句拼接");
        }
        SQLStatement st = stmts.get(0);
        if (!(st instanceof SQLInsertStatement || st instanceof SQLUpdateStatement
                || st instanceof SQLDeleteStatement || st instanceof SQLMergeStatement)) {
            throw new BizException(400, "SQL 脚本任务仅支持 INSERT / UPDATE / DELETE / MERGE 单条语句，禁止 SELECT/DDL");
        }
    }

    /** 提取 #{name} 占位符名 (按出现顺序) */
    public static List<String> placeholderNames(String sqlTemplate) {
        List<String> names = new ArrayList<>();
        if (sqlTemplate == null) return names;
        Matcher m = PLACEHOLDER.matcher(sqlTemplate);
        while (m.find()) names.add(m.group(1).trim());
        return names;
    }

    /**
     * 校验可复用 Dataset 的 SQL，只允许单条 SELECT，复用报表执行的方言解析和安全规则。
     */
    public void validateSelectOnlySql(Long datasourceId, String sql) {
        validateSelectOnly(datasourceId, sql);
    }

    private void validateSelectOnly(Long datasourceId, String sql) {
        if (sql == null || sql.isBlank()) {
            throw new BizException(400, "SQL 不能为空");
        }
        SqlDialect dialect = dialectFactory.of(datasourceId);

        try {
            List<SQLStatement> stmts = dialect.parseStatements(sql);
            validateParsedSelectStatements(stmts);
            return;
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            // 兜底: Oracle 方言对无引号的"AS 中文(含括号)"解析失败
            // (SQL 标准要求标识符含特殊字符时必须加双引号, 但旧数据未规范化)
            // 尝试修复 SQL 中的无引号的含特殊字符的别名
            try {
                String fixedSql = fixUnquotedIdentifiers(sql);
                List<SQLStatement> stmts = dialect.parseStatements(fixedSql);
                validateParsedSelectStatements(stmts);
                log.warn("SQL 别名已自动修复并解析成功: dialect={}", dialect.name());
                return;
            } catch (BizException be) {
                throw be;
            } catch (Exception ignored) {
                log.debug("方言别名修复后仍无法解析: dialect={}", dialect.name());
            }

            // 最后尝试用通用 lexer
            try {
                List<SQLStatement> stmts = SQLUtils.parseStatements(sql, DbType.other);
                validateParsedSelectStatements(stmts);
                log.warn("SQL 走通用 lexer 兜底解析: dialect={}", dialect.name());
                return;
            } catch (BizException be) {
                throw be;
            } catch (Exception ignored) {
                log.debug("通用解析器仍无法确认 SQL 类型: dialect={}", dialect.name());
            }

            // 安全边界必须 fail-closed: 无法由解析器确认语句类型时绝不交给数据库执行。
            log.warn("SQL 无法被解析器确认，已拒绝执行: dialect={}, error={}", dialect.name(), e.getMessage());
            throw new BizException(400, "SQL 无法完成只读安全校验，已拒绝执行");
        }
    }

    private void validateParsedSelectStatements(List<SQLStatement> statements) {
        if (statements == null || statements.isEmpty()) {
            throw new BizException(400, "SQL 为空");
        }
        if (statements.size() != 1) {
            throw new BizException(400, "仅允许单条 SELECT 语句，禁止多语句拼接");
        }
        if (!(statements.get(0) instanceof SQLSelectStatement)) {
            throw new BizException(400, "仅允许 SELECT 语句，禁止 DML/DDL");
        }
        if (containsWriteStatement(statements.get(0))) {
            throw new BizException(400, "SELECT 中禁止包含写操作，例如可修改数据的 CTE");
        }
    }

    private boolean containsWriteStatement(SQLObject statement) {
        final boolean[] found = {false};
        statement.accept(new SQLASTVisitorAdapter() {
            @Override
            public boolean visit(SQLInsertStatement x) {
                found[0] = true;
                return false;
            }

            @Override
            public boolean visit(SQLUpdateStatement x) {
                found[0] = true;
                return false;
            }

            @Override
            public boolean visit(SQLDeleteStatement x) {
                found[0] = true;
                return false;
            }

            @Override
            public boolean visit(SQLMergeStatement x) {
                found[0] = true;
                return false;
            }
        });
        return found[0];
    }

    /**
     * 修复 SQL 中无引号的含特殊字符的别名
     * 将 AS xxx(xxx) 这样的别名转换为 AS "xxx(xxx)"
     * 将 AS xxx【xxx】 这样的别名转换为 AS "xxx【xxx】"
     */
    private String fixUnquotedIdentifiers(String sql) {
        if (sql == null || sql.isEmpty()) return sql;

        String fixed = sql;
        String original = sql;

        // 关键：只在明确的边界内进行替换，不超越逗号或关键字
        // 第一步：处理含英文括号的别名 AS xxx(...)
        fixed = fixed.replaceAll(
            "(?i)\\bAS\\s+([^\"\\s,()]+\\([^)]*\\))(?=\\s*[,)]|\\s+FROM|\\s+WHERE|\\s+ORDER|\\s+GROUP|\\s+LIMIT|\\s+OFFSET|$)",
            "AS \"$1\"");
        if (!fixed.equals(original)) {
            log.debug("【别名修复-英文括号】：变化前后不同");
            original = fixed;
        }

        // 第二步：处理含英文方括号的别名 AS xxx[...]
        fixed = fixed.replaceAll(
            "(?i)\\bAS\\s+([^\"\\s,\\[\\]]+\\[[^\\]]*\\])(?=\\s*[,)]|\\s+FROM|\\s+WHERE|\\s+ORDER|\\s+GROUP|\\s+LIMIT|\\s+OFFSET|$)",
            "AS \"$1\"");
        if (!fixed.equals(original)) {
            log.debug("【别名修复-英文方括号】：变化前后不同");
            original = fixed;
        }

        // 第三步：处理含中文方括号的别名 AS xxx【...】
        fixed = fixed.replaceAll(
            "(?i)\\bAS\\s+([^\"\\s,【】]+【[^】]*】)(?=\\s*[,)]|\\s+FROM|\\s+WHERE|\\s+ORDER|\\s+GROUP|\\s+LIMIT|\\s+OFFSET|$)",
            "AS \"$1\"");
        if (!fixed.equals(original)) {
            log.debug("【别名修复-中文方括号】：变化前后不同");
            original = fixed;
        }

        // 第四步：处理含中文圆括号的别名 AS xxx（...）
        fixed = fixed.replaceAll(
            "(?i)\\bAS\\s+([^\"\\s,（）]+（[^）]*）)(?=\\s*[,)]|\\s+FROM|\\s+WHERE|\\s+ORDER|\\s+GROUP|\\s+LIMIT|\\s+OFFSET|$)",
            "AS \"$1\"");
        if (!fixed.equals(original)) {
            log.debug("【别名修复-中文圆括号】：变化前后不同");
        }

        if (!fixed.equals(sql)) {
            log.info("【别名已修复】变化前：{}", sql);
            log.info("【别名已修复】变化后：{}", fixed);
        }

        return fixed;
    }

    private ReplaceResult replacePlaceholders(String template, Map<String, Object> params) {
        Matcher m = PLACEHOLDER.matcher(template);
        StringBuilder sb = new StringBuilder();
        List<String> names = new ArrayList<>();
        List<Object> values = new ArrayList<>();
        int last = 0;
        while (m.find()) {
            sb.append(template, last, m.start());
            String name = m.group(1).trim();
            Object value = params != null ? params.get(name) : null;
            List<?> collectionValues = collectionValues(value);
            if (collectionValues == null) {
                sb.append('?');
                names.add(name);
                values.add(value);
            } else if (collectionValues.isEmpty()) {
                // IN (NULL) 是合法的恒不匹配条件；空集合不能退化成无约束查询。
                sb.append("NULL");
            } else {
                for (int i = 0; i < collectionValues.size(); i++) {
                    if (i > 0) sb.append(", ");
                    sb.append('?');
                    names.add(name);
                    values.add(collectionValues.get(i));
                }
            }
            last = m.end();
        }
        sb.append(template, last, template.length());
        return new ReplaceResult(sb.toString(), names, values);
    }

    private static List<?> collectionValues(Object value) {
        if (value instanceof Collection<?> collection) {
            return new ArrayList<>(collection);
        }
        if (value != null && value.getClass().isArray()) {
            int length = java.lang.reflect.Array.getLength(value);
            List<Object> values = new ArrayList<>(length);
            for (int i = 0; i < length; i++) {
                values.add(java.lang.reflect.Array.get(value, i));
            }
            return values;
        }
        return null;
    }


    /**
     * 绑定参数到 PreparedStatement。
     * <p>
     * 优先尝试 numeric 类型推断（String "123" → Long），让数据库隐式转换正确处理。
     * 回退使用 setObject 不带类型标记，由数据库根据列类型自行推断（PG oid=0 → 隐式 cast）。
     */
    private static void bindParam(PreparedStatement ps, int idx, Object value) throws SQLException {
        if (value == null) {
            ps.setNull(idx, Types.NULL);
        } else if (value instanceof RawString s) {
            // 显式字符串: 跳过 numeric 推断, 按原样绑定 (自定义筛选值用, 避免文本列 text = bigint 报错)
            ps.setString(idx, s.value());
        } else if (value instanceof String s) {
            // 尝试 numeric 类型推断，避免 "bigint = character varying" 类型不匹配错误
            Object coerced = coerceForJdbc(s);
            if (coerced instanceof Long || coerced instanceof Double) {
                ps.setObject(idx, coerced);
            } else {
                // 仍为字符串: 使用 setObject 不指定类型，让数据库根据列类型隐式转换
                ps.setObject(idx, s);
            }
        } else {
            ps.setObject(idx, value);
        }
    }

    /**
     * 显式字符串包装: 跳过 {@link #coerceForJdbc} 的 numeric 推断, 按字符串原样绑定。
     * 用于自定义筛选 (add-custom-result-filter): 筛选值按显示语义原样下推,
     * 由数据库根据列类型自行比较 (Oracle 隐式 to_number / PG 服务器端推断参数类型)。
     */
    public record RawString(String value) {
        @Override
        public String toString() {
            return value;
        }
    }
    /**
     * 统计 SQL 总行数：将原始 SQL 包装为 SELECT COUNT(*) FROM (...) _cnt。
     * 用于导出前获取总行数，以计算精确进度。
     */
    private static Object coerceForJdbc(Object value) {
        if (!(value instanceof String text) || text.isEmpty()) return value;
        try {
            return Long.valueOf(text);
        } catch (NumberFormatException ignored) {
            try {
                return Double.valueOf(text);
            } catch (NumberFormatException ignoredFloat) {
                return value;
            }
        }
    }
    public long count(Long datasourceId, String sqlTemplate, Map<String, Object> params) {
        ReplaceResult replaced = replacePlaceholders(sqlTemplate, params);
        String transformedSql = transformSqlByDialect(datasourceId, replaced.sql);
        // 包装为 COUNT 查询
        String countSql = "SELECT COUNT(*) FROM (" + transformedSql + ") _cnt";
        log.info("【COUNT 查询】：{}", countSql);

        HikariDataSource ds = dataSourceManager.get(datasourceId);
        try (Connection conn = ds.getConnection();
             PreparedStatement ps = conn.prepareStatement(countSql)) {
            ps.setQueryTimeout(DEFAULT_TIMEOUT_SEC);
            for (int i = 0; i < replaced.paramValues.size(); i++) {
                String name = replaced.paramNames.get(i);
                Object value = replaced.paramValues.get(i);
                bindParam(ps, i + 1, value);
            }
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    long total = rs.getLong(1);
                    log.info("【COUNT 结果】：{}", total);
                    return total;
                }
            }
        } catch (SQLException e) {
            log.warn("【COUNT 失败】，将使用对数估算进度: {}", e.getMessage());
        }
        return -1; // 失败时返回 -1，调用方用对数估算
    }

    private record ReplaceResult(String sql, List<String> paramNames, List<Object> paramValues) {}

    /**
     * 根据数据库方言转换 SQL
     * 1. 首先修复含特殊字符的别名（用双引号包裹）
     * 2. 然后转换 LIMIT 为数据库特定的分页语法
     * 例: Oracle 11g 使用 ROWNUM 代替 LIMIT
     */
    private String transformSqlByDialect(Long datasourceId, String sql) {
        try {
            DatasourceRuntimeDescriptor ds = datasourceStore.findRuntime(datasourceId);
            if (ds == null) {
                log.info("【方言转换】数据源为 null，返回原始 SQL");
                return sql;
            }

            SqlDialect dialect = dialectFactory.of(datasourceId);
            log.info("【方言转换】数据库方言：{}", dialect.name());

            // 步骤 1：先修复含特殊字符的别名（这很重要！）
            String fixedSql = fixUnquotedIdentifiers(sql);

            // 步骤 2：检查修复后的 SQL 是否包含 LIMIT 子句
            Matcher matcher = LIMIT_PATTERN.matcher(fixedSql);
            if (!matcher.find()) {
                log.info("【方言转换】未检测到 LIMIT 子句，返回别名修复后的 SQL");
                return fixedSql; // 没有 LIMIT，直接返回修复后的 SQL
            }

            log.info("【方言转换】检测到 LIMIT，值：{}", matcher.group(1));

            // 步骤 3：Oracle 需要转换 LIMIT 为 ROWNUM
            if ("oracle".equals(dialect.name())) {
                log.info("【方言转换】Oracle 数据库，执行 LIMIT 到 ROWNUM 的转换");
                return transformLimitToRownum(fixedSql, matcher, dialect);
            }

            log.info("【方言转换】非 Oracle 数据库，不需要 LIMIT 转换");
            // 其他数据库的 LIMIT 语法通常是标准的，不需要转换
            return fixedSql;
        } catch (Exception e) {
            log.warn("❌ SQL 方言转换失败: {}, 原始 SQL 将被执行", e.getMessage(), e);
            return sql; // 转换失败时返回原始 SQL
        }
    }

    /**
     * 将 MySQL/PostgreSQL 的 LIMIT 语法转换为 Oracle 的 ROWNUM 语法
     * 支持 LIMIT n 和 LIMIT offset, limit 两种格式
     */
    private String transformLimitToRownum(String sql, Matcher matcher, SqlDialect oracleDialect) {
        long limit = Long.parseLong(matcher.group(1));
        long offset = matcher.group(2) != null ? Long.parseLong(matcher.group(2)) : 0;

        log.info("【LIMIT转ROWNUM】LIMIT={}, OFFSET={}", limit, offset);
        log.info("【LIMIT转ROWNUM】移除前的SQL：{}", sql);

        // 移除 LIMIT 子句
        String sqlWithoutLimit = sql.substring(0, matcher.start()) + sql.substring(matcher.end());
        sqlWithoutLimit = sqlWithoutLimit.replaceAll("\\s+$", ""); // 移除末尾空格

        log.info("【LIMIT转ROWNUM】移除LIMIT后的SQL：{}", sqlWithoutLimit);

        String transformedSql = oracleDialect.wrapPage(sqlWithoutLimit, offset, limit);

        log.info("【LIMIT转ROWNUM】wrapPage转换后的SQL：{}", transformedSql);
        log.info("✓ SQL 转换完成: LIMIT {} OFFSET {} -> Oracle ROWNUM 语法", limit, offset);
        return transformedSql;
    }
}
