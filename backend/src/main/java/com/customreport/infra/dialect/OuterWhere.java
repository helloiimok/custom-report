/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.infra.dialect;

import java.util.regex.Pattern;

/**
 * 最外层 WHERE 判定（修复 ORA-00933 同族缺陷, OpenSpec fix-oracle-dialect-wrapping）。
 * <p>
 * 算法: 引号感知扫描 —— 跳过 '...' / "..." 字符串字面量(含 '' / "" 转义, 括号不计数),
 * 挖空所有括号层级 ≥1 的内容, 对剩余【最外层文本】匹配 WHERE 关键字。
 * <p>
 * 解决的两类误判:
 * <ul>
 *   <li>子查询内层 WHERE 被当成外层 → 在子查询闭合后追加 AND ROWNUM → ORA-00933</li>
 *   <li>字符串字面量中的 WHERE/括号 干扰判定</li>
 * </ul>
 * 被 {@code OracleDialect.wrapPage} 与 {@code DataScopeService.decorateSql} 共用,
 * 保证"分页追加"与"权限 WHERE 追加"两处判定同源。
 */
public final class OuterWhere {

    private static final Pattern WHERE = Pattern.compile("\\bWHERE\\b", Pattern.CASE_INSENSITIVE);

    private OuterWhere() {}

    /** SQL 最外层(非括号内、非字符串字面量内)是否存在 WHERE 子句 */
    public static boolean exists(String sql) {
        if (sql == null || sql.isEmpty()) return false;
        StringBuilder outer = new StringBuilder(sql.length());
        int depth = 0;
        int i = 0;
        final int n = sql.length();
        while (i < n) {
            char c = sql.charAt(i);
            if (c == '\'' || c == '"') {
                i = skipQuoted(sql, i, c);   // 字面量整体跳过, 位置留空防拼词
                outer.append(' ');
                continue;
            }
            if (c == '(') {
                depth++;
                i++;
                continue;
            }
            if (c == ')') {
                if (depth > 0) depth--;
                i++;
                continue;
            }
            if (depth == 0) outer.append(c);
            i++;
        }
        return WHERE.matcher(outer).find();
    }

    /** 从开引号位置扫描到闭引号后的下一位置; 处理 '' / "" 双写转义 */
    private static int skipQuoted(String sql, int start, char quote) {
        int i = start + 1;
        final int n = sql.length();
        while (i < n) {
            if (sql.charAt(i) == quote) {
                if (i + 1 < n && sql.charAt(i + 1) == quote) {
                    i += 2;      // 转义双写
                    continue;
                }
                return i + 1;    // 闭合
            }
            i++;
        }
        return n;                 // 未闭合(非法SQL) — 消费到尾, 由执行层报错
    }
}
