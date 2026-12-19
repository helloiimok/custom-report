package com.customreport.sharedcontract;

import com.customreport.common.contract.ExportFormat;
import com.customreport.common.contract.ExportHeaderConfig;
import com.customreport.common.contract.StreamingExportSession;
import com.customreport.common.export.SharedReportExportService;
import com.customreport.common.export.SharedStreamingReportExportService;
import com.customreport.infra.exec.ColumnMeta;
import com.customreport.infra.exec.ExecutionResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.customreport.common.export.ExcelExporter;
import com.customreport.common.export.PdfExporter;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SharedExportArtifactTest {

    private static final List<ColumnMeta> COLUMNS = List.of(
            new ColumnMeta("first", "First", "VARCHAR"),
            new ColumnMeta("second", "Second", "VARCHAR"));

    @Test
    void synchronousXlsxAdapterProducesReadableWorkbookWithColumnOrderAndRows() throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        new SharedReportExportService(new ExcelExporter(), new PdfExporter())
                .export(result(), ExportFormat.XLSX, "report", null, output);

        try (var workbook = WorkbookFactory.create(new ByteArrayInputStream(output.toByteArray()))) {
            var sheet = workbook.getSheetAt(0);
            assertThat(sheet.getRow(0).getCell(0).getStringCellValue()).isEqualTo("First");
            assertThat(sheet.getRow(0).getCell(1).getStringCellValue()).isEqualTo("Second");
            assertThat(sheet.getRow(1).getCell(0).getStringCellValue()).isEqualTo("A1");
            assertThat(sheet.getRow(1).getCell(1).getStringCellValue()).isEqualTo("B1");
            assertThat(sheet.getRow(2).getCell(0).getStringCellValue()).isEqualTo("A2");
        }
    }

    @Test
    void synchronousXlsxAdapterPreservesCustomHeaderColumnOrderAndStyles() throws Exception {
        ExportHeaderConfig header = orderedHeader();
        ExecutionResult result = result();
        result.setStyleDefs(List.of(new ObjectMapper().readTree("{\"color\":\"#ff0000\",\"bold\":true}")));
        result.setCellStyles(java.util.Map.of("second", List.of(new int[]{0, 0})));
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        new SharedReportExportService(new ExcelExporter(), new PdfExporter())
                .export(result, ExportFormat.XLSX, "report", header, output);

        try (var workbook = WorkbookFactory.create(new ByteArrayInputStream(output.toByteArray()))) {
            var sheet = workbook.getSheetAt(0);
            assertThat(sheet.getRow(0).getCell(0).getStringCellValue()).isEqualTo("Second renamed");
            assertThat(sheet.getRow(0).getCell(1).getStringCellValue()).isEqualTo("First renamed");
            assertThat(sheet.getRow(1).getCell(0).getStringCellValue()).isEqualTo("B1");
            var font = (org.apache.poi.xssf.usermodel.XSSFFont) workbook.getFontAt(
                    sheet.getRow(1).getCell(0).getCellStyle().getFontIndexAsInt());
            assertThat(font.getBold()).isTrue();
        }
    }

    @Test
    void streamingXlsxAdapterPreservesJdbcTimestampAndBinaryValues() throws Exception {
        List<ColumnMeta> columns = List.of(
                new ColumnMeta("timestamp", "Timestamp", "timestamp"),
                new ColumnMeta("binary", "Binary", "bytea"));
        java.sql.Timestamp timestamp = java.sql.Timestamp.valueOf("2026-09-02 08:30:00");
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        StreamingExportSession session = new SharedStreamingReportExportService()
                .open(ExportFormat.XLSX, output, "report", null);
        session.start(columns);
        session.writeBatch(List.of(List.of(timestamp, new byte[]{0x01, 0x02, 0x03})));
        session.finish();

        try (var workbook = WorkbookFactory.create(new ByteArrayInputStream(output.toByteArray()))) {
            var row = workbook.getSheetAt(0).getRow(1);
            assertThat(row.getCell(0).getDateCellValue().getTime()).isEqualTo(timestamp.getTime());
            assertThat(row.getCell(1).getStringCellValue()).isEqualTo("AQID");
        }
    }

    @Test
    void migratedPdfExporterMatchesOriginalPdfContentForSameResult() throws Exception {
        byte[] originalBytes = originalPdfBytes();
        ByteArrayOutputStream migratedOutput = new ByteArrayOutputStream();
        new SharedReportExportService(new ExcelExporter(), new PdfExporter())
                .export(result(), ExportFormat.PDF, "report", null, migratedOutput);

        com.lowagie.text.pdf.PdfReader original = new com.lowagie.text.pdf.PdfReader(originalBytes);
        com.lowagie.text.pdf.PdfReader migrated =
                new com.lowagie.text.pdf.PdfReader(migratedOutput.toByteArray());
        try {
            byte[] migratedContent = migrated.getPageContent(1);
            byte[] originalContent = original.getPageContent(1);
            assertThat(migrated.getNumberOfPages()).isEqualTo(original.getNumberOfPages());
            assertThat(migratedContent).containsExactly(originalContent);
            String operators = new String(migratedContent, StandardCharsets.ISO_8859_1);
            assertThat(operators).contains("BT", "ET", "Tj");
        } finally {
            original.close();
            migrated.close();
        }
    }

    private static byte[] originalPdfBytes() {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        new PdfExporter().writeToStream(result(), "report", output);
        return output.toByteArray();
    }

    @Test
    void synchronousPdfAdapterProducesReadablePageAndContent() throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        new SharedReportExportService(new ExcelExporter(), new PdfExporter())
                .export(result(), ExportFormat.PDF, "report", null, output);

        com.lowagie.text.pdf.PdfReader reader =
                new com.lowagie.text.pdf.PdfReader(output.toByteArray());
        try {
            assertThat(reader.getNumberOfPages()).isEqualTo(1);
            String content = new String(reader.getPageContent(1), StandardCharsets.ISO_8859_1);
            assertThat(content).contains(pdfText("First"), pdfText("Second"), pdfText("A1"), pdfText("B2"));
        } finally {
            reader.close();
        }
    }

    @Test
    void streamingAdaptersProduceReadableArtifactsAfterMultipleBatchesAndRepeatedFinish() throws Exception {
        for (ExportFormat format : ExportFormat.values()) {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            StreamingExportSession session = new SharedStreamingReportExportService()
                    .open(format, output, "report", new ExportHeaderConfig());
            session.start(COLUMNS);
            session.writeBatch(List.of(List.of("A1", "B1")));
            session.writeBatch(List.of(List.of("A2", "B2")));
            session.finish();
            session.finish();
            session.close();

            assertArtifact(format, output.toByteArray());
        }
    }

    private static void assertArtifact(ExportFormat format, byte[] bytes) throws Exception {
        assertThat(bytes).isNotEmpty();
        if (format == ExportFormat.XLSX) {
            try (var workbook = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
                var sheet = workbook.getSheetAt(0);
                assertThat(sheet.getRow(0).getCell(0).getStringCellValue()).isEqualTo("First");
                assertThat(sheet.getRow(1).getCell(0).getStringCellValue()).isEqualTo("A1");
                assertThat(sheet.getRow(2).getCell(1).getStringCellValue()).isEqualTo("B2");
            }
        } else {
            com.lowagie.text.pdf.PdfReader reader = new com.lowagie.text.pdf.PdfReader(bytes);
            try {
                assertThat(reader.getNumberOfPages()).isEqualTo(1);
                assertThat(reader.getPageContent(1)).isNotEmpty();
            } finally {
                reader.close();
            }
        }
    }

    private static String pdfText(String text) {
        return "(" + text.chars().mapToObj(c -> Character.toString((char) 0) + (char) c)
                .collect(java.util.stream.Collectors.joining()) + ")";
    }

    private static ExportHeaderConfig orderedHeader() {
        ExportHeaderConfig config = new ExportHeaderConfig();
        ExportHeaderConfig.HeaderNode second = new ExportHeaderConfig.HeaderNode();
        second.setColumnName("second");
        second.setLabel("Second renamed");
        ExportHeaderConfig.HeaderNode first = new ExportHeaderConfig.HeaderNode();
        first.setColumnName("first");
        first.setLabel("First renamed");
        config.setNodes(List.of(second, first));
        return config;
    }

    private static ExecutionResult result() {
        return new ExecutionResult(COLUMNS,
                List.of(List.of("A1", "B1"), List.of("A2", "B2")), 2, 0L, "SELECT 1");
    }
}
