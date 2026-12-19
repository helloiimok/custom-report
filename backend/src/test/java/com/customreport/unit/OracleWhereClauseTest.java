/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.unit;

import com.customreport.infra.dialect.OuterWhere;
import com.customreport.infra.dialect.OracleDialect;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 任务1.1: 最外层 WHERE 判定矩阵 + OracleDialect.wrapPage 端到端行为
 * (OpenSpec fix-oracle-dialect-wrapping — ORA-00933 同族缺陷回归锁)
 */
class OracleWhereClauseTest {

    // ===== OuterWhere 判定矩阵 =====

    @Test
    @DisplayName("平坦SQL含WHERE → true (行为保持)")
    void flatWhereDetected() {
        assertThat(OuterWhere.exists("SELECT x FROM t WHERE y = 1")).isTrue();
        assertThat(OuterWhere.exists("SELECT x FROM t\nWHERE y = 1")).isTrue();
    }

    @Test
    @DisplayName("无WHERE → false")
    void noWhereDetected() {
        assertThat(OuterWhere.exists("SELECT a, b FROM ab10")).isFalse();
        assertThat(OuterWhere.exists(null)).isFalse();
        assertThat(OuterWhere.exists("")).isFalse();
    }

    @Test
    @DisplayName("★ 仅内层WHERE(子查询闭合后) → false — 修复核心")
    void innerWhereOnlyIsNotOuter() {
        assertThat(OuterWhere.exists(
                "SELECT * FROM (SELECT x FROM t WHERE y = 1) AS t")).isFalse();
        assertThat(OuterWhere.exists(
                "SELECT * FROM (select AAB001 from ab10 WHERE a=1) _ds")).isFalse();
        // 双层嵌套
        assertThat(OuterWhere.exists(
                "SELECT * FROM (SELECT * FROM (SELECT x FROM t WHERE y = 1) i) o")).isFalse();
    }

    @Test
    @DisplayName("外层+内层都有WHERE → true")
    void outerAndInnerWhere() {
        assertThat(OuterWhere.exists(
                "SELECT * FROM (SELECT x FROM t WHERE y = 1) o WHERE z = 2")).isTrue();
    }

    @Test
    @DisplayName("字符串字面量里的 WHERE 不算数")
    void whereInsideLiteralIgnored() {
        assertThat(OuterWhere.exists("SELECT 'where is here' FROM t")).isFalse();
        assertThat(OuterWhere.exists("SELECT 'it''s where' FROM t")).isFalse();
    }

    @Test
    @DisplayName("字符串字面量里的括号不参与深度计算")
    void literalParenDoesNotBreakScan() {
        assertThat(OuterWhere.exists("SELECT f(a, 'x)y') FROM t")).isFalse();
        assertThat(OuterWhere.exists("SELECT f(a, 'x)y') FROM t WHERE b = 1")).isTrue();
    }

    // ===== OracleDialect.wrapPage 端到端 (ORA-00933 修复锁) =====

    @Test
    @DisplayName("★ wrapPage: 内层WHERE+无外层 → WHERE ROWNUM, 绝不出 ') AND ROWNUM'")
    void wrapPageInnerWhereUsesWhereRownum() {
        OracleDialect d = new OracleDialect();
        String out = d.wrapPage("SELECT * FROM (SELECT x FROM t WHERE y = 1) AS t", 0, 5);
        assertThat(out).endsWith("WHERE ROWNUM <= 5");
        assertThat(out).doesNotContain(") AND ROWNUM");
    }

    @Test
    @DisplayName("wrapPage: 平坦WHERE → AND ROWNUM (行为保持)")
    void wrapPageFlatWhereKeepsAnd() {
        OracleDialect d = new OracleDialect();
        String out = d.wrapPage("SELECT x FROM t WHERE y = 1", 0, 5);
        assertThat(out).endsWith("AND ROWNUM <= 5");
    }

    @Test
    @DisplayName("wrapPage: 无WHERE → WHERE ROWNUM (行为保持)")
    void wrapPageNoWhere() {
        OracleDialect d = new OracleDialect();
        String out = d.wrapPage("SELECT x FROM t", 0, 5);
        assertThat(out).endsWith("WHERE ROWNUM <= 5");
    }

    @Test
    @DisplayName("wrapPage: offset>0 三层嵌套不受影响")
    void wrapPageOffsetNesting() {
        OracleDialect d = new OracleDialect();
        String out = d.wrapPage("SELECT * FROM (SELECT x FROM t WHERE y=1)", 10, 5);
        assertThat(out).contains("ROWNUM <= 15").contains("rn > 10");
    }
}
