package com.customreport.common.contract;

/** 报表定义中的子报表引用。 */
public record CompositeSubReportRef(
        Long id,
        Long subReportId,
        String subReportName,
        String subReportCode,
        Integer sortOrder) {
}
