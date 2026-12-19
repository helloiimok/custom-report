package com.customreport.common.export;

import com.customreport.common.contract.ExportFormat;
import com.customreport.common.contract.ExportHeaderConfig;
import com.customreport.common.contract.ReportExportService;
import com.customreport.infra.exec.ExecutionResult;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/** 将共享同步导出实现适配到渠道无关的导出契约。 */
@Component
public class SharedReportExportService implements ReportExportService {

    private final ExcelExporter excelExporter;
    private final PdfExporter pdfExporter;

    public SharedReportExportService(ExcelExporter excelExporter, PdfExporter pdfExporter) {
        this.excelExporter = excelExporter;
        this.pdfExporter = pdfExporter;
    }

    @Override
    public void export(ExecutionResult result, ExportFormat format, String title,
                       ExportHeaderConfig header, OutputStream output) throws IOException {
        if (format == ExportFormat.PDF) {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            pdfExporter.writeToStream(result, title, buffer, header);
            buffer.writeTo(output);
        } else {
            excelExporter.writeToStream(result, title, output, header);
        }
    }
}
