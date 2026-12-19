/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.common;

import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * jsonb 绑定占位符数据库适配（2026-08-22 Oracle 元库兼容）。
 *
 * PG：jsonb 列需要显式 cast（`?::jsonb` / `'{}'::jsonb`）；
 * Oracle：对应列为 CLOB，直接绑定字符串即可，cast 语法不存在（ORA-00933）。
 * 本工具按主数据源 URL 判定数据库类型，并归一 SQL 中的 `::jsonb` 后缀。
 * 用法：jdbcTemplate.update(JsonbSqlUtil.jsonb("... ?::jsonb ..."), ...)
 */
@Component
public class JsonbSqlUtil {

    private static volatile boolean oracle;

    public JsonbSqlUtil(Environment environment) {
        String url = environment.getProperty("spring.datasource.url", "");
        oracle = url.toLowerCase().contains("oracle");
    }

    public static boolean isOracle() {
        return oracle;
    }

    /** 将 SQL 中的 jsonb cast 占位符按数据库类型归一（Oracle 去掉 ::jsonb 后缀） */
    public static String jsonb(String sql) {
        if (!oracle || sql == null) {
            return sql;
        }
        return sql.replaceAll("(?i)::+\\s*jsonb", "");
    }
}