/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.infra.expr;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * AST ↔ condition_json 序列化。保存时解析、存储 AST，求值期直接执行不再解析文本（设计决策4）。
 */
public final class ExprJson {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ExprJson() {}

    public static String write(ExprNode node) {
        try {
            return MAPPER.writeValueAsString(node);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("AST 序列化失败: " + e.getOriginalMessage(), e);
        }
    }

    /** 反序列化失败 -> ExprException(position=-1)，由上层转 400 校验错误 */
    public static ExprNode read(String json) {
        try {
            return MAPPER.readValue(json, ExprNode.class);
        } catch (JsonProcessingException e) {
            throw new ExprException(-1, "条件 AST JSON 非法: " + e.getOriginalMessage());
        }
    }
}
