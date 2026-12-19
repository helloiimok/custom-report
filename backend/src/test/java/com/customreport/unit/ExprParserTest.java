/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.unit;

import com.customreport.infra.expr.ExprException;
import com.customreport.infra.expr.ExprJson;
import com.customreport.infra.expr.ExprNode;
import com.customreport.infra.expr.ExprParser;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 任务 3.1 验证：词法 + 递归下降解析器
 * 覆盖 spec(expression-rule-engine)：文法/优先级、中文与引号字段、错误位置、限额、AST JSON 往返
 */
class ExprParserTest {

    @Test
    @DisplayName("多字段运算: 纯收入/家庭人口数>3000 AND 无劳动力人数=0")
    void parsesMultiFieldArithmetic() {
        ExprNode root = ExprParser.parse("纯收入 / 家庭人口数 > 3000 AND 无劳动力人数 = 0");

        assertThat(root).isInstanceOf(ExprNode.Logic.class);
        ExprNode.Logic and = (ExprNode.Logic) root;
        assertThat(and.op()).isEqualTo("and");

        assertThat(and.l()).isInstanceOf(ExprNode.Cmp.class);
        ExprNode.Cmp gt = (ExprNode.Cmp) and.l();
        assertThat(gt.op()).isEqualTo(">");
        assertThat(gt.l()).isInstanceOf(ExprNode.Arith.class);
        ExprNode.Arith div = (ExprNode.Arith) gt.l();
        assertThat(div.op()).isEqualTo("/");
        assertThat(div.l()).isEqualTo(new ExprNode.Field("纯收入"));
        assertThat(div.r()).isEqualTo(new ExprNode.Field("家庭人口数"));
        assertThat(((ExprNode.Lit) gt.r()).v())
                .isInstanceOfSatisfying(BigDecimal.class, b -> assertThat(b.intValue()).isEqualTo(3000));

        assertThat(and.r()).isInstanceOf(ExprNode.Cmp.class);
        ExprNode.Cmp eq = (ExprNode.Cmp) and.r();
        assertThat(eq.op()).isEqualTo("=");
        assertThat(eq.l()).isEqualTo(new ExprNode.Field("无劳动力人数"));
    }

    @Test
    @DisplayName("中文裸标识符 + 双引号字段(空格/关键字) + 单引号字符串")
    void parsesChineseAndQuotedIdentifiers() {
        assertThat(ExprParser.parse("收入 > 1"))
                .isInstanceOfSatisfying(ExprNode.Cmp.class, c ->
                        assertThat(c.l()).isEqualTo(new ExprNode.Field("收入")));

        assertThat(ExprParser.parse("\"家庭 人口\" > 1"))
                .isInstanceOfSatisfying(ExprNode.Cmp.class, c ->
                        assertThat(c.l()).isEqualTo(new ExprNode.Field("家庭 人口")));

        assertThat(ExprParser.parse("\"and\" > 1"))
                .isInstanceOfSatisfying(ExprNode.Cmp.class, c ->
                        assertThat(c.l()).isEqualTo(new ExprNode.Field("and")));

        assertThat(ExprParser.parse("name = '郭''珍'"))
                .isInstanceOfSatisfying(ExprNode.Cmp.class, c ->
                        // SQL 风格 '' 转义单引号: '郭''珍' -> 郭'珍
                        assertThat(((ExprNode.Lit) c.r()).v()).isEqualTo("郭'珍"));
    }

    @Test
    @DisplayName("字面量: 数字/小数/布尔/null/负号折叠")
    void parsesLiterals() {
        assertThat(ExprParser.parse("x = -3000"))
                .isInstanceOfSatisfying(ExprNode.Cmp.class, c -> {
                    assertThat(((ExprNode.Lit) c.r()).v())
                            .isInstanceOfSatisfying(BigDecimal.class, b -> assertThat(b.intValue()).isEqualTo(-3000));
                });
        assertThat(ExprParser.parse("flag = TRUE AND y = NULL"))
                .isInstanceOfSatisfying(ExprNode.Logic.class, l -> {
                    assertThat(((ExprNode.Lit) ((ExprNode.Cmp) l.l()).r()).v()).isEqualTo(Boolean.TRUE);
                    assertThat(((ExprNode.Lit) ((ExprNode.Cmp) l.r()).r()).v()).isNull();
                });
        assertThat(ExprParser.parse("rate >= 1.5"))
                .isInstanceOfSatisfying(ExprNode.Cmp.class, c ->
                        assertThat(((ExprNode.Lit) c.r()).v())
                                .isInstanceOfSatisfying(BigDecimal.class, b ->
                                        assertThat(b).isEqualByComparingTo("1.5")));
    }

    @Test
    @DisplayName("优先级: a+b*c>10 OR NOT d=e → or( cmp(+,*(...)), not(cmp) )")
    void precedenceMatchesSpecChain() {
        ExprNode root = ExprParser.parse("a + b * c > 10 OR NOT d = e");

        assertThat(root).isInstanceOf(ExprNode.Logic.class);
        ExprNode.Logic or = (ExprNode.Logic) root;
        assertThat(or.op()).isEqualTo("or");

        ExprNode.Cmp gt = (ExprNode.Cmp) or.l();
        assertThat(gt.op()).isEqualTo(">");
        ExprNode.Arith plus = (ExprNode.Arith) gt.l();
        assertThat(plus.op()).isEqualTo("+");
        assertThat(((ExprNode.Arith) plus.r()).op()).isEqualTo("*"); // 乘法先于加法

        assertThat(or.r()).isInstanceOf(ExprNode.Not.class);
        assertThat(((ExprNode.Not) or.r()).e()).isInstanceOf(ExprNode.Cmp.class); // NOT 松于比较: NOT (d=e)
        assertThat(((ExprNode.Cmp) ((ExprNode.Not) or.r()).e()).op()).isEqualTo("=");
    }

    @Test
    @DisplayName("语法错误位置回传: 收入 < < 1000 → 位置5 期望操作数")
    void syntaxErrorCarriesPosition() {
        assertThatThrownBy(() -> ExprParser.parse("收入 < < 1000"))
                .isInstanceOf(ExprException.class)
                .satisfies(e -> {
                    ExprException ex = (ExprException) e;
                    assertThat(ex.getPosition()).isEqualTo(5);
                    assertThat(ex.getMessage()).contains("期望操作数").contains("位置 5");
                });
    }

    @Test
    @DisplayName("未闭合/非法字符错误")
    void lexicalErrorsCarryPosition() {
        assertThatThrownBy(() -> ExprParser.parse("name = '郭"))
                .isInstanceOf(ExprException.class)
                .satisfies(e -> assertThat(((ExprException) e).getMessage()).contains("未闭合"));

        assertThatThrownBy(() -> ExprParser.parse("a @ b"))
                .isInstanceOf(ExprException.class)
                .satisfies(e -> {
                    assertThat(((ExprException) e).getPosition()).isEqualTo(2);
                    assertThat(((ExprException) e).getMessage()).contains("非法字符");
                });
    }

    @Test
    @DisplayName("未知函数 system(1) → 校验期报未知函数+位置")
    void rejectsUnknownFunctionAtValidationTime() {
        assertThatThrownBy(() -> ExprParser.parse("system(1) > 0"))
                .isInstanceOf(ExprException.class)
                .satisfies(e -> {
                    assertThat(((ExprException) e).getPosition()).isZero();
                    assertThat(((ExprException) e).getMessage()).contains("未知函数 system");
                });
    }

    @Test
    @DisplayName("函数参数个数校验: abs(1,2) 拒绝")
    void rejectsWrongArity() {
        assertThatThrownBy(() -> ExprParser.parse("abs(1, 2) > 0"))
                .isInstanceOf(ExprException.class)
                .satisfies(e -> assertThat(((ExprException) e).getMessage()).contains("abs").contains("参数"));
    }

    @Test
    @DisplayName("限额: 长度>1000 / 深度>32 / 节点>512 分别拒绝")
    void enforcesLimits() {
        assertThatThrownBy(() -> ExprParser.parse("1".repeat(1001)))
                .isInstanceOf(ExprException.class)
                .satisfies(e -> assertThat(((ExprException) e).getMessage()).contains("超长"));

        String deep = "(".repeat(40) + "1" + ")".repeat(40);
        assertThatThrownBy(() -> ExprParser.parse(deep))
                .isInstanceOf(ExprException.class)
                .satisfies(e -> assertThat(((ExprException) e).getMessage()).contains("嵌套层级"));

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 256; i++) sb.append("1+");
        sb.append("1"); // 257 字面量 + 256 算术 = 513 节点
        assertThat(sb.length()).isLessThanOrEqualTo(ExprParser.MAX_LENGTH);
        assertThatThrownBy(() -> ExprParser.parse(sb.toString()))
                .isInstanceOf(ExprException.class)
                .satisfies(e -> assertThat(((ExprException) e).getMessage()).contains("节点数"));
    }

    @Test
    @DisplayName("尾部残余输入报错: 1 2")
    void rejectsTrailingTokens() {
        assertThatThrownBy(() -> ExprParser.parse("1 2"))
                .isInstanceOf(ExprException.class)
                .satisfies(e -> assertThat(((ExprException) e).getMessage()).contains("意外的输入"));
    }

    @Test
    @DisplayName("AST JSON 往返: parse → write → read 等价, 且带 n 判别字段")
    void jsonRoundTrip() {
        String text = "纯收入 / 家庭人口数 > 3000 AND 无劳动力人数 = 0";
        ExprNode ast = ExprParser.parse(text);

        String json = ExprJson.write(ast);
        assertThat(json).contains("\"n\":\"logic\"").contains("\"n\":\"arith\"")
                .contains("\"n\":\"field\"").contains("\"n\":\"lit\"").contains("\"n\":\"cmp\"");

        ExprNode back = ExprJson.read(json);
        assertThat(back).isEqualTo(ast);

        // 非法 AST JSON -> ExprException(position=-1)
        assertThatThrownBy(() -> ExprJson.read("{\"n\":\"evil\"}"))
                .isInstanceOf(ExprException.class)
                .satisfies(e -> assertThat(((ExprException) e).getPosition()).isEqualTo(-1));
    }
}
