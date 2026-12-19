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

@Component
public class MySqlDialect implements SqlDialect {

    @Override public String name() { return "mysql"; }

    @Override
    public List<SQLStatement> parseStatements(String sql) {
        return SQLUtils.parseStatements(sql, JdbcConstants.MYSQL);
    }

    @Override
    public String wrapPage(String innerSql, long offset, long limit) {
        // MySQL 5.7/8.0: LIMIT n OFFSET m
        if (offset <= 0) return innerSql + "\nLIMIT " + limit;
        return innerSql + "\nLIMIT " + limit + " OFFSET " + offset;
    }

    @Override
    public String quoteIdent(String ident) {
        if (!needsQuoting(ident)) return ident;
        return "`" + ident.replace("`", "``") + "`";
    }
}