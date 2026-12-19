package com.customreport.common.export;

import com.customreport.common.contract.ExportHeaderConfig;
import com.customreport.common.contract.ExportResult;
import com.customreport.common.contract.ReportRenderService;
import com.customreport.infra.exec.ColumnMeta;
import org.springframework.stereotype.Component;

import java.util.List;

/** 将共享列元数据和表头配置转换为多格式导出布局。 */
@Component
public class SharedTableRenderService implements ReportRenderService {

    @Override
    public ExportResult renderTable(List<ColumnMeta> columns, ExportHeaderConfig header) {
        List<HeaderTableBuilder.ColumnLike> inputs = new java.util.ArrayList<>(columns.size());
        for (ColumnMeta column : columns) {
            inputs.add(new HeaderTableBuilder.ColumnLike() {
                @Override
                public String getKey() {
                    return column.getKey();
                }

                @Override
                public String getLabel() {
                    return column.getLabel();
                }
            });
        }
        HeaderTableBuilder.Built built = HeaderTableBuilder.build(inputs, header);
        List<List<ExportResult.HeaderCell>> groupRows = built.groupRows.stream()
                .map(row -> row.cells.stream()
                        .map(cell -> new ExportResult.HeaderCell(cell.label, cell.colspan))
                        .toList())
                .toList();
        return new ExportResult(built.excelHead, groupRows, built.leafColumns);
    }
}
