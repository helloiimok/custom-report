/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.common;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 运行时上下文 (ThreadLocal 实现)
 * 存放当前请求的用户信息、报表参数、自定义变量
 * 主要给动态字典 SQL 模板用: 模板里的 ${user.regionCode} 会被本类的值替换
 */
public class RuntimeContext {

    private static final ThreadLocal<Map<String, Object>> CONTEXT = new ThreadLocal<>();

    private static final Pattern VAR_PATTERN = Pattern.compile("\\$\\{([^}]+)\\}");

    /** 初始化空上下文 (请求开始时调用) */
    public static void init() {
        CONTEXT.set(new HashMap<>());
    }

    /** 清理上下文 (请求结束时调用, 避免线程复用导致内存泄漏) */
    public static void clear() {
        CONTEXT.remove();
    }

    public static void set(String key, Object value) {
        Map<String, Object> ctx = CONTEXT.get();
        if (ctx == null) {
            ctx = new HashMap<>();
            CONTEXT.set(ctx);
        }
        ctx.put(key, value);
    }

    public static Object get(String key) {
        Map<String, Object> ctx = CONTEXT.get();
        return ctx == null ? null : ctx.get(key);
    }

    public static String getString(String key) {
        Object v = get(key);
        return v == null ? null : v.toString();
    }

    /**
     * 把模板里的 ${user.xxx} / ${param.xxx} / ${xxx} 替换为实际值
     * 不存在的变量保留原样, 避免影响 SQL 语法
     */
    public static String render(String template) {
        if (template == null || !template.contains("${")) return template;
        Matcher m = VAR_PATTERN.matcher(template);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String key = m.group(1).trim();
            Object value = get(key);
            String replacement = Matcher.quoteReplacement(value == null ? m.group(0) : value.toString());
            m.appendReplacement(sb, replacement);
        }
        m.appendTail(sb);
        return sb.toString();
    }

    /** 批量塞值 */
    public static void putAll(Map<String, Object> values) {
        if (values == null) return;
        Map<String, Object> ctx = CONTEXT.get();
        if (ctx == null) {
            ctx = new HashMap<>();
            CONTEXT.set(ctx);
        }
        ctx.putAll(values);
    }
}