/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.infra.expr;

import java.util.ArrayList;
import java.util.List;

/**
 * 词法分析：文本 -> Token 流，携带字符偏移量用于错误定位。
 * <p>
 * 约定：单引号 = 字符串字面量（'' 转义单引号）；双引号 = 引号字段引用（支持空格/关键字做字段名）。
 * 裸标识符按 Unicode 字母定义，原生支持中文字段名。
 */
final class ExprLexer {

    enum Type {
        NUM, STR, FIELD, IDENT,
        KW_AND, KW_OR, KW_NOT, KW_TRUE, KW_FALSE, KW_NULL,
        OP, LPAREN, RPAREN, COMMA, EOF
    }

    record Token(Type type, String text, String value, int pos) {}

    private final String src;
    private int pos;

    ExprLexer(String src) {
        this.src = src;
    }

    List<Token> tokenize() {
        List<Token> tokens = new ArrayList<>();
        while (true) {
            Token t = next();
            tokens.add(t);
            if (t.type() == Type.EOF) return tokens;
        }
    }

    private Token next() {
        skipWhitespace();
        if (pos >= src.length()) return new Token(Type.EOF, "", "", pos);

        int start = pos;
        char c = src.charAt(pos);

        if (Character.isDigit(c)) return number(start);
        if (c == '\'') return string(start);
        if (c == '"') return quotedField(start);
        if (Character.isLetter(c) || c == '_') return identOrKeyword(start);

        // 双字符运算符优先
        if (pos + 1 < src.length()) {
            String two = src.substring(pos, pos + 2);
            switch (two) {
                case "!=":
                case "<>": pos += 2; return new Token(Type.OP, two, two, start);
                case "<=":
                case ">=": pos += 2; return new Token(Type.OP, two, two, start);
                default: break;
            }
        }
        switch (c) {
            case '=': case '<': case '>':
            case '+': case '-': case '*': case '/': case '%':
                pos++;
                return new Token(Type.OP, String.valueOf(c), String.valueOf(c), start);
            case '(': pos++; return new Token(Type.LPAREN, "(", "(", start);
            case ')': pos++; return new Token(Type.RPAREN, ")", ")", start);
            case ',': pos++; return new Token(Type.COMMA, ",", ",", start);
            default:
                throw new ExprException(start, "非法字符 '" + c + "'");
        }
    }

    private Token number(int start) {
        while (pos < src.length() && Character.isDigit(src.charAt(pos))) pos++;
        if (pos < src.length() && src.charAt(pos) == '.'
                && pos + 1 < src.length() && Character.isDigit(src.charAt(pos + 1))) {
            pos++;
            while (pos < src.length() && Character.isDigit(src.charAt(pos))) pos++;
        }
        if (pos < src.length() && (src.charAt(pos) == '.'
                || Character.isLetter(src.charAt(pos)) || src.charAt(pos) == '_')) {
            throw new ExprException(pos, "非法数字: " + src.substring(start, Math.min(pos + 1, src.length())));
        }
        return new Token(Type.NUM, src.substring(start, pos), src.substring(start, pos), start);
    }

    private Token string(int start) {
        pos++; // 跳过起始 '
        StringBuilder sb = new StringBuilder();
        while (true) {
            if (pos >= src.length()) throw new ExprException(start, "字符串未闭合 (缺少单引号)");
            char c = src.charAt(pos);
            if (c == '\'') {
                if (pos + 1 < src.length() && src.charAt(pos + 1) == '\'') {
                    sb.append('\''); // '' 转义
                    pos += 2;
                    continue;
                }
                pos++; // 闭合
                return new Token(Type.STR, src.substring(start, pos), sb.toString(), start);
            }
            sb.append(c);
            pos++;
        }
    }

    private Token quotedField(int start) {
        pos++; // 跳过起始 "
        StringBuilder sb = new StringBuilder();
        while (true) {
            if (pos >= src.length()) throw new ExprException(start, "字段引用未闭合 (缺少双引号)");
            char c = src.charAt(pos);
            if (c == '"') {
                if (pos + 1 < src.length() && src.charAt(pos + 1) == '"') {
                    sb.append('"');
                    pos += 2;
                    continue;
                }
                pos++;
                if (sb.isEmpty()) throw new ExprException(start, "字段引用不能为空");
                return new Token(Type.FIELD, src.substring(start, pos), sb.toString(), start);
            }
            sb.append(c);
            pos++;
        }
    }

    private Token identOrKeyword(int start) {
        while (pos < src.length()) {
            char c = src.charAt(pos);
            if (Character.isLetter(c) || Character.isDigit(c) || c == '_') pos++;
            else break;
        }
        String word = src.substring(start, pos);
        Type kw = switch (word.toUpperCase()) {
            case "AND" -> Type.KW_AND;
            case "OR" -> Type.KW_OR;
            case "NOT" -> Type.KW_NOT;
            case "TRUE" -> Type.KW_TRUE;
            case "FALSE" -> Type.KW_FALSE;
            case "NULL" -> Type.KW_NULL;
            default -> null;
        };
        if (kw != null) return new Token(kw, word, word, start);
        return new Token(Type.IDENT, word, word, start);
    }

    private void skipWhitespace() {
        while (pos < src.length() && Character.isWhitespace(src.charAt(pos))) pos++;
    }
}
