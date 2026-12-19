/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.unit;

import com.customreport.infra.expr.ExprEvaluator;
import com.customreport.infra.expr.ExprException;
import com.customreport.infra.expr.ExprNode;
import com.customreport.infra.expr.ExprParser;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 任务 3.2 验证：白名单 AST 求值器 —— 测试向量逐条对应 spec(expression-rule-engine) 场景
 */
class ExprEvaluatorTest {

    private boolean hits(String expr, Map<String, Object> row) {
        return ExprEvaluator.hits(ExprParser.parse(expr), row);
    }

    @Test
    @DisplayName("spec: isNull(收入) — 空值行不命中 收入<1000, 命中 isNull(收入)")
    void nullSemanticsPerSpec() {
        // Map.of 不允许 null value, 用 HashMap 构造真实 null
        Map<String, Object> row = new java.util.HashMap<>();
        row.put("收入", null);

        assertThat(hits("收入 < 1000", row)).isFalse();     // null 比较不命中
        assertThat(hits("收入 > 1000", row)).isFalse();
        assertThat(hits("isNull(收入)", row)).isTrue();     // 显式判空
        assertThat(hits("NOT isNull(收入)", row)).isFalse();

        row.put("收入", 500);
        assertThat(hits("isNull(收入)", row)).isFalse();
        assertThat(hits("收入 < 1000", row)).isTrue();
    }

    @Test
    @DisplayName("spec: \"999\">100 数值成立 (字符串可数值化按数值比)")
    void numericStringComparisonPerSpec() {
        assertThat(hits("'999' > 100", Map.of())).isTrue();
        assertThat(hits("code > 100", Map.of("code", "999"))).isTrue();
        // 非数值字符串走字典序回退: "abc" > "100" (spec: 否则按字符串比较)
        assertThat(hits("code > 100", Map.of("code", "abc"))).isTrue();
        assertThat(hits("'B' > 'A'", Map.of())).isTrue();   // 字符串回退字典序
        assertThat(hits("a = '1' ", Map.of("a", 1))).isTrue(); // 跨类型数值等值
    }

    @Test
    @DisplayName("spec: 人口数=0 → 除零不命中, 不抛异常, 报表其余规则继续")
    void divisionByZeroMissesWithoutThrowing() {
        Map<String, Object> row = Map.of("纯收入", 90000, "家庭人口数", 0);

        assertThat(hits("纯收入 / 家庭人口数 > 3000", row)).isFalse(); // 不抛, 不命中
        assertThat(hits("纯收入 % 家庭人口数 = 0", row)).isFalse();

        // 除零沿逻辑向上传播: 整体不命中(不因 NOT 翻转)
        assertThat(hits("NOT (纯收入 / 家庭人口数 > 3000)", row)).isFalse();

        // 正常除法照常命中
        Map<String, Object> ok = Map.of("纯收入", 90000, "家庭人口数", 4);
        assertThat(hits("纯收入 / 家庭人口数 > 3000", ok)).isTrue();
    }

    @Test
    @DisplayName("spec: BigDecimal 精确数值比较 (0.1+0.2 精确等于 0.3, 二进制浮点会失真)")
    void bigDecimalPrecision() {
        assertThat(hits("0.1 + 0.2 = 0.3", Map.of())).isTrue();   // double 下此式为假
        assertThat(hits("0.1 + 0.2 > 0.3", Map.of())).isFalse();  // 精确等于, 不大于
        assertThat(hits("1.0 = 1", Map.of())).isTrue();           // compareTo 忽略 scale
    }

    @Test
    @DisplayName("多字段运算与优先级端到端")
    void multiFieldArithmeticEndToEnd() {
        Map<String, Object> row = Map.of("纯收入", 50000, "家庭人口数", 4, "无劳动力人数", 0);
        assertThat(hits("纯收入 / 家庭人口数 > 3000 AND 无劳动力人数 = 0", row)).isTrue();

        Map<String, Object> labor = Map.of("纯收入", 50000, "家庭人口数", 4, "无劳动力人数", 2);
        assertThat(hits("纯收入 / 家庭人口数 > 3000 AND 无劳动力人数 = 0", labor)).isFalse();
    }

    @Test
    @DisplayName("Boolean 等值/混合比较; 非布尔顶层结果不命中")
    void booleanAndTruthySemantics() {
        assertThat(hits("active = TRUE", Map.of("active", true))).isTrue();
        assertThat(hits("active = TRUE", Map.of("active", false))).isFalse();
        // 无法比较的组合 → 不命中
        assertThat(hits("active > 1", Map.of("active", true))).isFalse();
        // 顶层非布尔值(裸字段返回数字) → 不算命中
        assertThat(hits("income", Map.of("income", 100))).isFalse();
        assertThat(hits("income", Map.of("income", true))).isTrue();
        // 字段缺失 key → null → 不命中
        assertThat(hits("missing < 5", Map.of())).isFalse();
    }

    @Test
    @DisplayName("短路: 左假不求右 / 左真不求右 (右含非法除法也不执行)")
    void shortCircuit() {
        assertThat(hits("FALSE AND income / 0 > 1", Map.of("income", 1))).isFalse();
        assertThat(hits("TRUE OR income / 0 > 1", Map.of("income", 1))).isTrue();
    }

    @Test
    @DisplayName("白名单函数全向量: abs/round/min/max/len/contains/upper/lower")
    void whitelistFunctionVectors() {
        assertThat(hits("abs(x) = 5", Map.of("x", -5))).isTrue();
        assertThat(hits("round(r, 2) = 2.57", Map.of("r", 2.567))).isTrue();
        assertThat(hits("round(r) = 3", Map.of("r", 2.567))).isTrue();
        assertThat(hits("min(3, 1, 2) = 1", Map.of())).isTrue();
        assertThat(hits("max(3, 1, 2) = 3", Map.of())).isTrue();
        assertThat(hits("len('abc') = 3", Map.of())).isTrue();
        assertThat(hits("contains(name, '郭')", Map.of("name", "郭传珍"))).isTrue();
        assertThat(hits("contains(name, '李')", Map.of("name", "郭传珍"))).isFalse();
        assertThat(hits("upper(s) = 'AB'", Map.of("s", "ab"))).isTrue();
        assertThat(hits("lower(s) = 'ab'", Map.of("S".replace('S', 's'), "AB"))).isTrue();
        // 非适用类型 → null → 不命中, 不抛
        assertThat(hits("abs(x) = 5", Map.of("x", "abc"))).isFalse();
        Map<String, Object> nullA = new java.util.HashMap<>();
        nullA.put("a", null);
        assertThat(hits("contains(a, b)", nullA)).isFalse();
    }

    @Test
    @DisplayName("spec: 未知函数 system(1) 报未知函数 — 解析期拒绝, 永不到求值期")
    void unknownFunctionRejectedAtParseTime() {
        assertThatThrownBy(() -> ExprParser.parse("system(1) > 0"))
                .isInstanceOf(ExprException.class)
                .hasMessageContaining("未知函数");
    }

    @Test
    @DisplayName("非数值算术 → null → 不命中且不抛")
    void nonNumericArithmeticMissesQuietly() {
        assertThat(hits("name + 1 > 3", Map.of("name", "郭珍"))).isFalse();
        Map<String, Object> nullName = new java.util.HashMap<>();
        nullName.put("name", null);
        assertThat(hits("name + 1 > 3", nullName)).isFalse();
    }

    @Test
    @DisplayName("试算入口 evaluate 返回中间值供预览端点使用")
    void evaluateExposesIntermediateValue() {
        ExprNode ast = ExprParser.parse("纯收入 / 家庭人口数");
        Object v = ExprEvaluator.evaluate(ast, Map.of("纯收入", 900, "家庭人口数", 4));
        assertThat(v.toString()).startsWith("225");
    }
}
