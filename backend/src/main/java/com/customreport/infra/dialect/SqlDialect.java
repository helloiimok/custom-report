/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.infra.dialect;

import com.alibaba.druid.sql.ast.SQLStatement;

import java.util.List;

/**
 * SQL 方言策略: 每种数据库一套独立规则 (解析 / 翻页 / 标识符转义)。
 * 核心原则: 后端只信任自己方言, 前端按 dbType 生成 SQL 时也要走这套规则。
 */
public interface SqlDialect {

    /** 方言名: mysql / oracle / postgresql / generic */
    String name();

    /**
     * 解析 SQL, 允许当前方言的特性 (Oracle 的 ROWNUM / 双引号别名, PG 的 ::cast 等)。
     * 失败时抛 RuntimeException, 调用方决定如何提示用户。
     */
    List<SQLStatement> parseStatements(String sql);

    /**
     * 给内核 SQL 套上分页
     * @param innerSql 已经包含 WHERE/ORDER BY 的完整 SELECT
     * @param offset   起始位置 (从 0 开始)
     * @param limit    返回行数
     * @return 套了分页的最终 SQL
     */
    String wrapPage(String innerSql, long offset, long limit);

    /**
     * 标识符转义: 含中文/特殊字符时返回带引号的形式
     *   MySQL 用反引号 `xxx`
     *   Oracle/PG 用双引号 "xxx"
     *   合法标识符 ([A-Za-z_][A-Za-z0-9_]*) 直接返回
     */
    String quoteIdent(String ident);

    /** 标识符是否需要转义 (含非 ASCII 或特殊字符) */
    default boolean needsQuoting(String ident) {
        return ident == null || !ident.matches("[A-Za-z_][A-Za-z0-9_]*");
    }
}