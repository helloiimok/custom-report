/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.unit;

import com.customreport.infra.expr.BandCompiler;
import com.customreport.infra.expr.ExprException;
import com.customreport.infra.expr.ExprEvaluator;
import com.customreport.infra.expr.ExprNode;
import com.customreport.infra.expr.ExprParser;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 任务 3.3 验证：阈值分档 → AST 编译器
 * 核心断言（spec 场景）：同一数据集下分档配置与等价手写表达式命中集合与样式逐单元格相同
 */
class BandCompilerTest {

    private static final String FIELD = "收入";

    /** 手写等价规则（重叠阈值 + 首命中），来自 spec 场景原文: <1000 绿, <5000 紫 */
    private static final String[] MANUAL = {"收入 < 1000", "收入 < 5000"};
    private static final String[] STYLES = {"绿", "紫"};

    private static Map<String, Object> row(Object income) {
        Map<String, Object> m = new HashMap<>();
        m.put("收入", income);
        return m;
    }

    /** 手写规则: 按序首命中 */
    private static String manualFirstHit(Object income) {
        for (int i = 0; i < MANUAL.length; i++) {
            if (ExprEvaluator.hits(ExprParser.parse(MANUAL[i]), row(income))) return STYLES[i];
        }
        return null;
    }

    /** 分档编译链: 按序首命中 (与规则 priority 语义一致) */
    private static String compiledFirstHit(List<ExprNode> chain, Object income) {
        for (int i = 0; i < chain.size(); i++) {
            if (ExprEvaluator.hits(chain.get(i), row(income))) return STYLES[i];
        }
        return null;
    }

    @Test
    @DisplayName("spec 核心场景: 分档(<1000绿,<5000紫) 与等价手写表达式 逐单元格一致")
    void bandsEquivalentToManualRulesOnSameDataset() {
        List<ExprNode> chain = BandCompiler.compileAll(FIELD,
                List.of(new BigDecimal("1000"), new BigDecimal("5000")));

        Object[] dataset = {null, -50, 0, 999, 1000, 4999, 5000, 99999, "abc", "2500"};
        for (Object v : dataset) {
            assertThat(compiledFirstHit(chain, v))
                    .as("数据值=%s 时命中样式应与手写等价", v)
                    .isEqualTo(manualFirstHit(v));
        }
    }

    @Test
    @DisplayName("结构: bounds[1000,5000] → [f<1000, f>=1000 AND f<5000] 互斥链")
    void compilesExclusiveChain() {
        List<ExprNode> chain = BandCompiler.compileAll(FIELD,
                List.of(new BigDecimal("1000"), new BigDecimal("5000")));

        assertThat(chain).hasSize(2);
        assertThat(chain.get(0)).isInstanceOf(ExprNode.Cmp.class);
        ExprNode.Cmp first = (ExprNode.Cmp) chain.get(0);
        assertThat(first.op()).isEqualTo("<");
        assertThat(first.l()).isEqualTo(new ExprNode.Field("收入"));

        assertThat(chain.get(1)).isInstanceOf(ExprNode.Logic.class);
        ExprNode.Logic second = (ExprNode.Logic) chain.get(1);
        assertThat(second.op()).isEqualTo("and");
        assertThat(((ExprNode.Cmp) second.l()).op()).isEqualTo(">=");
        assertThat(((ExprNode.Cmp) second.r()).op()).isEqualTo("<");
    }

    @Test
    @DisplayName("开口末档: bounds[1000,null] → 3档, 末档 f>=1000")
    void openEndedLastBand() {
        List<ExprNode> chain = BandCompiler.compileAll(FIELD,
                Arrays.asList(new BigDecimal("1000"), null));

        assertThat(chain).hasSize(2);
        // 等价于手写: <1000 → 首档; >=1000 → 末档
        assertThat(ExprEvaluator.hits(chain.get(0), row(999))).isTrue();
        assertThat(ExprEvaluator.hits(chain.get(0), row(1000))).isFalse();
        assertThat(ExprEvaluator.hits(chain.get(1), row(1000))).isTrue();
        assertThat(ExprEvaluator.hits(chain.get(1), row(999))).isFalse();
        // null 数据两档都不命中
        assertThat(ExprEvaluator.hits(chain.get(0), row(null))).isFalse();
        assertThat(ExprEvaluator.hits(chain.get(1), row(null))).isFalse();
    }

    @Test
    @DisplayName("单档无界 [null] → 无条件命中 (整列着色场景)")
    void singleUnboundedBandIsAlwaysTrue() {
        List<ExprNode> chain = BandCompiler.compileAll(FIELD, Arrays.asList((BigDecimal) null));
        assertThat(chain).hasSize(1);
        assertThat(ExprEvaluator.hits(chain.get(0), row(null))).isTrue();
        assertThat(ExprEvaluator.hits(chain.get(0), row(1))).isTrue();
    }

    @Test
    @DisplayName("配置校验: 非递增/开口非末档/空表/空字段 分别报 position=-1")
    void validatesBandConfiguration() {
        assertThatThrownBy(() -> BandCompiler.compileAll(FIELD,
                List.of(new BigDecimal("5000"), new BigDecimal("1000"))))
                .isInstanceOf(ExprException.class)
                .satisfies(e -> {
                    assertThat(((ExprException) e).getPosition()).isEqualTo(-1);
                    assertThat(((ExprException) e).getMessage()).contains("严格递增");
                });

        assertThatThrownBy(() -> BandCompiler.compileAll(FIELD,
                Arrays.asList(null, new BigDecimal("1000"))))
                .isInstanceOf(ExprException.class)
                .satisfies(e -> assertThat(((ExprException) e).getMessage()).contains("最后一档"));

        assertThatThrownBy(() -> BandCompiler.compileAll(FIELD, List.of()))
                .isInstanceOf(ExprException.class)
                .satisfies(e -> assertThat(((ExprException) e).getMessage()).contains("至少"));

        assertThatThrownBy(() -> BandCompiler.band("  ", null, BigDecimal.ONE))
                .isInstanceOf(ExprException.class)
                .satisfies(e -> assertThat(((ExprException) e).getMessage()).contains("字段"));
    }

    @Test
    @DisplayName("编译产物可序列化为 condition_json 并往返 (与 CRUD 存储契约兼容)")
    void compiledChainNodesRoundTripThroughJson() {
        List<ExprNode> chain = BandCompiler.compileAll(FIELD,
                Arrays.asList(new BigDecimal("1000"), null));
        for (ExprNode node : chain) {
            String json = com.customreport.infra.expr.ExprJson.write(node);
            assertThat(json).contains("\"n\":");
            assertThat(com.customreport.infra.expr.ExprJson.read(json)).isEqualTo(node);
        }
    }
}
