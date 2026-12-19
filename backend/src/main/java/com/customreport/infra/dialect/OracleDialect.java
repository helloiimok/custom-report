/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.infra.dialect;

import com.alibaba.druid.sql.SQLUtils;
import com.alibaba.druid.sql.ast.SQLStatement;
import com.alibaba.druid.util.JdbcConstants;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.regex.Pattern;

@Slf4j
@Component
public class OracleDialect implements SqlDialect {

    private static final Pattern WHERE_PATTERN = Pattern.compile("\\bWHERE\\b", Pattern.CASE_INSENSITIVE);

    @Override public String name() { return "oracle"; }

    @Override
    public List<SQLStatement> parseStatements(String sql) {
        // 关键: Oracle 11g 不支持 LIMIT/OFFSET, 支持 ROWNUM / 双引号包裹标识符
        return SQLUtils.parseStatements(sql, JdbcConstants.ORACLE);
    }

    @Override
    public String wrapPage(String innerSql, long offset, long limit) {
        // Oracle 11g 标准分页: 嵌套 ROWNUM
        //  offset=0: 简化成单层 WHERE ROWNUM <= n
        //  offset>0: 三层嵌套
        log.info("【wrapPage】输入SQL：{}", innerSql);
        log.info("【wrapPage】offset={}, limit={}", offset, limit);

        if (offset <= 0) {
            if (looksAlreadyHasWhere(innerSql)) {
                log.info("【wrapPage】检测到已存在WHERE子句，使用AND ROWNUM");
                String result = innerSql + " AND ROWNUM <= " + limit;
                log.info("【wrapPage】返回SQL：{}", result);
                return result;
            }
            log.info("【wrapPage】未检测到WHERE子句，使用WHERE ROWNUM");
            String result = innerSql + " WHERE ROWNUM <= " + limit;
            log.info("【wrapPage】返回SQL：{}", result);
            return result;
        }
        long endRow = offset + limit;
        log.info("【wrapPage】使用三层嵌套分页");
        String result = "SELECT * FROM (\n"
             + "  SELECT t.*, ROWNUM rn FROM (\n"
             + "    " + innerSql + "\n"
             + "  ) t WHERE ROWNUM <= " + endRow + "\n"
             + ") WHERE rn > " + offset;
        log.info("【wrapPage】返回SQL：{}", result);
        return result;
    }

    @Override
    public String quoteIdent(String ident) {
        if (!needsQuoting(ident)) return ident;
        return "\"" + ident.replace("\"", "\"\"") + "\"";
    }

    /**
     * 更鲁棒的 WHERE 检查: 引号感知 + 挖空括号内层, 只看【最外层】WHERE。
     * (修复: 子查询内层 WHERE 曾被误判为外层 → 闭合括号后追加 AND ROWNUM → ORA-00933)
     */
    private boolean looksAlreadyHasWhere(String sql) {
        boolean result = OuterWhere.exists(sql);
        log.info("【looksAlreadyHasWhere】最外层WHERE判定: {}", result);
        return result;
    }
}