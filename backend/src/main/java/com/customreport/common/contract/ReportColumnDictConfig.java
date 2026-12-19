package com.customreport.common.contract;

/** 报表列转换配置的稳定 API DTO。 */
public record ReportColumnDictConfig(
        Long id,
        Long reportId,
        String columnName,
        String dictCode,
        String dateFormat,
        Integer sortOrder) {
}
