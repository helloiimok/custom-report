/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.unit;

import com.customreport.module.dataset.entity.ReportDataScopeRule;
import com.customreport.module.dataset.service.DataScopeService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 任务2.3: decorateSql 外层判定 + 预览三段式子句顺序 (fix-oracle-dialect-wrapping)
 * 锁: 内层WHERE不再被当外层 / 外层WHERE正确AND / WHERE 永远先于 LIMIT
 */
class DataScopeDecorateSqlTest {

    private ReportDataScopeRule rule(long id, String field, String logicOp) {
        ReportDataScopeRule r = new ReportDataScopeRule();
        r.setId(id);
        r.setDatasetId(45L);
        r.setFieldName(field);
        r.setOperator("=");
        r.setValueExpr("1");
        r.setLogicOp(logicOp);
        return r;
    }

    // ===== decorateSql: 外层判定 =====

    @Test
    @DisplayName("★ 无WHERE(包装外层) → 追加 WHERE (修复前因内层WHERE误判成 AND)")
    void appendsWhereWhenNoOuterWhere() {
        String wrapper = "SELECT * FROM (SELECT x FROM t WHERE y = 1) ds";  // 内层有WHERE!
        String out = DataScopeService.decorateSqlStatic(wrapper, List.of(rule(1, "region_code", null)));
        assertThat(out).isEqualTo(wrapper + " WHERE region_code = #{_scope_1}");
        assertThat(out).doesNotContain(") AND");
    }

    @Test
    @DisplayName("外层已有WHERE → 追加 AND (行为保持)")
    void appendsAndWhenOuterWhereExists() {
        String outer = "SELECT * FROM (SELECT x FROM t) ds WHERE a = 1";
        String out = DataScopeService.decorateSqlStatic(outer, List.of(rule(1, "region_code", null)));
        assertThat(out).endsWith(" AND region_code = #{_scope_1}");
    }

    @Test
    @DisplayName("多规则: logicOp=OR 用 OR 连接, 默认 AND")
    void joinsRulesWithLogic() {
        String out = DataScopeService.decorateSqlStatic("SELECT * FROM (SELECT x FROM t) ds",
                List.of(rule(1, "a", null), rule(2, "b", "OR")));
        assertThat(out).endsWith(" WHERE (a = #{_scope_1} OR b = #{_scope_2})");
    }

    @Test
    @DisplayName("无规则 → SQL 原样返回")
    void noRulesReturnsOriginal() {
        String sql = "SELECT * FROM (SELECT x FROM t) ds LIMIT 10";
        assertThat(DataScopeService.decorateSqlStatic(sql, List.of())).isEqualTo(sql);
        assertThat(DataScopeService.decorateSqlStatic(sql, null)).isEqualTo(sql);
    }

    // ===== 预览三段式: 包装 → WHERE → LIMIT (子句顺序核心断言) =====

    @Test
    @DisplayName("★ 预览SQL: 权限WHERE 位于 LIMIT 之前 (修复前 LIMIT 之后才拼 WHERE, 任何方言都非法)")
    void previewClauseOrderWhereBeforeLimit() {
        String datasetSql = "SELECT region_code, name FROM demo_poverty_monitor WHERE status = 1";
        String out = DataScopeService.buildPreviewSql(datasetSql, List.of(rule(7, "region_code", null)));

        int whereAt = out.indexOf(" WHERE ");
        int limitAt = out.indexOf(" LIMIT ");
        assertThat(whereAt).isGreaterThan(0);
        assertThat(limitAt).isGreaterThan(whereAt);                     // WHERE 先于 LIMIT
        assertThat(out).doesNotContain("AS ");                        // 无 AS (Oracle 合法)
        assertThat(out).contains("FROM demo_poverty_monitor WHERE status = 1");  // 内层WHERE原样保留
        assertThat(out).endsWith(" LIMIT 10");
        // 完整形态快照
        assertThat(out).isEqualTo(
                "SELECT * FROM (SELECT region_code, name FROM demo_poverty_monitor WHERE status = 1) ds"
                + " WHERE region_code = #{_scope_7} LIMIT 10");
    }

    @Test
    @DisplayName("预览SQL 无规则: 包装 + LIMIT, 无权限条件")
    void previewWithoutRules() {
        String out = DataScopeService.buildPreviewSql("select AAB001 from ab10", List.of());
        assertThat(out).isEqualTo("SELECT * FROM (select AAB001 from ab10) ds LIMIT 10");
    }
}
