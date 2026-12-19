package com.customreport.common.contract;

import java.util.List;

/** 表格布局渲染后的平台无关结果。 */
public record ExportResult(
        List<List<String>> excelHead,
        List<List<HeaderCell>> groupRows,
        List<String> leafColumns) {

    /** 一行表头中的单元格；columnSpan 保留 PDF 等输出格式的合并信息。 */
    public record HeaderCell(String label, int columnSpan) {}
}
