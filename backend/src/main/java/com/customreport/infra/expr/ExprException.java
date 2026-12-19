/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.infra.expr;

/**
 * 表达式解析/校验异常，携带出错位置（字符偏移量）。
 * 求值期不抛此异常——配置错误只影响该规则命中，永不断执行（设计目标）。
 */
public class ExprException extends RuntimeException {

    /** 出错处字符偏移；-1 表示非文本来源（如 AST JSON 反序列化失败） */
    private final int position;

    public ExprException(int position, String reason) {
        super(reason + " (位置 " + position + ")");
        this.position = position;
    }

    public int getPosition() {
        return position;
    }
}
