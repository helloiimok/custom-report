/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.infra.expr;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * 阈值分档 → AST 编译器（设计决策 3：分档 UI 是同一 AST 的语法糖）。
 * <p>
 * 输入语义（与分档编辑器行一一对应）：第 i 行 = 该档的排他上界 high_i；
 * 最后一档上界可为 null（表示 +∞ 开口档）。档位语义：
 * <pre>
 *   band_0        : field &lt; high_0                    （下界 -∞）
 *   band_i (中间) : field &gt;= high_{i-1} AND field &lt; high_i
 *   band_last(null上界): field &gt;= high_{N-1}          （开口 +∞）
 * </pre>
 * 编译产物互斥，配合规则 priority 顺序求值，与"重叠阈值 + 首命中"的手写表达式命中集合等价。
 */
public final class BandCompiler {

    private BandCompiler() {}

    /**
     * 单档编译：[low, high) 半开区间，low/high 可为 null（-∞/+∞）。
     * 两端皆 null → 无条件命中 Lit(TRUE)。
     *
     * @throws ExprException 配置非法（position=-1）
     */
    public static ExprNode band(String field, BigDecimal low, BigDecimal high) {
        if (field == null || field.isBlank()) {
            throw new ExprException(-1, "分档字段不能为空");
        }
        ExprNode.Field f = new ExprNode.Field(field.trim());
        if (low == null && high == null) {
            return new ExprNode.Lit(Boolean.TRUE);
        }
        if (high != null) {
            ExprNode upper = new ExprNode.Cmp("<", f, new ExprNode.Lit(high));
            if (low == null) return upper;
            ExprNode lower = new ExprNode.Cmp(">=", new ExprNode.Field(field.trim()), new ExprNode.Lit(low));
            return new ExprNode.Logic("and", lower, upper);
        }
        return new ExprNode.Cmp(">=", f, new ExprNode.Lit(low));
    }

    /**
     * 整表分档编译：每档一个节点，按输入顺序即档位顺序。
     *
     * @param bounds 每档排他上界；仅允许最后一档为 null（+∞）；非 null 元素必须严格递增
     * @return 与 bounds 等长的互斥条件链
     * @throws ExprException 配置非法（position=-1）
     */
    public static List<ExprNode> compileAll(String field, List<BigDecimal> bounds) {
        if (bounds == null || bounds.isEmpty()) {
            throw new ExprException(-1, "分档至少需要一档");
        }
        BigDecimal prevHigh = null;
        List<ExprNode> chain = new ArrayList<>(bounds.size());
        for (int i = 0; i < bounds.size(); i++) {
            BigDecimal high = bounds.get(i);
            if (high == null && i != bounds.size() - 1) {
                throw new ExprException(-1, "只有最后一档允许开口(+∞), 第 " + (i + 1) + " 档上界为 null");
            }
            if (high != null) {
                if (prevHigh != null && high.compareTo(prevHigh) <= 0) {
                    throw new ExprException(-1, "分档上界必须严格递增: 第 "
                            + (i + 1) + " 档 (" + high + ") <= 第 " + i + " 档 (" + prevHigh + ")");
                }
                if (prevHigh == null && i > 0) {
                    // prevHigh 为 null 只可能发生在末档, 不会到这
                    throw new ExprException(-1, "分档上界非法");
                }
            } else if (prevHigh == null && i > 0) {
                throw new ExprException(-1, "分档上界非法");
            }
            chain.add(band(field, prevHigh, high));
            prevHigh = high != null ? high : prevHigh;
        }
        return chain;
    }
}
