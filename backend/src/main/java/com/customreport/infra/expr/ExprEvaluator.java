/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.infra.expr;

import lombok.extern.slf4j.Slf4j;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;

/**
 * 白名单 AST 安全求值器（设计决策 2）。
 * <p>
 * 语义（spec expression-rule-engine）：
 * <ul>
 *   <li>null：比较/算术遇 null → 不命中（非 SQL 三值逻辑）；判空显式 isNull()</li>
 *   <li>数值：BigDecimal 精确比较，两侧可数值化即按数值比，否则字符串比；Boolean 只支持 =/!=</li>
 *   <li>除零：整条表达式判不命中 + 记日志，绝不抛出（永不断执行）</li>
 *   <li>短路：AND/OR 短路；DIV0 哨兵沿表达式向上传播</li>
 *   <li>行访问：仅按 key 取值，无属性遍历（安全边界）</li>
 * </ul>
 * 命中判定：求值结果 === Boolean.TRUE 才算命中。
 */
@Slf4j
public final class ExprEvaluator {

    /** 除零哨兵：向上传播，最终命中判定为 false */
    private static final Object DIV_ZERO = new Object();

    private ExprEvaluator() {}

    /** 规则命中入口 */
    public static boolean hits(ExprNode node, Map<String, Object> row) {
        return Boolean.TRUE.equals(evaluate(node, row));
    }

    /** 求值入口（供试算端点展示中间值） */
    public static Object evaluate(ExprNode node, Map<String, Object> row) {
        if (node == null) return false;
        return eval(node, row == null ? Map.of() : row);
    }

    /** 调用方判断求值结果是否为除零哨兵（此时业务上应降级为空/不命中）。 */
    public static boolean isDivZero(Object value) {
        return value == DIV_ZERO;
    }

    private static Object eval(ExprNode node, Map<String, Object> row) {
        if (node instanceof ExprNode.Lit lit) {
            return lit.v();
        }
        if (node instanceof ExprNode.Field f) {
            return row.get(f.f()); // 仅按 key 取值
        }
        if (node instanceof ExprNode.Arith a) {
            return evalArith(a, row);
        }
        if (node instanceof ExprNode.Cmp c) {
            Object l = eval(c.l(), row);
            if (l == DIV_ZERO) return DIV_ZERO;
            Object r = eval(c.r(), row);
            if (r == DIV_ZERO) return DIV_ZERO;
            return compare(l, c.op(), r);
        }
        if (node instanceof ExprNode.Logic g) {
            return evalLogic(g, row);
        }
        if (node instanceof ExprNode.Not n) {
            Object v = eval(n.e(), row);
            if (v == DIV_ZERO) return DIV_ZERO;
            if (v == null) return null; // NOT null → null → 不命中
            return asBoolean(v) != Boolean.TRUE;
        }
        if (node instanceof ExprNode.Call call) {
            return evalCall(call, row);
        }
        log.warn("未知 AST 节点类型: {}", node.getClass().getSimpleName());
        return false;
    }

    // ===== 逻辑（短路 + DIV0 传播） =====

    private static Object evalLogic(ExprNode.Logic g, Map<String, Object> row) {
        Object l = eval(g.l(), row);
        if (l == DIV_ZERO) return DIV_ZERO; // 整体不命中优先于短路
        boolean lTrue = asBoolean(l) == Boolean.TRUE;

        if ("and".equals(g.op())) {
            if (!lTrue) return false;           // 短路: 左假不求右
            return eval(g.r(), row);            // 右为 null/DIV0/布尔 → 原样传播
        }
        if ("or".equals(g.op())) {
            if (lTrue) return true;             // 短路: 左真不求右
            return eval(g.r(), row);
        }
        log.warn("未知逻辑运算符: {}", g.op());
        return false;
    }

    // ===== 算术 =====

    private static Object evalArith(ExprNode.Arith a, Map<String, Object> row) {
        if ("neg".equals(a.op())) {
            Object v = eval(a.l(), row);
            if (v == DIV_ZERO) return DIV_ZERO;
            BigDecimal n = toBigDecimal(v);
            return n == null ? null : n.negate();
        }
        Object lv = eval(a.l(), row);
        if (lv == DIV_ZERO) return DIV_ZERO;
        Object rv = eval(a.r(), row);
        if (rv == DIV_ZERO) return DIV_ZERO;

        BigDecimal l = toBigDecimal(lv);
        BigDecimal r = toBigDecimal(rv);
        if (l == null || r == null) return null; // 非数值/null → null → 不命中（不抛）

        switch (a.op()) {
            case "+": return l.add(r);
            case "-": return l.subtract(r);
            case "*": return l.multiply(r);
            case "/":
                if (r.signum() == 0) return divZero();
                // 12位精度足够业务比较且避免无限小数
                return l.divide(r, 12, RoundingMode.HALF_UP);
            case "%":
                if (r.signum() == 0) return divZero();
                return l.remainder(r);
            default:
                log.warn("未知算术运算符: {}", a.op());
                return null;
        }
    }

    private static Object divZero() {
        log.debug("表达式除零, 该规则本行不命中");
        return DIV_ZERO;
    }

    // ===== 比较 =====

    private static Object compare(Object l, String op, Object r) {
        if (l == null || r == null) return false; // null 比较一律不命中

        BigDecimal ln = toBigDecimal(l);
        BigDecimal rn = toBigDecimal(r);
        if (ln != null && rn != null) {
            int cmp = ln.compareTo(rn);
            return switch (op) {
                case "=" -> cmp == 0;
                case "!=" -> cmp != 0;
                case "<" -> cmp < 0;
                case "<=" -> cmp <= 0;
                case ">" -> cmp > 0;
                case ">=" -> cmp >= 0;
                default -> false;
            };
        }

        if (l instanceof Boolean || r instanceof Boolean) {
            // Boolean 只支持等值; 混合类型比较 = 无法比较 → 不命中
            if (l instanceof Boolean rb && r instanceof Boolean lb) {
                return "=".equals(op) ? rb.equals(lb) : "!=".equals(op) && !rb.equals(lb);
            }
            return false;
        }

        // 字符串回退
        int cmp = l.toString().compareTo(r.toString());
        return switch (op) {
            case "=" -> cmp == 0;
            case "!=" -> cmp != 0;
            case "<" -> cmp < 0;
            case "<=" -> cmp <= 0;
            case ">" -> cmp > 0;
            case ">=" -> cmp >= 0;
            default -> false;
        };
    }

    // ===== 白名单函数 =====

    private static Object evalCall(ExprNode.Call call, Map<String, Object> row) {
        List<ExprNode> args = call.args();
        Object[] vals = new Object[args.size()];
        for (int i = 0; i < vals.length; i++) {
            vals[i] = eval(args.get(i), row);
            if (vals[i] == DIV_ZERO) return DIV_ZERO;
        }

        switch (call.f()) {
            case "isNull":
                return vals[0] == null;
            case "abs": {
                BigDecimal v = toBigDecimal(vals[0]);
                return v == null ? null : v.abs();
            }
            case "round": {
                BigDecimal v = toBigDecimal(vals[0]);
                if (v == null) return null;
                int digits = 0;
                if (vals.length > 1) {
                    BigDecimal d = toBigDecimal(vals[1]);
                    if (d == null) return null;
                    digits = d.intValue();
                }
                return v.setScale(digits, RoundingMode.HALF_UP);
            }
            case "min":
            case "max": {
                BigDecimal best = null;
                for (Object val : vals) {
                    BigDecimal b = toBigDecimal(val);
                    if (b == null) return null;
                    if (best == null) best = b;
                    else best = "min".equals(call.f())
                            ? (b.compareTo(best) < 0 ? b : best)
                            : (b.compareTo(best) > 0 ? b : best);
                }
                return best;
            }
            case "len":
                return vals[0] == null ? null : vals[0].toString().length();
            case "contains": {
                if (vals[0] == null || vals[1] == null) return null;
                return vals[0].toString().contains(vals[1].toString());
            }
            case "upper":
                return vals[0] == null ? null : vals[0].toString().toUpperCase();
            case "lower":
                return vals[0] == null ? null : vals[0].toString().toLowerCase();
            default:
                // 解析期已白名单校验, 理论不可达; 兜底不命中
                log.warn("未知函数: {}", call.f());
                return false;
        }
    }

    // ===== 工具 =====

    /** Boolean.TRUE 才算真；其余（null/数字/字符串/DIV0）一律非真 */
    private static Boolean asBoolean(Object v) {
        if (v instanceof Boolean b) return b;
        return Boolean.FALSE;
    }

    /** Number / 可数值化 String → BigDecimal；其余 null */
    private static BigDecimal toBigDecimal(Object v) {
        if (v == null) return null;
        if (v instanceof BigDecimal bd) return bd;
        if (v instanceof Number n) {
            try {
                return new BigDecimal(n.toString());
            } catch (NumberFormatException e) {
                return null;
            }
        }
        if (v instanceof String s) {
            String t = s.trim();
            if (t.isEmpty()) return null;
            try {
                return new BigDecimal(t);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }
}
