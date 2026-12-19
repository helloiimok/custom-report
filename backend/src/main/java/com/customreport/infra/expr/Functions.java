/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.infra.expr;

import java.util.Map;

/**
 * 表达式函数白名单（安全边界）：解析期校验函数名与参数个数，
 * 未知函数直接报"未知函数"，永远到不了求值期。
 */
public final class Functions {

    /** name -> {minArgs, maxArgs} */
    private static final Map<String, int[]> REGISTRY = Map.ofEntries(
            Map.entry("abs", new int[]{1, 1}),
            Map.entry("round", new int[]{1, 2}),
            Map.entry("min", new int[]{2, 8}),
            Map.entry("max", new int[]{2, 8}),
            Map.entry("len", new int[]{1, 1}),
            Map.entry("contains", new int[]{2, 2}),
            Map.entry("isNull", new int[]{1, 1}),
            Map.entry("upper", new int[]{1, 1}),
            Map.entry("lower", new int[]{1, 1})
    );

    private Functions() {}

    public static boolean exists(String name) {
        return name != null && REGISTRY.containsKey(name);
    }

    /** 解析期校验：未知函数或参数个数越界 -> ExprException */
    public static void check(String name, int argCount, int position) {
        int[] arity = REGISTRY.get(name);
        if (arity == null) {
            throw new ExprException(position, "未知函数 " + name + "，可用: " + REGISTRY.keySet());
        }
        if (argCount < arity[0] || argCount > arity[1]) {
            throw new ExprException(position, "函数 " + name + " 需要 "
                    + arity[0] + (arity[1] != arity[0] ? "~" + arity[1] : "")
                    + " 个参数, 实际 " + argCount + " 个");
        }
    }
}
