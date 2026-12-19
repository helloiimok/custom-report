/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.common.export;

import cn.idev.excel.FastExcel;
import cn.idev.excel.write.handler.CellWriteHandler;
import cn.idev.excel.write.handler.context.CellWriteHandlerContext;
import com.customreport.common.contract.ExportHeaderConfig;
import com.customreport.infra.exec.ColumnMeta;
import com.customreport.infra.exec.ExecutionResult;
import com.customreport.common.export.StyleSupport;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
public class ExcelExporter {

    public void writeToStream(ExecutionResult result, String sheetName, OutputStream out) {
        writeToStream(result, sheetName, out, null);
    }

    public void writeToStream(ExecutionResult result, String sheetName, OutputStream out,
                             ExportHeaderConfig headerConfig) {
        var writer = FastExcel.write(out).head(makeHead(result, headerConfig));
        CellWriteHandler handler = styleHandler(result, headerConfig);
        if (handler != null) writer.registerWriteHandler(handler);
        writer.sheet(sheetName).doWrite(makeData(result, headerConfig));
    }

    public void writeToResponse(ExecutionResult result, String fileName, HttpServletResponse response) throws IOException {
        writeToResponse(result, fileName, response, null);
    }

    /** 支持多级表头与隐藏列（按 headerConfig 过滤重排） */
    public void writeToResponse(ExecutionResult result, String fileName, HttpServletResponse response, ExportHeaderConfig headerConfig) throws IOException {
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setCharacterEncoding("utf-8");
        String encoded = URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20");
        response.setHeader("Content-disposition", "attachment;filename*=utf-8''" + encoded + ".xlsx");
        var writer = FastExcel.write(response.getOutputStream()).head(makeHead(result, headerConfig));
        CellWriteHandler handler = styleHandler(result, headerConfig);
        if (handler != null) writer.registerWriteHandler(handler);
        writer.sheet("Data").doWrite(makeData(result, headerConfig));
    }

    // ===== 条件样式 (任务5.2): 按 (行,列) 查 styleDefs 预建样式, 每 defIdx 一个 CellStyle 复用 =====

    /**
     * 无样式元数据时返回 null 不注册 handler —— 无规则导出行为与原有一致。
     * 列映射: headerConfig 重排后的 excel 列下标 → 原始结果列 key（cellStyles 以原始 key 为键）。
     */
    private CellWriteHandler styleHandler(ExecutionResult result, ExportHeaderConfig cfg) {
        List<JsonNode> defs = result.getStyleDefs();
        Map<String, List<int[]>> cells = result.getCellStyles();
        if (defs == null || defs.isEmpty() || cells == null || cells.isEmpty()) return null;

        HeaderTableBuilder.Built built = HeaderTableBuilder.build(toColumnLike(result.getColumns()), cfg);
        List<String> leafColumns = built.leafColumns; // excel 列下标 → 原始列 key
        Map<String, Map<Integer, Integer>> index = StyleSupport.index(cells);
        Map<Integer, CellStyle> styleCache = new HashMap<>(); // defIdx → 预建样式(复用)

        return new CellWriteHandler() {
            @Override
            public void afterCellCreate(CellWriteHandlerContext ctx) {
                Integer rel = ctx.getRelativeRowIndex();
                Integer col = ctx.getColumnIndex();
                if (rel == null || col == null || col >= leafColumns.size()) return;
                Integer defIdx = StyleSupport.defAt(index, leafColumns.get(col), rel);
                JsonNode def = StyleSupport.defAt(defs, defIdx);
                if (def == null) return;
                CellStyle style = styleCache.computeIfAbsent(defIdx, k -> buildStyle(ctx, def));
                ctx.getCell().setCellStyle(style);
            }
        };
    }

    private CellStyle buildStyle(CellWriteHandlerContext ctx, JsonNode def) {
        return buildStyle(ctx.getWriteWorkbookHolder().getWorkbook(), def);
    }

    /** 供 StreamingExcelExporter 复用（任务5.3）：每个 styleDef 一个预建样式对象 */
    static CellStyle buildStyle(Workbook wb, JsonNode def) {
        XSSFCellStyle style = (XSSFCellStyle) wb.createCellStyle();

        int[] fontRgb = StyleSupport.parseRgb(StyleSupport.color(def, "color"));
        XSSFFont font = (XSSFFont) wb.createFont();
        if (fontRgb != null) font.setColor(toXssfColor(fontRgb));
        if (StyleSupport.bold(def)) font.setBold(true);
        style.setFont(font);

        int[] bgRgb = StyleSupport.parseRgb(StyleSupport.color(def, "background"));
        if (bgRgb != null) {
            style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            style.setFillForegroundColor(toXssfColor(bgRgb));
        }
        return style;
    }

    private static XSSFColor toXssfColor(int[] rgb) {
        return new XSSFColor(new byte[]{(byte) rgb[0], (byte) rgb[1], (byte) rgb[2]}, null);
    }

    private List<List<String>> makeHead(ExecutionResult result, ExportHeaderConfig cfg) {
        HeaderTableBuilder.Built built = HeaderTableBuilder.build(toColumnLike(result.getColumns()), cfg);
        return built.excelHead;
    }

    private List<List<Object>> makeData(ExecutionResult result, ExportHeaderConfig cfg) {
        HeaderTableBuilder.Built built = HeaderTableBuilder.build(toColumnLike(result.getColumns()), cfg);
        // 按过滤后的列名顺序取每行对应列
        List<Integer> idx = new ArrayList<>();
        for (String k : built.leafColumns) {
            for (int i = 0; i < result.getColumns().size(); i++) {
                if (k.equals(result.getColumns().get(i).getKey())) { idx.add(i); break; }
            }
        }
        List<List<Object>> data = new ArrayList<>();
        for (var row : result.getRows()) {
            List<Object> r = new ArrayList<>();
            for (int i : idx) r.add(i < row.size() && row.get(i) != null ? row.get(i) : "");
            data.add(r);
        }
        return data;
    }

    private List<HeaderTableBuilder.ColumnLike> toColumnLike(List<ColumnMeta> cols) {
        List<HeaderTableBuilder.ColumnLike> list = new ArrayList<>();
        for (ColumnMeta c : cols) {
            list.add(new HeaderTableBuilder.ColumnLike() {
                public String getKey() { return c.getKey(); }
                public String getLabel() { return c.getLabel(); }
            });
        }
        return list;
    }
}
