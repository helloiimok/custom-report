/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.unit;

import com.customreport.infra.exec.ColumnMeta;
import com.customreport.infra.exec.ExecutionResult;
import com.customreport.common.export.ExcelExporter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 任务 5.2 验证：Excel 导出着色
 * 断言: 颜色与网页一致(字色/底色/加粗逐格回读) + 样式对象数 = styleDefs 数量(复用不逐格新建)
 */
class ExcelExporterStyleTest {

    private static final ObjectMapper M = new ObjectMapper();

    private static ExecutionResult resultWithStyles(int defCount) {
        List<ColumnMeta> cols = List.of(new ColumnMeta("性别", "性别", "VARCHAR2"),
                new ColumnMeta("收入", "收入", "NUMBER"));
        List<List<Object>> rows = List.of(
                List.of((Object) "男", (Object) 500),
                List.of((Object) "男", (Object) 800),   // 与行0同 def → 复用同一 CellStyle
                List.of((Object) "女", (Object) 5000));
        ExecutionResult r = new ExecutionResult(cols, rows, 3, 0L, "SELECT 1");
        List<JsonNode> defs = new java.util.ArrayList<>();
        defs.add(M.createObjectNode().put("color", "#ff0000").put("background", "#00ff00").put("bold", true));
        if (defCount > 1) {
            defs.add(M.createObjectNode().put("color", "#0000ff"));
        }
        r.setStyleDefs(defs);
        // 行0,1(男) → def0; 行2(女) → def1(若有)
        Map<String, List<int[]>> cells = defCount > 1
                ? Map.of("性别", List.of(new int[]{0, 0}, new int[]{1, 0}, new int[]{2, 1}))
                : Map.of("性别", List.of(new int[]{0, 0}, new int[]{1, 0}));
        r.setCellStyles(cells);
        return r;
    }

    @Test
    @DisplayName("命中格字色/底色/加粗与网页一致, 未命中格默认, 样式对象数 = styleDefs 数")
    void appliesStylesAndReusesStyleObjects() throws Exception {
        ExcelExporter exporter = new ExcelExporter();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        exporter.writeToStream(resultWithStyles(2), "Data", out);

        try (Workbook wb = org.apache.poi.ss.usermodel.WorkbookFactory.create(
                new ByteArrayInputStream(out.toByteArray()))) {
            // 简单 1 行表头: 数据行0 = sheet 行1
            Row r0 = wb.getSheetAt(0).getRow(1);
            Row r1 = wb.getSheetAt(0).getRow(2);
            Row r2 = wb.getSheetAt(0).getRow(3);
            Cell male0 = r0.getCell(0);   // 命中 def0: 红字+绿底+粗体
            Cell male1 = r1.getCell(0);   // 同 def0 → 复用同一 CellStyle 对象
            Cell female = r2.getCell(0);  // 命中 def1: 蓝字
            Cell unhit = r0.getCell(1);   // 收入列未配置 → 默认

            // 1) 字色
            XSSFFont f0 = (XSSFFont) wb.getFontAt(male0.getCellStyle().getFontIndexAsInt());
            byte[] rgb0 = f0.getXSSFColor().getRGB();
            assertThat(rgb0).containsExactly((byte) 0xff, (byte) 0x00, (byte) 0x00);
            assertThat(f0.getBold()).isTrue();
            XSSFFont f1 = (XSSFFont) wb.getFontAt(female.getCellStyle().getFontIndexAsInt());
            byte[] rgb1 = f1.getXSSFColor().getRGB();
            assertThat(rgb1).containsExactly((byte) 0x00, (byte) 0x00, (byte) 0xff);

            // 2) 底色
            XSSFCellStyle cs = (XSSFCellStyle) male0.getCellStyle();
            assertThat(cs.getFillPattern()).isEqualTo(FillPatternType.SOLID_FOREGROUND);
            byte[] bg = cs.getFillForegroundXSSFColor().getRGB();
            assertThat(bg).containsExactly((byte) 0x00, (byte) 0xff, (byte) 0x00);

            // 3) 同 def 复用: 行0/行1 样式对象索引相同
            assertThat(male0.getCellStyle().getIndex()).isEqualTo(male1.getCellStyle().getIndex());

            // 4) 未命中格无纯色填充
            assertThat(((XSSFCellStyle) unhit.getCellStyle()).getFillPattern())
                    .isNotEqualTo(FillPatternType.SOLID_FOREGROUND);

            // 5) 样式对象数 = styleDefs 数: 扫描全表非默认样式索引的去重数
            Set<Short> usedStyles = new HashSet<>();
            for (int ri = 1; ri <= 3; ri++) {
                Row row = wb.getSheetAt(0).getRow(ri);
                for (int ci = 0; ci < 2; ci++) {
                    Cell c = row.getCell(ci);
                    if (c != null && c.getCellStyle().getIndex() != 0) usedStyles.add(c.getCellStyle().getIndex());
                }
            }
            assertThat(usedStyles).hasSize(2); // styleDefs = 2
        }
    }

    @Test
    @DisplayName("无样式元数据: 不注册 handler, 导出与原有一致(全表默认样式)")
    void plainExportUsesDefaultStyles() throws Exception {
        ExecutionResult plain = new ExecutionResult(
                List.of(new ColumnMeta("性别", "性别", "VARCHAR2")),
                List.of(List.of((Object) "男")), 1, 0L, "SELECT 1");

        ExcelExporter exporter = new ExcelExporter();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        exporter.writeToStream(plain, "Data", out);

        try (Workbook wb = org.apache.poi.ss.usermodel.WorkbookFactory.create(
                new ByteArrayInputStream(out.toByteArray()))) {
            Cell c = wb.getSheetAt(0).getRow(1).getCell(0);
            assertThat(c.getCellStyle().getIndex()).isZero();
        }
    }
}
