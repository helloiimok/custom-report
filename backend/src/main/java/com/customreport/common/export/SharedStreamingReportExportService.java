package com.customreport.common.export;

import com.customreport.common.contract.ExportFormat;
import com.customreport.common.contract.ExportHeaderConfig;
import com.customreport.common.contract.ReportStyleService;
import com.customreport.common.contract.StreamingExportSession;
import com.customreport.common.contract.StreamingReportExportService;
import com.customreport.infra.exec.ColumnMeta;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.OutputStream;
import java.util.List;

/** 按格式创建共享 Excel/PDF 流式导出会话。 */
@Component
public class SharedStreamingReportExportService implements StreamingReportExportService {

    @Override
    public StreamingExportSession open(ExportFormat format, OutputStream output, String title,
                                       ExportHeaderConfig header) throws IOException {
        return format == ExportFormat.PDF
                ? new PdfSession(new StreamingPdfExporter(output, title, header))
                : new ExcelSession(new StreamingExcelExporter(output, title, header));
    }

    private static final class ExcelSession implements StreamingExportSession {
        private final StreamingExcelExporter exporter;
        private boolean finished;

        private ExcelSession(StreamingExcelExporter exporter) {
            this.exporter = exporter;
        }

        @Override
        public void start(List<ColumnMeta> columns) throws IOException {
            try {
                exporter.start(columns);
            } catch (RuntimeException e) {
                throw new IOException("无法初始化 Excel 流式导出", e);
            }
        }

        @Override
        public void setStyleMeta(ReportStyleService.StyleMeta styleMeta) {
            exporter.setStyleMeta(styleMeta == null ? null : styleMeta.styleDefs(),
                    styleMeta == null ? null : styleMeta.cells());
        }

        @Override
        public void writeBatch(List<List<Object>> batch) {
            exporter.writeBatch(batch);
        }

        @Override
        public void finish() {
            if (!finished) {
                exporter.finish();
                finished = true;
            }
        }

        @Override
        public void close() {
            finish();
        }
    }

    private static final class PdfSession implements StreamingExportSession {
        private final StreamingPdfExporter exporter;
        private boolean finished;

        private PdfSession(StreamingPdfExporter exporter) {
            this.exporter = exporter;
        }

        @Override
        public void start(List<ColumnMeta> columns) throws IOException {
            try {
                exporter.start(columns);
            } catch (Exception e) {
                throw new IOException("无法初始化 PDF 流式导出", e);
            }
        }

        @Override
        public void setStyleMeta(ReportStyleService.StyleMeta styleMeta) {
            exporter.setStyleMeta(styleMeta == null ? null : styleMeta.styleDefs(),
                    styleMeta == null ? null : styleMeta.cells());
        }

        @Override
        public void writeBatch(List<List<Object>> batch) {
            exporter.writeBatch(batch);
        }

        @Override
        public void finish() {
            if (!finished) {
                exporter.finish();
                finished = true;
            }
        }

        @Override
        public void close() {
            finish();
        }
    }
}
