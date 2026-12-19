/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.report.dto;

import lombok.Data;
import java.util.List;
import java.util.Map;
@Data
public class ExecuteRequest {
    private Map<String, Object> params;
    private Integer maxRows;
    private Integer timeoutSec;
    /** 运行时数据源 ID，为空则使用报表设计时指定的数据源 */
    private Long datasourceId;
    /** 游标式分页偏移量（从第 offset 行开始返回），为 null 或 0 时从第一行开始 */
    private Integer offset;
    /**
     * 用户自定义筛选条件列表（结果集二次过滤）。
     * 为 null 或空列表时表示不使用此功能，等同于不传入——保持旧调用方行为零变化。
     * 非空时服务端会先按原始 SQL 执行一次拿结果列元数据，再做列白名单校验 + WHERE 追加 + 重执行。
     */
    private List<FilterCondition> filters;
    /** 多条件连接逻辑：AND 或 OR，默认 AND；为 null 时按 AND 处理 */
    private String filterLogic;
}
