/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.infra.dialect;

import com.alibaba.druid.sql.SQLUtils;
import com.alibaba.druid.sql.ast.SQLStatement;
import com.alibaba.druid.util.JdbcConstants;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 兜底方言: 不识别 dbType 时使用, 走 MySQL 语法 (Druid 通用兼容性最好)。
 */
@Component
public class GenericDialect implements SqlDialect {

    @Override public String name() { return "generic"; }

    @Override
    public List<SQLStatement> parseStatements(String sql) {
        return SQLUtils.parseStatements(sql, JdbcConstants.MYSQL);
    }

    @Override
    public String wrapPage(String innerSql, long offset, long limit) {
        if (offset <= 0) return innerSql + "\nLIMIT " + limit;
        return innerSql + "\nLIMIT " + limit + " OFFSET " + offset;
    }

    @Override
    public String quoteIdent(String ident) {
        if (!needsQuoting(ident)) return ident;
        return "\"" + ident.replace("\"", "\"\"") + "\"";
    }
}