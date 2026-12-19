/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.infra.expr;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;

/**
 * 条件表达式统一 AST（统一中间表示）。
 * <p>
 * 存储契约（写入 report_column_style.condition_json）：
 * 每个节点带 "n" 判别字段——lit/field/arith/cmp/logic/not/call。
 * 阈值分档 UI 与手写表达式共用此表示（设计决策 3：分档是语法糖）。
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY, property = "n")
@JsonSubTypes({
        @JsonSubTypes.Type(value = ExprNode.Lit.class, name = "lit"),
        @JsonSubTypes.Type(value = ExprNode.Field.class, name = "field"),
        @JsonSubTypes.Type(value = ExprNode.Arith.class, name = "arith"),
        @JsonSubTypes.Type(value = ExprNode.Cmp.class, name = "cmp"),
        @JsonSubTypes.Type(value = ExprNode.Logic.class, name = "logic"),
        @JsonSubTypes.Type(value = ExprNode.Not.class, name = "not"),
        @JsonSubTypes.Type(value = ExprNode.Call.class, name = "call")
})
public interface ExprNode {

    /** 字面量：BigDecimal / String / Boolean / null（数值钉死 BigDecimal，保证 AST 往返幂等） */
    record Lit(@JsonDeserialize(using = LitValueDeserializer.class) Object v) implements ExprNode {}

    /** JSON 数值 token 统一还原为 BigDecimal，避免 Integer/Double 漂移破坏 equals 往返 */
    final class LitValueDeserializer extends JsonDeserializer<Object> {
        @Override
        public Object deserialize(JsonParser p, DeserializationContext ctx) throws IOException {
            JsonToken t = p.currentToken();
            if (t == JsonToken.VALUE_NUMBER_INT || t == JsonToken.VALUE_NUMBER_FLOAT) {
                return p.getDecimalValue();
            }
            if (t == JsonToken.VALUE_STRING) return p.getText();
            if (t == JsonToken.VALUE_TRUE) return Boolean.TRUE;
            if (t == JsonToken.VALUE_FALSE) return Boolean.FALSE;
            return null; // VALUE_NULL / 缺省
        }
    }

    /** 字段引用：行数据 key（与结果列 key 一致，可为中文） */
    record Field(String f) implements ExprNode {}

    /** 算术：+ - * / % 以及一元 neg */
    record Arith(String op, ExprNode l, ExprNode r) implements ExprNode {}

    /** 比较：= != < <= > >= */
    record Cmp(String op, ExprNode l, ExprNode r) implements ExprNode {}

    /** 逻辑：and / or（短路语义在求值器） */
    record Logic(String op, ExprNode l, ExprNode r) implements ExprNode {}

    /** 逻辑非 */
    record Not(ExprNode e) implements ExprNode {}

    /** 白名单函数调用 */
    record Call(String f, List<ExprNode> args) implements ExprNode {}
}
