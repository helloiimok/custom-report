/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.unit;

import com.customreport.infra.exec.ColumnMeta;
import com.customreport.infra.expr.ExprJson;
import com.customreport.infra.expr.ExprParser;
import com.customreport.common.contract.StyleEvaluationRule;
import com.customreport.module.cellstyle.mapper.StyleRuleLookupMapper;
import com.customreport.common.contract.ReportStyleService;
import com.customreport.module.cellstyle.service.StyleEngine;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * 任务 4.1 验证：StyleEngine —— 显示值匹配、首命中、无规则、异常兜底、万行性能
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class StyleEngineTest {

    @Mock
    private StyleRuleLookupMapper mapper;

    @InjectMocks
    private StyleEngine engine;

    private static ColumnMeta col(String key) {
        return new ColumnMeta(key, key, "VARCHAR2");
    }

    /** 由表达式文本构造规则（存储契约：conditionJson = AST JSON） */
    private static StyleEvaluationRule rule(long id, String column, String expr, String styleJson, Boolean enabled) {
        return new StyleEvaluationRule(id, column, ExprJson.write(ExprParser.parse(expr)),
                styleJson, enabled == null || enabled);
    }

    @Test
    @DisplayName("显示值匹配: rows 已是列字典翻译后的显示值(男/女), 条件按显示值命中")
    void matchesDisplayValuesAfterDictTranslation() {
        List<ColumnMeta> cols = List.of(col("性别"));
        List<List<Object>> rows = List.of(List.of((Object) "男"), List.of((Object) "女"));
        List<StyleEvaluationRule> rules = List.of(
                rule(1, "性别", "性别 = '男'", "{\"color\":\"#f56c6c\"}", true));

        ReportStyleService.StyleMeta meta = engine.evaluateRules(rules, cols, rows);

        assertThat(meta).isNotNull();
        assertThat(meta.styleDefs()).hasSize(1);
        assertThat(meta.cells()).containsOnlyKeys("性别");
        assertThat(meta.cells().get("性别")).hasSize(1);
        assertThat(meta.cells().get("性别").get(0)).containsExactly(0, 0); // 仅行0(男)命中
    }

    @Test
    @DisplayName("首命中: 重叠规则 [收入<5000紫(先), 收入<1000绿(后)] → 800 命中紫(顺序最靠前)")
    void firstMatchWinsOnOverlap() {
        List<ColumnMeta> cols = List.of(col("收入"));
        List<List<Object>> rows = List.of(List.of((Object) 800));
        List<StyleEvaluationRule> rules = List.of(
                rule(1, "收入", "收入 < 5000", "{\"color\":\"purple\"}", true),
                rule(2, "收入", "收入 < 1000", "{\"color\":\"green\"}", true));

        ReportStyleService.StyleMeta meta = engine.evaluateRules(rules, cols, rows);

        assertThat(meta.cells().get("收入").get(0)).containsExactly(0, 0); // defIdx=0 → 紫
        assertThat(meta.styleDefs().get(0).get("color").asText()).isEqualTo("purple");
    }

    @Test
    @DisplayName("无规则/无命中/目标列不存在 → null")
    void returnsNullWhenNothingToStyle() {
        List<ColumnMeta> cols = List.of(col("收入"));

        assertThat(engine.evaluateRules(null, cols, List.of(List.of((Object) 1)))).isNull();
        assertThat(engine.evaluateRules(List.of(), cols, List.of(List.of((Object) 1)))).isNull();
        assertThat(engine.evaluateRules(List.of(rule(1, "不存在列", "1 = 1", "{}", true)),
                cols, List.of(List.of((Object) 1)))).isNull();
        // 规则存在但本页无命中
        assertThat(engine.evaluateRules(List.of(rule(1, "收入", "收入 > 999999", "{\"color\":\"red\"}", true)),
                cols, List.of(List.of((Object) 1)))).isNull();
    }

    @Test
    @DisplayName("坏 AST 规则跳过、不影响其余规则 (永不断执行)")
    void skipsBrokenRuleWithoutFailing() {
        List<ColumnMeta> cols = List.of(col("收入"));
        List<List<Object>> rows = List.of(List.of((Object) 100));

        var broken = new StyleEvaluationRule(null, "收入", "{\"n\":\"evil\"}", "{\"color\":\"red\"}", true);

        List<StyleEvaluationRule> rules = List.of(broken,
                rule(2, "收入", "收入 < 5000", "{\"color\":\"green\"}", true));

        ReportStyleService.StyleMeta meta = engine.evaluateRules(rules, cols, rows);
        assertThat(meta).isNotNull();                 // 好规则照常生效
        assertThat(meta.cells().get("收入").get(0)).containsExactly(0, 0);
        assertThat(meta.styleDefs()).hasSize(1);      // 坏规则未占 def 槽位
    }

    @Test
    @DisplayName("styleDefs 去重: 两列同一样式 → defs=1, 两列各引用 defIdx=0")
    void dedupesStyleDefs() {
        List<ColumnMeta> cols = List.of(col("性别"), col("民族"));
        List<List<Object>> rows = List.of(List.of((Object) "男", (Object) "汉族"));
        String style = "{\"color\":\"red\"}";
        List<StyleEvaluationRule> rules = List.of(
                rule(1, "性别", "性别 = '男'", style, true),
                rule(2, "民族", "民族 = '汉族'", style, true));

        ReportStyleService.StyleMeta meta = engine.evaluateRules(rules, cols, rows);

        assertThat(meta.styleDefs()).hasSize(1);
        assertThat(meta.cells().get("性别").get(0)).containsExactly(0, 0);
        assertThat(meta.cells().get("民族").get(0)).containsExactly(0, 0);
    }

    @Test
    @DisplayName("evaluate(reportId): enabled=false 规则被过滤 (DB 路径)")
    void dbPathFiltersDisabledRules() {
        List<ColumnMeta> cols = List.of(col("收入"));
        List<List<Object>> rows = List.of(List.of((Object) 100));
        when(mapper.selectByReportId(54L)).thenReturn(List.of(
                rule(1, "收入", "收入 < 5000", "{\"color\":\"green\"}", false),  // 停用
                rule(2, "收入", "收入 < 5000", "{\"color\":\"green\"}", true)));

        ReportStyleService.StyleMeta meta = engine.evaluate(54L, cols, rows);
        assertThat(meta).isNotNull();
        // 停用规则不贡献 defs —— 只有一条启用规则, dedup 后仍1个 def
        assertThat(meta.styleDefs()).hasSize(1);

        when(mapper.selectByReportId(54L)).thenReturn(List.of(
                rule(1, "收入", "收入 < 5000", "{\"color\":\"green\"}", false)));
        assertThat(engine.evaluate(54L, cols, rows)).isNull(); // 全停用 → null
    }

    @Test
    @DisplayName("性能: 万行×5列×2规则 求值中位数 < 300ms")
    void tenThousandRowsUnder300ms() {
        List<ColumnMeta> cols = List.of(col("c1"), col("c2"), col("c3"), col("收入"), col("标签"));
        List<StyleEvaluationRule> rules = List.of(
                rule(1, "收入", "收入 < 1000", "{\"color\":\"green\"}", true),
                rule(2, "标签", "标签 = '优'", "{\"color\":\"red\",\"bold\":true}", true));

        List<List<Object>> rows = new ArrayList<>(10000);
        for (int i = 0; i < 10000; i++) {
            rows.add(java.util.Arrays.asList((Object) ("v" + i), i, (Object) null, i % 2000,
                    i % 3 == 0 ? "优" : "良"));
        }
        List<ColumnMeta> colsFinal = List.copyOf(cols);
        List<StyleEvaluationRule> rulesFinal = List.copyOf(rules);

        // 全量预热 (长驻 JVM 为热态; 冷测受 JIT 编译干扰, 不反映稳态)
        engine.evaluateRules(rulesFinal, colsFinal, rows);

        long[] samplesMs = new long[5];
        for (int i = 0; i < samplesMs.length; i++) {
            samplesMs[i] = elapsedMillis(rulesFinal, colsFinal, rows);
        }
        java.util.Arrays.sort(samplesMs);
        long medianElapsedMs = samplesMs[samplesMs.length / 2];
        ReportStyleService.StyleMeta meta = engine.evaluateRules(rulesFinal, colsFinal, rows);

        assertThat(meta).isNotNull();
        assertThat(meta.cells().get("收入")).hasSize(5000);  // i%2000<1000 → 半数
        assertThat(meta.cells().get("标签")).hasSize(3334);  // i%3==0
        assertThat(medianElapsedMs)
            .as("万行样式求值稳态耗时中位数应在 300ms 内（样本: %s）",
                java.util.Arrays.toString(samplesMs))
            .isLessThan(300);
    }

    private long elapsedMillis(List<StyleEvaluationRule> rules, List<ColumnMeta> cols,
                               List<List<Object>> rows) {
        long startedAt = System.nanoTime();
        engine.evaluateRules(rules, cols, rows);
        return (System.nanoTime() - startedAt) / 1_000_000;
    }

    @Test
    @DisplayName("null 值行不命中任何数值规则")
    void nullRowsDoNotMatch() {
        List<ColumnMeta> cols = List.of(col("收入"));
        Map<String, Object> nullRow = new HashMap<>();
        List<List<Object>> rows = List.of(java.util.Arrays.asList((Object) null));

        ReportStyleService.StyleMeta meta = engine.evaluateRules(
                List.of(rule(1, "收入", "收入 < 1000", "{\"color\":\"green\"}", true)),
                cols, rows);
        assertThat(meta).isNull(); // 无命中
        assertThat(nullRow).isEmpty();
    }
}
