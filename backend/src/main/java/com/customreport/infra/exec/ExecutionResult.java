/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.infra.exec;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.util.List;
import java.util.Map;
import com.fasterxml.jackson.databind.JsonNode;
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ExecutionResult {
    private List<ColumnMeta> columns;
    private List<List<Object>> rows;
    private int total;
    private long durationMs;
    private String sql;

    /** 条件样式: 样式定义列表(去重); 无规则时为 null, 序列化时省略(NON_NULL), 对既有消费方零感知 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private List<JsonNode> styleDefs;
    /** 条件样式: 稀疏列式命中索引 {列key → [[行下标, styleDefIdx], ...]}; 无规则时为 null 省略 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Map<String, List<int[]>> cellStyles;

    /** 保持既有 5 参构造 (SqlExecutor 等调用方不变) */
    public ExecutionResult(List<ColumnMeta> columns, List<List<Object>> rows,
                           int total, long durationMs, String sql) {
        this.columns = columns;
        this.rows = rows;
        this.total = total;
        this.durationMs = durationMs;
        this.sql = sql;
    }
}
