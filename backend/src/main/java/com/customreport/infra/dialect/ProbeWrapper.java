/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.infra.dialect;

/**
 * 探针/预览 SQL 包装 (OpenSpec fix-oracle-dialect-wrapping)。
 * <p>
 * 三段式原则: {@code SELECT * FROM (用户SQL) ds} [权限WHERE] [方言行数限制] ——
 * <ul>
 *   <li>省略 AS 表别名: PG / Oracle(11g 表别名禁 AS) / MySQL 均合法</li>
 *   <li>别名用 {@code ds} 而非 {@code _ds}: Oracle 标识符必须字母开头,
 *       下划线开头直接 ORA-00911(实施期实测证据); MySQL 又强制要求别名不能省略,
 *       PG/Oracle/MySQL 三方言交集 = 字母开头的短别名</li>
 *   <li>行数限制由调用方最后追加, 交由 SqlExecutor 既有 LIMIT→ROWNUM 方言转换</li>
 *   <li>#{...} 占位符 → NULL: 探针/预览不需要真实参数</li>
 *   <li>trim + 去尾部分号: 用户复制 SQL 常带 ';', 包进子查询即语法错误</li>
 * </ul>
 */
public final class ProbeWrapper {

    private ProbeWrapper() {}

    /** 包装为无 AS 别名的基础子查询 (不含行数限制, 供调用方先 decorate 再加 LIMIT) */
    public static String wrapSubquery(String sqlTemplate) {
        String sql = normalize(sqlTemplate);
        sql = sql.replaceAll("#\\{[^}]+}", "NULL");
        return "SELECT * FROM (" + sql + ") ds";
    }

    /**
     * 包装为保留 {@code #{...}} 占位符的基础子查询。
     * 用于运行时预览和行级权限装饰，不能把业务参数替换成 NULL。
     */
    public static String wrapSubqueryPreservingPlaceholders(String sqlTemplate) {
        return "SELECT * FROM (" + normalize(sqlTemplate) + ") ds";
    }

    private static String normalize(String sqlTemplate) {
        String sql = sqlTemplate == null ? "" : sqlTemplate.trim();
        while (sql.endsWith(";")) {
            sql = sql.substring(0, sql.length() - 1).trim();
        }
        return sql;
    }

    /** 直接生成带行数限制的探针 SQL (字段自动发现用) */
    public static String probe(String sqlTemplate, int limit) {
        return wrapSubquery(sqlTemplate) + " LIMIT " + limit;
    }
}
