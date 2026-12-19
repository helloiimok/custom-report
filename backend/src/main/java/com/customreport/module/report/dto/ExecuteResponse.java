/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.report.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.customreport.infra.exec.ColumnMeta;
import com.customreport.infra.exec.ExecutionResult;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.Data;
import java.util.List;
import java.util.Map;
@Data
public class ExecuteResponse {
    private List<ColumnMeta> columns;
    private List<List<Object>> rows;
    private int total;
    private long durationMs;
    private String sql;
    private Map<String, Object> reportInfo;
    /** 游标式分页：返回行数等于 maxRows 时为 true，表示可能还有更多数据 */
    private boolean hasMore;

    /** 条件样式: 样式定义(去重); 无规则时 null 省略 (spec: 无规则响应逐字段兼容) */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private List<JsonNode> styleDefs;
    /** 条件样式: 稀疏列式命中索引 {列key → [[行下标, defIdx], ...]} */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Map<String, List<int[]>> cellStyles;

    public static ExecuteResponse from(ExecutionResult r, Map<String, Object> reportInfo) {
        return from(r, reportInfo, false);
    }
    public static ExecuteResponse from(ExecutionResult r, Map<String, Object> reportInfo, boolean hasMore) {
        ExecuteResponse e = new ExecuteResponse();
        e.columns = r.getColumns();
        e.rows = r.getRows();
        e.total = r.getTotal();
        e.durationMs = r.getDurationMs();
        e.sql = r.getSql();
        e.reportInfo = reportInfo;
        e.hasMore = hasMore;
        e.styleDefs = r.getStyleDefs();
        e.cellStyles = r.getCellStyles();
        return e;
    }
}
