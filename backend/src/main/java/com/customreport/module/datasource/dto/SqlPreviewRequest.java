package com.customreport.module.datasource.dto;

import lombok.Data;

import java.util.Map;

@Data
public class SqlPreviewRequest {
    private String sql;
    private Map<String, Object> params;
    /** 试运行返回的最大行数, 默认 100, 上限 1000 */
    private Integer maxRows;
}
