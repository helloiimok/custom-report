/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.unit;

import com.customreport.infra.exec.ColumnMeta;
import com.customreport.common.export.StreamingExcelExporter;
import com.customreport.common.export.StreamingPdfExporter;
import com.customreport.common.contract.ExportHeaderConfig;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 任务 5.3 验证：异步(流式)导出着色
 * 核心断言：
 * 1) 跨批行号偏移正确 —— batch0 无样式, batch1 局部行1的着色必须落在全局行(head+0+1+1)而非批内行
 * 2) PDF 流式按批内局部行号着色, 与同步导出颜色算子一致
 */
class StreamingExporterStyleTest {

    private static final ObjectMapper M = new ObjectMapper();

    private static List<ColumnMeta> cols() {
        return List.of(new ColumnMeta("性别", "性别", "VARCHAR2"),
                new ColumnMeta("收入", "收入", "NUMBER"));
    }

    private static List<JsonNode> defs() {
        return List.of(M.createObjectNode().put("color", "#ff0000").put("background", "#00ff00").put("bold", true));
    }

    /** batch1 局部行1(男) → def0 */
    private static Map<String, List<int[]>> cells() {
        return Map.of("性别", List.of(new int[]{1, 0}));
    }

    @Test
    @DisplayName("流式 Excel: 跨批偏移正确 + 颜色/底色/加粗回读一致")
    void streamingExcelAppliesStylesAcrossBatches() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        StreamingExcelExporter x = new StreamingExcelExporter(out, "Data");
        x.start(cols());

        // batch0: 无样式 (模拟无规则批或前序批)
        x.writeBatch(List.of(
                List.of((Object) "男", (Object) 1),
                List.of((Object) "男", (Object) 2)));

        // batch1: 局部行1(第4个全局数据行) 着色
        x.setStyleMeta(defs(), cells());
        x.writeBatch(List.of(
                List.of((Object) "女", (Object) 3),
                List.of((Object) "男", (Object) 4)));
        x.finish();

        try (Workbook wb = org.apache.poi.ss.usermodel.WorkbookFactory.create(
                new ByteArrayInputStream(out.toByteArray()))) {
            // 表头1行: 数据全局行 i → sheet 行 i+1
            // 批1局部行1 = 全局行3 → sheet 行4
            Row gr3 = wb.getSheetAt(0).getRow(4);
            Cell styled = gr3.getCell(0);
            XSSFFont f = (XSSFFont) wb.getFontAt(styled.getCellStyle().getFontIndexAsInt());
            byte[] rgb = f.getXSSFColor().getRGB();
            assertThat(rgb).as("全局行3(批1局部行1)应为红字").containsExactly((byte) 0xff, (byte) 0x00, (byte) 0x00);
            assertThat(f.getBold()).isTrue();
            XSSFCellStyle cs = (XSSFCellStyle) styled.getCellStyle();
            byte[] bg = cs.getFillForegroundXSSFColor().getRGB();
            assertThat(bg).containsExactly((byte) 0x00, (byte) 0xff, (byte) 0x00);

            // 批0的行(全局行0,1,2)与批1未命中行(全局行2? 批1局部行0=全局行2)必须默认
            Cell batch0row0 = wb.getSheetAt(0).getRow(1).getCell(0);
            assertThat(batch0row0.getCellStyle().getIndex()).as("批0行0应为默认样式").isZero();
            Cell batch1local0 = wb.getSheetAt(0).getRow(3).getCell(0); // 全局行2 = 批1局部行0(女,未命中)
            assertThat(batch1local0.getCellStyle().getIndex()).as("批1局部行0未命中应默认").isZero();
        }
    }

    @Test
    @DisplayName("流式 Excel: JDBC 二进制值转为可读 Base64 文本")
    void streamingExcelWritesBinaryValuesAsBase64Text() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ExportHeaderConfig config = new ExportHeaderConfig();
        ExportHeaderConfig.HeaderNode header = new ExportHeaderConfig.HeaderNode();
        header.setColumnName("BIN");
        header.setLabel("二进制内容");
        config.setNodes(List.of(header));
        StreamingExcelExporter xWithHeader = new StreamingExcelExporter(out, "Data", config);
        xWithHeader.start(List.of(new ColumnMeta("BIN", "BIN", "BYTEA")));
        xWithHeader.writeBatch(List.of(List.of((Object) new byte[]{0x01, 0x02, 0x03})));
        xWithHeader.finish();

        try (Workbook wb = org.apache.poi.ss.usermodel.WorkbookFactory.create(
                new ByteArrayInputStream(out.toByteArray()))) {
            assertThat(wb.getSheetAt(0).getRow(1).getCell(0).getStringCellValue())
                .isEqualTo("AQID");
        }
    }

    @Test
    @DisplayName("流式 Excel: 真实 JDBC 混合列类型可配合自定义表头导出")
    void streamingExcelWritesMixedJdbcValuesWithCustomHeaders() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ExportHeaderConfig config = new ExportHeaderConfig();
        List<ExportHeaderConfig.HeaderNode> headers = new java.util.ArrayList<>();
        for (String column : List.of("ID", "NAME", "AMOUNT", "TS", "NOTE", "BIN")) {
            ExportHeaderConfig.HeaderNode node = new ExportHeaderConfig.HeaderNode();
            node.setColumnName(column);
            node.setLabel(column);
            headers.add(node);
        }
        config.setNodes(headers);
        StreamingExcelExporter x = new StreamingExcelExporter(out, "Data", config);
        x.start(List.of(
                new ColumnMeta("ID", "ID", "int8"),
                new ColumnMeta("NAME", "NAME", "varchar"),
                new ColumnMeta("AMOUNT", "AMOUNT", "numeric"),
                new ColumnMeta("TS", "TS", "timestamp"),
                new ColumnMeta("NOTE", "NOTE", "varchar"),
                new ColumnMeta("BIN", "BIN", "bytea")));
        java.sql.Timestamp timestamp = java.sql.Timestamp.valueOf("2026-09-02 08:30:00");
        x.writeBatch(List.of(List.of(1L, "名称", new java.math.BigDecimal("11.500"),
                timestamp, "备注", new byte[]{0x01, 0x02, 0x03})));
        x.finish();

        try (Workbook wb = org.apache.poi.ss.usermodel.WorkbookFactory.create(
                new ByteArrayInputStream(out.toByteArray()))) {
            Row headerRow = wb.getSheetAt(0).getRow(0);
            assertThat(headerRow.getCell(0).getStringCellValue()).isEqualTo("ID");
            Row dataRow = wb.getSheetAt(0).getRow(1);
            assertThat(dataRow.getCell(0).getNumericCellValue()).isEqualTo(1D);
            assertThat(dataRow.getCell(2).getNumericCellValue()).isEqualTo(11.5D);
            assertThat(dataRow.getCell(3).getDateCellValue().getTime()).isEqualTo(timestamp.getTime());
            assertThat(dataRow.getCell(5).getStringCellValue()).isEqualTo("AQID");
        }
    }

    @Test
    @DisplayName("流式 Excel: 无自定义表头时 JDBC 时间戳可导出")
    void streamingExcelWritesJdbcTimestampWithoutCustomHeader() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        StreamingExcelExporter x = new StreamingExcelExporter(out, "Data");
        x.start(List.of(new ColumnMeta("TS", "TS", "timestamp")));
        java.sql.Timestamp timestamp = java.sql.Timestamp.valueOf("2026-09-02 08:30:00");
        x.writeBatch(List.of(List.of((Object) timestamp)));
        x.finish();

        try (Workbook wb = org.apache.poi.ss.usermodel.WorkbookFactory.create(
                new ByteArrayInputStream(out.toByteArray()))) {
            assertThat(wb.getSheetAt(0).getRow(1).getCell(0).getDateCellValue().getTime())
                .isEqualTo(timestamp.getTime());
        }
    }

    @Test
    @DisplayName("流式 Excel: JDBC 时间戳可配合自定义表头导出")
    void streamingExcelWritesJdbcTimestampWithCustomHeader() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ExportHeaderConfig config = new ExportHeaderConfig();
        ExportHeaderConfig.HeaderNode header = new ExportHeaderConfig.HeaderNode();
        header.setColumnName("TS");
        header.setLabel("时间");
        config.setNodes(List.of(header));
        StreamingExcelExporter x = new StreamingExcelExporter(out, "Data", config);
        x.start(List.of(new ColumnMeta("TS", "时间", "timestamp")));
        x.writeBatch(List.of(List.of((Object) java.sql.Timestamp.valueOf("2026-09-02 08:30:00"))));
        x.finish();

        try (Workbook wb = org.apache.poi.ss.usermodel.WorkbookFactory.create(
                new ByteArrayInputStream(out.toByteArray()))) {
            assertThat(wb.getSheetAt(0).getRow(1).getCell(0).getDateCellValue())
                .isEqualTo(java.sql.Timestamp.valueOf("2026-09-02 08:30:00"));
        }
    }

    @Test
    @DisplayName("流式 PDF: 批内局部行号着色, 内容流含同步导出同款颜色算子")
    void streamingPdfAppliesStyles() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        StreamingPdfExporter p = new StreamingPdfExporter(out, "报表");
        p.start(cols());

        p.writeBatch(List.of(List.of((Object) "男", (Object) 1)));  // 无样式批
        p.setStyleMeta(defs(), cells());
        p.writeBatch(List.of(
                List.of((Object) "女", (Object) 3),
                List.of((Object) "男", (Object) 4)));               // 局部行1 = 男 → 命中
        p.finish();

        com.lowagie.text.pdf.PdfReader reader = new com.lowagie.text.pdf.PdfReader(out.toByteArray());
        String content = new String(reader.getPageContent(1), java.nio.charset.StandardCharsets.UTF_8);
        reader.close();
        assertThat(content).contains("1 0 0 rg");   // 字色 #ff0000
        assertThat(content).contains("0 1 0 rg");   // 底色 #00ff00
    }
}
