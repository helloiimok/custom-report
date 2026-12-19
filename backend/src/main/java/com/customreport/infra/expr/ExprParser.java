/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.infra.expr;

import com.customreport.infra.expr.ExprLexer.Token;
import com.customreport.infra.expr.ExprLexer.Type;

import java.math.BigDecimal;
import java.util.List;

/**
 * 递归下降解析器：or → and → not → 比较 → 加减 → 乘除 → 一元 → 原子。
 * <p>
 * 安全限额（spec：表达式注入/资源耗尽防护）：
 * 长度 ≤ 1000、嵌套深度 ≤ 32、节点数 ≤ 512；函数名/参数个数经 {@link Functions} 白名单校验。
 * NOT 绑定松于比较、紧于 AND：{@code NOT a = b} 解析为 NOT (a = b)。
 */
public final class ExprParser {

    public static final int MAX_LENGTH = 1000;
    public static final int MAX_DEPTH = 32;
    public static final int MAX_NODES = 512;

    private final List<Token> tokens;
    private final String src;
    private int idx;
    private int nodeCount;

    private ExprParser(String text) {
        this.src = text;
        this.tokens = new ExprLexer(text).tokenize();
    }

    /** 解析入口；任何语法/限额/白名单问题抛 {@link ExprException}（含字符偏移） */
    public static ExprNode parse(String text) {
        if (text == null || text.isBlank()) {
            throw new ExprException(0, "表达式不能为空");
        }
        if (text.length() > MAX_LENGTH) {
            throw new ExprException(MAX_LENGTH, "表达式超长 (" + text.length() + " > " + MAX_LENGTH + ")");
        }
        ExprParser p = new ExprParser(text);
        ExprNode node = p.orExpr(0);
        Token t = p.peek();
        if (t.type() != Type.EOF) {
            throw new ExprException(t.pos(), "意外的输入 '" + t.text() + "'，表达式已完整解析");
        }
        return node;
    }

    // ===== 各层级（d = 当前嵌套深度） =====

    private ExprNode orExpr(int d) {
        ExprNode left = andExpr(d);
        while (peek().type() == Type.KW_OR) {
            Token op = next();
            checkDepth(d + 1, op);
            left = node(new ExprNode.Logic("or", left, andExpr(d + 1)));
        }
        return left;
    }

    private ExprNode andExpr(int d) {
        ExprNode left = notExpr(d);
        while (peek().type() == Type.KW_AND) {
            Token op = next();
            checkDepth(d + 1, op);
            left = node(new ExprNode.Logic("and", left, notExpr(d + 1)));
        }
        return left;
    }

    private ExprNode notExpr(int d) {
        if (peek().type() == Type.KW_NOT) {
            Token op = next();
            checkDepth(d + 1, op);
            return node(new ExprNode.Not(notExpr(d + 1)));
        }
        return cmpExpr(d);
    }

    private ExprNode cmpExpr(int d) {
        ExprNode left = addExpr(d);
        Token t = peek();
        if (t.type() == Type.OP && isCompareOp(t.text())) {
            next();
            String op = normalizeOp(t.text());
            ExprNode right = addExpr(d);
            return node(new ExprNode.Cmp(op, left, right));
        }
        return left;
    }

    private ExprNode addExpr(int d) {
        ExprNode left = mulExpr(d);
        while (peek().type() == Type.OP && (peek().text().equals("+") || peek().text().equals("-"))) {
            Token op = next();
            left = node(new ExprNode.Arith(op.text(), left, mulExpr(d)));
        }
        return left;
    }

    private ExprNode mulExpr(int d) {
        ExprNode left = unaryExpr(d);
        while (peek().type() == Type.OP
                && (peek().text().equals("*") || peek().text().equals("/") || peek().text().equals("%"))) {
            Token op = next();
            left = node(new ExprNode.Arith(op.text(), left, unaryExpr(d)));
        }
        return left;
    }

    private ExprNode unaryExpr(int d) {
        Token t = peek();
        if (t.type() == Type.OP && t.text().equals("-")) {
            next();
            checkDepth(d + 1, t);
            ExprNode operand = unaryExpr(d + 1);
            // 字面量取负在解析期折叠
            if (operand instanceof ExprNode.Lit lit && lit.v() instanceof BigDecimal num) {
                return node(new ExprNode.Lit(num.negate()));
            }
            return node(new ExprNode.Arith("neg", operand, null));
        }
        if (t.type() == Type.OP && t.text().equals("+")) {
            next();
            return unaryExpr(d);
        }
        return primary(d);
    }

    private ExprNode primary(int d) {
        Token t = next();
        switch (t.type()) {
            case NUM:
                try {
                    return node(new ExprNode.Lit(new BigDecimal(t.text())));
                } catch (NumberFormatException e) {
                    throw new ExprException(t.pos(), "非法数字: " + t.text());
                }
            case STR:
                return node(new ExprNode.Lit(t.value()));
            case FIELD:
                return node(new ExprNode.Field(t.value()));
            case KW_TRUE:
                return node(new ExprNode.Lit(Boolean.TRUE));
            case KW_FALSE:
                return node(new ExprNode.Lit(Boolean.FALSE));
            case KW_NULL:
                return node(new ExprNode.Lit(null));
            case IDENT:
                return identOrCall(d, t);
            case LPAREN: {
                checkDepth(d + 1, t);
                ExprNode inner = orExpr(d + 1);
                Token close = next();
                if (close.type() != Type.RPAREN) {
                    throw new ExprException(close.pos(), "期望 ')', 实际 '" + close.text() + "'");
                }
                return inner;
            }
            default:
                throw new ExprException(t.pos(), "期望操作数, 实际 '"
                        + (t.type() == Type.EOF ? "表达式结束" : t.text()) + "'"
                        + (isKeyword(t.type()) ? " (关键字需作字段名时用双引号, 如 \"and\")" : ""));
        }
    }

    private ExprNode identOrCall(int d, Token nameTok) {
        if (peek().type() == Type.LPAREN) {
            next(); // (
            String fn = nameTok.text();
            int pos = fn.toLowerCase().equals("isnull") ? nameTok.pos() : nameTok.pos();
            // 函数名按原文查白名单（大小写不敏感）
            String canonical = canonicalFunctionName(fn, nameTok);
            List<ExprNode> args = new java.util.ArrayList<>();
            if (peek().type() != Type.RPAREN) {
                while (true) {
                    checkDepth(d + 1, nameTok);
                    args.add(orExpr(d + 1));
                    if (peek().type() == Type.COMMA) {
                        next();
                        continue;
                    }
                    break;
                }
            }
            Token close = next();
            if (close.type() != Type.RPAREN) {
                throw new ExprException(close.pos(), "期望 ')', 实际 '" + close.text() + "'");
            }
            Functions.check(canonical, args.size(), pos);
            return node(new ExprNode.Call(canonical, args));
        }
        return node(new ExprNode.Field(nameTok.value()));
    }

    /** 函数名大小写不敏感归一（abs/ABS/Abs → abs），未知则报错 */
    private String canonicalFunctionName(String raw, Token tok) {
        for (String known : new String[]{"abs", "round", "min", "max", "len", "contains", "isNull", "upper", "lower"}) {
            if (known.equalsIgnoreCase(raw)) return known;
        }
        throw new ExprException(tok.pos(), "未知函数 " + raw);
    }

    // ===== 工具 =====

    private void checkDepth(int d, Token at) {
        if (d > MAX_DEPTH) {
            throw new ExprException(at.pos(), "嵌套层级超过限制 (" + d + " > " + MAX_DEPTH + ")");
        }
    }

    private ExprNode node(ExprNode n) {
        if (++nodeCount > MAX_NODES) {
            throw new ExprException(peek().pos(), "表达式节点数超过限制 (>" + MAX_NODES + ")");
        }
        return n;
    }

    private static boolean isCompareOp(String op) {
        return op.equals("=") || op.equals("!=") || op.equals("<>")
                || op.equals("<") || op.equals("<=") || op.equals(">") || op.equals(">=");
    }

    private static String normalizeOp(String op) {
        return op.equals("<>") ? "!=" : op;
    }

    private static boolean isKeyword(Type t) {
        return t == Type.KW_AND || t == Type.KW_OR || t == Type.KW_NOT
                || t == Type.KW_TRUE || t == Type.KW_FALSE || t == Type.KW_NULL;
    }

    private Token peek() {
        return tokens.get(idx);
    }

    private Token next() {
        Token t = tokens.get(idx);
        if (t.type() != Type.EOF) idx++;
        return t;
    }
}
