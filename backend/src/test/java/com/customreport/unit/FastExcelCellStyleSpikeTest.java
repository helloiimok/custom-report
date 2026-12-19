/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.unit;

import cn.idev.excel.FastExcel;
import cn.idev.excel.write.handler.CellWriteHandler;
import cn.idev.excel.write.handler.context.CellWriteHandlerContext;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Task 1.1 spike: FastExcel 1.3.0 逐格样式最短路径验证。
 * <p>
 * 验证命题：通过 CellWriteHandler.afterCellCreate 拿到 (relativeRowIndex, columnIndex)，
 * 按 cellStyles 索引查 styleDefs 预建样式缓存并 setCellStyle 到单格 —— 路径可行、样式对象可复用。
 * <p>
 * 结论（见 design.md 风险段）：路径可用，Excel 导出着色无需 POI 直写兜底。
 */
class FastExcelCellStyleSpikeTest {

    /** 模拟响应契约 styleDefs：0=红底 1=绿底（生产为 hex 字符串） */
    private static final String[] STYLE_DEFS = {"FFFF0000", "FF00B050"};

    /** 模拟响应契约 cellStyles：列 key(字符串列号) -> [[行下标, styleDefIdx], ...] */
    private static final Map<String, List<List<Integer>>> CELL_STYLES = Map.of(
            "1", List.of(List.of(0, 0), List.of(1, 1))
    );

    /** "#RRGGBB" / "AARRGGBB" → RGB bytes（POI XSSFColor 仅接受 byte[]/Color 构造器） */
    private static byte[] hexToRgb(String hex) {
        String h = hex.length() > 6 ? hex.substring(hex.length() - 6) : hex;
        return new byte[]{
                (byte) Integer.parseInt(h.substring(0, 2), 16),
                (byte) Integer.parseInt(h.substring(2, 4), 16),
                (byte) Integer.parseInt(h.substring(4, 6), 16)
        };
    }

    @Test
    void appliesPrebuiltStylePerCellByRowAndColumnIndex() throws Exception {
        List<List<Object>> rows = List.of(
                List.of((Object) "Alice", "男"),
                List.of((Object) "Bob", "女")
        );

        // 每个 styleDef 一个预建样式对象，workbook 生命周期内复用
        Map<Integer, CellStyle> styleCache = new HashMap<>();

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        FastExcel.write(out)
                .head(List.of(List.of("姓名"), List.of("性别")))
                .registerWriteHandler(new CellWriteHandler() {
                    @Override
                    public void afterCellCreate(CellWriteHandlerContext ctx) {
                        Integer rel = ctx.getRelativeRowIndex();
                        Integer col = ctx.getColumnIndex();
                        if (rel == null || col == null) return; // 表头格跳过
                        List<List<Integer>> colHits = CELL_STYLES.get(String.valueOf(col));
                        if (colHits == null) return;
                        Integer defIdx = colHits.stream()
                                .filter(h -> h.get(0).equals(rel))
                                .map(h -> h.get(1))
                                .findFirst().orElse(null);
                        if (defIdx == null) return; // 未命中 -> 默认样式

                        CellStyle style = styleCache.computeIfAbsent(defIdx, k -> {
                            Workbook wb = ctx.getWriteWorkbookHolder().getWorkbook();
                            XSSFCellStyle s = (XSSFCellStyle) wb.createCellStyle();
                            s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
                            s.setFillForegroundColor(new XSSFColor(hexToRgb(STYLE_DEFS[k]), null));
                            Font f = wb.createFont();
                            f.setBold(true);
                            s.setFont(f);
                            return s;
                        });
                        ctx.getCell().setCellStyle(style);
                    }
                })
                .sheet("spike")
                .doWrite(rows);

        byte[] xlsx = out.toByteArray();
        org.junit.jupiter.api.Assertions.assertTrue(xlsx.length > 0, "xlsx 应非空");

        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(xlsx))) {
            Row r0 = wb.getSheetAt(0).getRow(1); // 行0(数据行, 含表头行偏移)
            Row r1 = wb.getSheetAt(0).getRow(2);
            Cell plain = r0.getCell(0);   // 未命中格(姓名列)
            Cell red = r0.getCell(1);     // 命中 defIdx=0
            Cell green = r1.getCell(1);   // 命中 defIdx=1

            // 1) 两格样式对象不同 (样例"两格颜色不同"的自动断言)
            assertNotEquals(red.getCellStyle().getIndex(), green.getCellStyle().getIndex(),
                    "命中不同 styleDef 的两格应套用不同样式对象");

            // 2) 颜色逐格正确 (XSSF 底色 API 回读)
            XSSFCellStyle csRed = (XSSFCellStyle) red.getCellStyle();
            XSSFCellStyle csGreen = (XSSFCellStyle) green.getCellStyle();
            assertEquals(FillPatternType.SOLID_FOREGROUND, csRed.getFillPattern());
            assertNotNull(csRed.getFillForegroundXSSFColor());
            org.junit.jupiter.api.Assertions.assertTrue(
                    csRed.getFillForegroundXSSFColor().getARGBHex().endsWith("FF0000"),
                    "行0列1 应为红底, 实际: " + csRed.getFillForegroundXSSFColor().getARGBHex());
            assertNotNull(csGreen.getFillForegroundXSSFColor());
            org.junit.jupiter.api.Assertions.assertTrue(
                    csGreen.getFillForegroundXSSFColor().getARGBHex().endsWith("00B050"),
                    "行1列1 应为绿底, 实际: " + csGreen.getFillForegroundXSSFColor().getARGBHex());

            // 3) 未命中格保持默认样式 (无纯色填充)
            assertNotEquals(FillPatternType.SOLID_FOREGROUND, plain.getCellStyle().getFillPattern(),
                    "未命中单元格不应被着色");

            // 4) 样式对象复用: 样式对象数 = styleDefs 数 (而非逐格新建)
            assertEquals(STYLE_DEFS.length, styleCache.size(),
                    "样式对象应按 styleDef 复用, 数量 = styleDefs 数");
        }
    }
}
