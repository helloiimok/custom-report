package com.customreport.common.contract;

import com.customreport.infra.exec.ColumnMeta;

import java.util.List;

/** 将结果列与共享表头配置转换为可供导出器消费的表格布局。 */
public interface ReportRenderService {

    ExportResult renderTable(List<ColumnMeta> columns, ExportHeaderConfig header);
}
