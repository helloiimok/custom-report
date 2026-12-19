/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.infra.metadata;

import com.customreport.common.BizException;
import com.customreport.common.contract.DatasourceRuntimeStore;
import com.customreport.common.contract.DatasourceRuntimeStore.DatasourceRuntimeDescriptor;
import com.customreport.infra.datasource.DynamicDataSourceManager;
import com.customreport.infra.metadata.dto.ColumnInfo;
import com.customreport.infra.metadata.dto.TableInfo;
import com.zaxxer.hikari.HikariDataSource;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Slf4j
@Service
@RequiredArgsConstructor
public class MetaDataService {

    private final DynamicDataSourceManager dsManager;
    private final DatasourceRuntimeStore datasourceStore;

    private static final long CACHE_TTL_MS = 5 * 60 * 1000L;
    private final ConcurrentMap<String, CacheEntry> cache = new ConcurrentHashMap<>();

    private static final List<String> ORACLE_SYSTEM_SCHEMAS = List.of(
            "SYS", "SYSTEM", "SYSAUX", "XDB", "CTXSYS", "MDSYS", "OLAPSYS",
            "ORDSYS", "OUTLN", "DBSNMP", "WMSYS", "ORDDATA"
    );

    public List<TableInfo> listTables(Long datasourceId, String keyword) {
        return listTables(datasourceId, null, keyword, 200);
    }

    public List<TableInfo> listTables(Long datasourceId, String schemaPattern, String keyword, int limit) {
        DatasourceRuntimeDescriptor ds = datasourceStore.findRuntime(datasourceId);
        
        String dbType = (ds.dbType() == null ? "" : ds.dbType()).toLowerCase(Locale.ROOT);

        String kw = (keyword == null || keyword.isBlank()) ? "%" : "%" + keyword.toUpperCase(Locale.ROOT) + "%";
        int safeLimit = (limit <= 0) ? 200 : Math.min(limit, 2000);

        String cacheKey = datasourceId + "|" + dbType + "|" + (schemaPattern == null ? "" : schemaPattern)
                + "|" + kw + "|" + safeLimit;
        CacheEntry ce = cache.get(cacheKey);
        if (ce != null && System.currentTimeMillis() - ce.ts < CACHE_TTL_MS) {
            return ce.data;
        }

        List<TableInfo> result;
        if ("oracle".equals(dbType)) {
            result = listTablesOracle(ds, schemaPattern, kw, safeLimit);
        } else {
            result = listTablesGeneric(ds, schemaPattern, kw, safeLimit);
        }
        cache.put(cacheKey, new CacheEntry(result, System.currentTimeMillis()));
        return result;
    }

    /**
     * Oracle 走原生数据字典: ALL_TABLES / ALL_VIEWS + ALL_TAB_COMMENTS
     * 比 DatabaseMetaData.getTables 快 10-50x (后者会 UNION 8+ 张数据字典视图)
     */
    private List<TableInfo> listTablesOracle(DatasourceRuntimeDescriptor ds, String schemaPattern, String kw, int limit) {
        // 优先用 caller 传的 schema, 否则从连接拿 current user
        String schema = resolveOracleSchema(ds, schemaPattern);
        String sql = """
            SELECT t.TABLE_NAME, t.TABLE_TYPE, c.COMMENTS
            FROM (
                SELECT OWNER, TABLE_NAME, 'TABLE' AS TABLE_TYPE FROM ALL_TABLES WHERE OWNER = ?
                UNION ALL
                SELECT OWNER, VIEW_NAME AS TABLE_NAME, 'VIEW' AS TABLE_TYPE FROM ALL_VIEWS WHERE OWNER = ?
            ) t
            LEFT JOIN ALL_TAB_COMMENTS c
                ON c.OWNER = t.OWNER AND c.TABLE_NAME = t.TABLE_NAME
            WHERE t.TABLE_NAME LIKE ?
            ORDER BY t.TABLE_TYPE, t.TABLE_NAME
            """;
        List<TableInfo> result = new ArrayList<>();
        try (Connection conn = dsManager.get(ds.id()).getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setQueryTimeout(8);
            ps.setString(1, schema);
            ps.setString(2, schema);
            ps.setString(3, kw);
            ps.setMaxRows(limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    TableInfo t = new TableInfo();
                    t.setName(rs.getString("TABLE_NAME"));
                    t.setSchema(schema);
                    t.setType(rs.getString("TABLE_TYPE"));
                    String rem = rs.getString("COMMENTS");
                    t.setRemark(rem != null && !rem.isEmpty() ? rem : null);
                    result.add(t);
                }
            }
        } catch (Exception e) {
            log.warn("Oracle 元数据查询失败 ds={} err={}", ds.id(), e.getMessage());
            throw new BizException("元数据查询失败: " + e.getMessage());
        }
        return result;
    }

    /**
     * MySQL / PostgreSQL / 其他: 走 DatabaseMetaData (这些库表数量小, 性能可接受)
     */
    private List<TableInfo> listTablesGeneric(DatasourceRuntimeDescriptor ds, String schemaPattern, String kw, int limit) {
        List<TableInfo> result = new ArrayList<>();
        try (Connection conn = dsManager.get(ds.id()).getConnection();
             Statement st = conn.createStatement()) {
            st.setQueryTimeout(8);
            DatabaseMetaData meta = conn.getMetaData();
            try (ResultSet rs = meta.getTables(null, schemaPattern, kw, new String[]{"TABLE", "VIEW"})) {
                int count = 0;
                while (rs.next()) {
                    String schema = rs.getString("TABLE_SCHEM");
                    if (isSystemSchema(schema)) continue;
                    TableInfo t = new TableInfo();
                    t.setName(rs.getString("TABLE_NAME"));
                    t.setSchema(schema);
                    t.setType(rs.getString("TABLE_TYPE"));
                    String rem = rs.getString("REMARKS");
                    t.setRemark(rem != null && !rem.isEmpty() ? rem : null);
                    result.add(t);
                    if (++count >= limit) break;
                }
            }
        } catch (Exception e) {
            log.warn("元数据查询失败 ds={} err={}", ds.id(), e.getMessage());
            throw new BizException("元数据查询失败: " + e.getMessage());
        }
        return result;
    }

    /**
     * 解析 Oracle 当前 schema 优先级:
     * 1. 显式传入的 schemaPattern
     * 2. URL 中 ?currentSchema=xxx  (jdbc:oracle:thin:@//host:port/svc?currentSchema=xxx)
     * 3. 连接属性 currentSchema
     * 4. SELECT user FROM dual  (CONNECT 时拿到的当前用户)
     */
    private String resolveOracleSchema(DatasourceRuntimeDescriptor ds, String schemaPattern) {
        if (schemaPattern != null && !schemaPattern.isBlank() && !"%".equals(schemaPattern)) {
            return schemaPattern.toUpperCase(Locale.ROOT);
        }
        String url = ds.jdbcUrl() == null ? "" : ds.jdbcUrl();
        int q = url.indexOf('?');
        if (q > 0) {
            for (String kv : url.substring(q + 1).split("&")) {
                int eq = kv.indexOf('=');
                if (eq > 0 && "currentSchema".equalsIgnoreCase(kv.substring(0, eq))) {
                    String v = kv.substring(eq + 1);
                    if (!v.isBlank()) return v.toUpperCase(Locale.ROOT);
                }
            }
        }
        // 退而求其次: 从连接拿 current user
        try (Connection conn = dsManager.get(ds.id()).getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT USER FROM DUAL");
             ResultSet rs = ps.executeQuery()) {
            ps.setQueryTimeout(3);
            if (rs.next()) {
                String u = rs.getString(1);
                if (u != null && !u.isBlank()) return u.toUpperCase(Locale.ROOT);
            }
        } catch (Exception e) {
            log.warn("解析 Oracle schema 失败 ds={} err={}", ds.id(), e.getMessage());
        }
        return null;
    }

    private boolean isSystemSchema(String schema) {
        if (schema == null) return false;
        String s = schema.toUpperCase(Locale.ROOT);
        for (String p : ORACLE_SYSTEM_SCHEMAS) {
            if (s.equals(p) || s.startsWith(p + "_")) return true;
        }
        return false;
    }

    public List<ColumnInfo> listColumns(Long datasourceId, String tableName) {
        return listColumns(datasourceId, null, tableName);
    }

    public List<ColumnInfo> listColumns(Long datasourceId, String schemaName, String tableName) {
        if (tableName == null || tableName.isBlank()) throw new BizException("表名不能为空");
        DatasourceRuntimeDescriptor ds = datasourceStore.findRuntime(datasourceId);
        
        String dbType = (ds.dbType() == null ? "" : ds.dbType()).toLowerCase(Locale.ROOT);

        if ("oracle".equals(dbType)) {
            return listColumnsOracle(datasourceId, schemaName, tableName);
        }
        return listColumnsGeneric(datasourceId, schemaName, tableName);
    }

    /**
     * Oracle 走原生数据字典, 一次查询拿到: 字段名/类型/长度/可空/默认值/注释/是否主键
     * USER_TAB_COLUMNS (类型/长度/可空/默认值) + USER_COL_COMMENTS (注释) + 主键 join
     */
    private List<ColumnInfo> listColumnsOracle(Long datasourceId, String schemaName, String tableName) {
        DatasourceRuntimeDescriptor ds = datasourceStore.findRuntime(datasourceId);
        String schema = resolveOracleSchema(ds, schemaName);
        String sql = """
            SELECT c.COLUMN_ID, c.COLUMN_NAME, c.DATA_TYPE, c.DATA_LENGTH, c.DATA_PRECISION,
                   c.DATA_SCALE, c.NULLABLE, c.DATA_DEFAULT, cc.COMMENTS
            FROM ALL_TAB_COLUMNS c
            LEFT JOIN ALL_COL_COMMENTS cc
                ON cc.OWNER = c.OWNER AND cc.TABLE_NAME = c.TABLE_NAME
                AND cc.COLUMN_NAME = c.COLUMN_NAME
            WHERE c.OWNER = ? AND c.TABLE_NAME = ?
            ORDER BY c.COLUMN_ID
            """;
        List<ColumnInfo> result = new ArrayList<>();
        try (Connection conn = dsManager.get(datasourceId).getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setQueryTimeout(8);
            ps.setString(1, schema);
            ps.setString(2, tableName.toUpperCase(Locale.ROOT));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    ColumnInfo c = new ColumnInfo();
                    // Oracle 11g 的 DATA_DEFAULT 是 LONG（流式）列；与 ALL_COL_COMMENTS 关联后，
                    // 先读取同行的 COMMENTS 等列会关闭该 LONG 流，再读 DATA_DEFAULT 报“流已被关闭”。
                    // 必须在每行最先读取 DATA_DEFAULT，再加其他列。
                    String defaultValue = rs.getString("DATA_DEFAULT");
                    c.setName(rs.getString("COLUMN_NAME"));
                    c.setType(rs.getString("DATA_TYPE"));
                    c.setSize(rs.getInt("DATA_LENGTH"));
                    c.setDecimalDigits(rs.getObject("DATA_SCALE") == null
                        ? null : rs.getInt("DATA_SCALE"));
                    c.setNullable("Y".equalsIgnoreCase(rs.getString("NULLABLE")));
                    c.setOrdinal(rs.getInt("COLUMN_ID"));
                    String rem = rs.getString("COMMENTS");
                    c.setRemark(rem != null && !rem.isEmpty() ? rem : null);
                    c.setDefaultValue(defaultValue);
                    c.setIsAutoIncrement(defaultValue != null
                        && defaultValue.toUpperCase(Locale.ROOT).contains("NEXTVAL"));
                    c.setIsPrimaryKey(false);
                    c.setIsUnique(false);
                    result.add(c);
                }
            }
            markOracleConstraintColumns(conn, schema, tableName.toUpperCase(Locale.ROOT), result, "P");
            markOracleConstraintColumns(conn, schema, tableName.toUpperCase(Locale.ROOT), result, "U");
            markOracleUniqueIndexColumns(conn, schema, tableName.toUpperCase(Locale.ROOT), result);
            markOracleIdentityColumns(conn, schema, tableName.toUpperCase(Locale.ROOT), result);
        } catch (Exception e) {
            log.warn("Oracle 列查询失败 ds={} table={} err={}", datasourceId, tableName, e.getMessage());
            throw new BizException("列查询失败: " + e.getMessage());
        }
        return result;
    }

    private void markOracleConstraintColumns(Connection conn, String schema, String tableName,
                                             List<ColumnInfo> columns, String type) throws Exception {
        String sql = """
            SELECT cc.COLUMN_NAME, COUNT(*) OVER (PARTITION BY cc.CONSTRAINT_NAME) AS COLUMN_COUNT
            FROM ALL_CONS_COLUMNS cc
            JOIN ALL_CONSTRAINTS c
                ON c.OWNER = cc.OWNER AND c.CONSTRAINT_NAME = cc.CONSTRAINT_NAME
            WHERE cc.OWNER = ? AND cc.TABLE_NAME = ? AND c.CONSTRAINT_TYPE = ?
            """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, schema);
            ps.setString(2, tableName);
            ps.setString(3, type);
            try (ResultSet rs = ps.executeQuery()) {
                Set<String> names = new HashSet<>();
                while (rs.next()) {
                    if (rs.getInt("COLUMN_COUNT") == 1) names.add(rs.getString("COLUMN_NAME"));
                }
                for (ColumnInfo column : columns) {
                    if (names.contains(column.getName())) {
                        if ("P".equals(type)) column.setIsPrimaryKey(true);
                        column.setIsUnique(true);
                    }
                }
            }
        }
    }

    private void markOracleUniqueIndexColumns(Connection conn, String schema, String tableName,
                                              List<ColumnInfo> columns) throws Exception {
        String sql = """
            SELECT i.COLUMN_NAME
            FROM ALL_IND_COLUMNS i
            JOIN ALL_INDEXES x
                ON x.OWNER = i.INDEX_OWNER AND x.INDEX_NAME = i.INDEX_NAME
            WHERE i.TABLE_OWNER = ? AND i.TABLE_NAME = ? AND x.UNIQUENESS = 'UNIQUE'
              AND (SELECT COUNT(*)
                   FROM ALL_IND_COLUMNS c
                   WHERE c.INDEX_OWNER = i.INDEX_OWNER AND c.INDEX_NAME = i.INDEX_NAME) = 1
            """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, schema);
            ps.setString(2, tableName);
            try (ResultSet rs = ps.executeQuery()) {
                Set<String> names = new HashSet<>();
                while (rs.next()) names.add(rs.getString("COLUMN_NAME"));
                for (ColumnInfo column : columns) {
                    if (names.contains(column.getName())) column.setIsUnique(true);
                }
            }
        }
    }

    private void markOracleIdentityColumns(Connection conn, String schema, String tableName,
                                           List<ColumnInfo> columns) {
        String sql = "SELECT COLUMN_NAME FROM ALL_TAB_IDENTITY_COLS WHERE OWNER = ? AND TABLE_NAME = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, schema);
            ps.setString(2, tableName);
            try (ResultSet rs = ps.executeQuery()) {
                Set<String> names = new HashSet<>();
                while (rs.next()) names.add(rs.getString("COLUMN_NAME"));
                for (ColumnInfo column : columns) {
                    if (names.contains(column.getName())) column.setIsAutoIncrement(true);
                }
            }
        } catch (Exception ignored) {
            // Oracle 11g 没有该字典视图，已通过默认值中的 NEXTVAL 识别序列。
        }
    }

    /** MySQL/PostgreSQL/其他: 走 DatabaseMetaData (这些库表数量小, 性能可接受) */
    private List<ColumnInfo> listColumnsGeneric(Long datasourceId, String schemaName, String tableName) {
        HikariDataSource ds = dsManager.get(datasourceId);
        List<ColumnInfo> result = new ArrayList<>();
        try (Connection conn = ds.getConnection()) {
            DatabaseMetaData meta = conn.getMetaData();
            try (ResultSet rs = meta.getColumns(null, schemaName, tableName, "%")) {
                while (rs.next()) {
                    ColumnInfo c = new ColumnInfo();
                    c.setName(rs.getString("COLUMN_NAME"));
                    c.setType(rs.getString("TYPE_NAME"));
                    c.setSize(rs.getInt("COLUMN_SIZE"));
                    c.setDecimalDigits(rs.getObject("DECIMAL_DIGITS") == null
                        ? null : rs.getInt("DECIMAL_DIGITS"));
                    c.setNullable(rs.getInt("NULLABLE") == 1);
                    c.setOrdinal(rs.getInt("ORDINAL_POSITION"));
                    String rem = rs.getString("REMARKS");
                    c.setRemark(rem != null && !rem.isEmpty() ? rem : null);
                    c.setDefaultValue(rs.getString("COLUMN_DEF"));
                    try {
                        c.setIsAutoIncrement("YES".equalsIgnoreCase(rs.getString("IS_AUTOINCREMENT")));
                    } catch (Exception ignored) {
                        c.setIsAutoIncrement(false);
                    }
                    c.setIsPrimaryKey(false);
                    c.setIsUnique(false);
                    result.add(c);
                }
            }
            Set<String> singleColumnPrimaryKeys = new HashSet<>();
            try (ResultSet pk = meta.getPrimaryKeys(null, schemaName, tableName)) {
                Map<String, Set<String>> groups = new java.util.HashMap<>();
                while (pk.next()) {
                    String keyName = pk.getString("PK_NAME");
                    String colName = pk.getString("COLUMN_NAME");
                    if (colName == null) continue;
                    groups.computeIfAbsent(keyName == null ? "" : keyName,
                        ignored -> new HashSet<>()).add(colName);
                }
                groups.values().stream().filter(cols -> cols.size() == 1)
                    .forEach(singleColumnPrimaryKeys::addAll);
            }
            for (ColumnInfo c : result) {
                if (singleColumnPrimaryKeys.contains(c.getName())) {
                    c.setIsPrimaryKey(true);
                    c.setIsUnique(true);
                }
            }
            try (ResultSet indexes = meta.getIndexInfo(null, schemaName, tableName, true, false)) {
                Set<String> singleColumnIndexes = new HashSet<>();
                String currentIndex = null;
                Set<String> currentColumns = new HashSet<>();
                while (indexes.next()) {
                    String indexName = indexes.getString("INDEX_NAME");
                    String columnName = indexes.getString("COLUMN_NAME");
                    if (indexName == null || columnName == null) continue;
                    if (currentIndex != null && !currentIndex.equals(indexName)) {
                        if (currentColumns.size() == 1) singleColumnIndexes.addAll(currentColumns);
                        currentColumns.clear();
                    }
                    currentIndex = indexName;
                    currentColumns.add(columnName);
                }
                if (currentColumns.size() == 1) singleColumnIndexes.addAll(currentColumns);
                for (ColumnInfo c : result) {
                    if (singleColumnIndexes.contains(c.getName())) c.setIsUnique(true);
                }
            }
        } catch (Exception e) {
            log.warn("列查询失败 ds={} table={} err={}", datasourceId, tableName, e.getMessage());
            throw new BizException("列查询失败: " + e.getMessage());
        }
        return result;
    }

    /** 选择可用于业务写回幂等的单列主键或唯一键。 */
    public String singleColumnKey(List<ColumnInfo> columns) {
        if (columns == null) return null;
        return columns.stream().filter(c -> Boolean.TRUE.equals(c.getIsPrimaryKey()))
            .map(ColumnInfo::getName).findFirst()
            .orElseGet(() -> columns.stream().filter(c -> Boolean.TRUE.equals(c.getIsUnique()))
                .map(ColumnInfo::getName).findFirst().orElse(null));
    }

    public void invalidateCache(Long datasourceId) {
        cache.keySet().removeIf(k -> k.startsWith(datasourceId + "|"));
    }

    private record CacheEntry(List<TableInfo> data, long ts) {}
}
