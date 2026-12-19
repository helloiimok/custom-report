/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.common.export;

import com.customreport.common.contract.ExportHeaderConfig;
import com.customreport.infra.exec.ColumnMeta;

import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;

import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 流式 PDF 导出 (大数据量): PdfPTable 分批 addCell, 不全量持有行数据。
 * 注意: PDF 大表体验差, 建议限制行数 (调用方控制)。
 * 支持自定义表头列过滤（通过 headerConfig）。
 */
public class StreamingPdfExporter {

    private final OutputStream out;
    private final String title;
    private final ExportHeaderConfig headerConfig;
    private Document doc;
    private PdfPTable table;
    private BaseFont bf;
    private Font cellFont;
    private Font headFont;
    /** 列过滤索引（基于原始 columns），null 表示不过滤 */
    private int[] columnIndexes;
    /** 多级表头结构（null 表示无多级表头） */
    private List<HeaderTableBuilder.GroupRow> groupRows;
    /** 输出列下标 → 原始列 key（cellStyles 以原始 key 为键） */
    private String[] leafKeys;
    // ===== 条件样式 (任务5.3)：批内局部行号, 与 evaluateRules(batch) 天然对齐 =====
    private List<com.fasterxml.jackson.databind.JsonNode> pendingStyleDefs;
    private Map<String, Map<Integer, Integer>> pendingStyleIndex;
    private java.util.Map<String, java.util.Map<Integer, Integer>> activeStyleIndex;
    private List<com.fasterxml.jackson.databind.JsonNode> activeStyleDefs;

    public StreamingPdfExporter(OutputStream out, String title) {
        this(out, title, null);
    }

    public StreamingPdfExporter(OutputStream out, String title, ExportHeaderConfig headerConfig) {
        this.out = out;
        this.title = title;
        this.headerConfig = headerConfig;
    }

    public void start(List<ColumnMeta> columns) throws Exception {
        doc = new Document(PageSize.A4.rotate());
        PdfWriter.getInstance(doc, out);
        doc.open();
        bf = createBaseFont();
        headFont = new Font(bf, 9, Font.BOLD);
        cellFont = new Font(bf, 8, Font.NORMAL);
        doc.add(new Paragraph(title == null ? "报表" : title, new Font(bf, 14, Font.BOLD)));
        doc.add(new Paragraph(" "));

        // 根据 headerConfig 构建列过滤索引和多级表头
        HeaderTableBuilder.Built built = null;
        if (headerConfig != null) {
            List<HeaderTableBuilder.ColumnLike> cols = new ArrayList<>();
            for (ColumnMeta c : columns) {
                cols.add(new HeaderTableBuilder.ColumnLike() {
                    public String getKey() { return c.getKey(); }
                    public String getLabel() { return c.getLabel(); }
                });
            }
            built = HeaderTableBuilder.build(cols, headerConfig);
            columnIndexes = new int[built.leafColumns.size()];
            for (int i = 0; i < built.leafColumns.size(); i++) {
                String key = built.leafColumns.get(i);
                int idx = -1;
                for (int j = 0; j < columns.size(); j++) {
                    if (key.equals(columns.get(j).getKey())) { idx = j; break; }
                }
                columnIndexes[i] = idx;
            }
            groupRows = built.groupRows;
        }

        // 构建输出列 key 映射
        int totalColsPre = (columnIndexes != null) ? columnIndexes.length : columns.size();
        leafKeys = new String[totalColsPre];
        for (int i = 0; i < totalColsPre; i++) {
            int src = (columnIndexes != null) ? columnIndexes[i] : i;
            leafKeys[i] = (src >= 0 && src < columns.size()) ? columns.get(src).getKey() : null;
        }

        int totalCols = (columnIndexes != null) ? columnIndexes.length : columns.size();
        if (totalCols == 0) {
            doc.add(new Paragraph("(无数据)", cellFont));
            return;
        }
        table = new PdfPTable(totalCols);
        table.setWidthPercentage(100);

        // 渲染表头：支持多级表头
        if (groupRows != null && !groupRows.isEmpty()) {
            for (HeaderTableBuilder.GroupRow gr : groupRows) {
                for (HeaderTableBuilder.Cell cell : gr.cells) {
                    PdfPCell h = new PdfPCell(new Phrase(cell.label, headFont));
                    h.setBackgroundColor(new java.awt.Color(230, 230, 230));
                    h.setHorizontalAlignment(Element.ALIGN_CENTER);
                    if (cell.colspan > 1) {
                        h.setColspan(cell.colspan);
                    }
                    table.addCell(h);
                }
            }
        } else if (columnIndexes != null) {
            for (int i = 0; i < columnIndexes.length; i++) {
                int idx = columnIndexes[i];
                String label = (idx >= 0 && idx < columns.size()) ? columns.get(idx).getLabel() : "";
                PdfPCell h = new PdfPCell(new Phrase(label, headFont));
                h.setBackgroundColor(new java.awt.Color(230, 230, 230));
                h.setHorizontalAlignment(Element.ALIGN_CENTER);
                table.addCell(h);
            }
        } else {
            for (var col : columns) {
                PdfPCell h = new PdfPCell(new Phrase(col.getLabel(), headFont));
                h.setBackgroundColor(new java.awt.Color(230, 230, 230));
                h.setHorizontalAlignment(Element.ALIGN_CENTER);
                table.addCell(h);
            }
        }
    }

    /** 下一批样式元数据（行号为批内局部），writeBatch 前设置；null 清空 */
    public void setStyleMeta(List<com.fasterxml.jackson.databind.JsonNode> defs,
                             Map<String, List<int[]>> cells) {
        this.pendingStyleDefs = defs;
        this.pendingStyleIndex = (defs == null || cells == null) ? null
                : com.customreport.common.export.StyleSupport.index(cells);
    }

    public void writeBatch(List<List<Object>> batch) {
        if (table == null) return;
        activeStyleDefs = pendingStyleDefs;
        activeStyleIndex = pendingStyleIndex;
        pendingStyleDefs = null;
        pendingStyleIndex = null;
        try {
            for (int rowIdx = 0; rowIdx < batch.size(); rowIdx++) {
                List<Object> row = batch.get(rowIdx);
                if (columnIndexes != null) {
                    // 按 columnIndexes 过滤列
                    for (int i = 0; i < columnIndexes.length; i++) {
                        int idx = columnIndexes[i];
                        Object v = (idx >= 0 && idx < row.size()) ? row.get(idx) : "";
                        addStyledCell(i, rowIdx, v == null ? "" : String.valueOf(v));
                    }
                } else {
                    for (int i = 0; i < row.size(); i++) {
                        Object v = row.get(i);
                        addStyledCell(i, rowIdx, v == null ? "" : String.valueOf(v));
                    }
                }
            }
        } finally {
            activeStyleIndex = null;
            activeStyleDefs = null;
        }
    }

    /** 按 (输出列, 批内行号) 查 styleDef 应用字色/底色/加粗；未命中用默认 cellFont */
    private void addStyledCell(int outCol, int batchRow, String text) {
        com.fasterxml.jackson.databind.JsonNode def = null;
        if (activeStyleIndex != null && leafKeys != null && outCol < leafKeys.length
                && leafKeys[outCol] != null) {
            Integer defIdx = com.customreport.common.export.StyleSupport
                    .defAt(activeStyleIndex, leafKeys[outCol], batchRow);
            def = com.customreport.common.export.StyleSupport.defAt(activeStyleDefs, defIdx);
        }
        if (def == null) {
            table.addCell(new Phrase(text, cellFont));
            return;
        }
        Font f = cellFont;
        int[] rgb = com.customreport.common.export.StyleSupport
                .parseRgb(com.customreport.common.export.StyleSupport.color(def, "color"));
        boolean bold = com.customreport.common.export.StyleSupport.bold(def);
        if (rgb != null) {
            f = new Font(bf, 8, bold ? Font.BOLD : Font.NORMAL,
                    new java.awt.Color(rgb[0], rgb[1], rgb[2]));
        } else if (bold) {
            f = new Font(bf, 8, Font.BOLD);
        }
        PdfPCell cell = new PdfPCell(new Phrase(text, f));
        int[] bg = com.customreport.common.export.StyleSupport
                .parseRgb(com.customreport.common.export.StyleSupport.color(def, "background"));
        if (bg != null) cell.setBackgroundColor(new java.awt.Color(bg[0], bg[1], bg[2]));
        table.addCell(cell);
    }

    public void finish() {
        try {
            if (table != null && doc.isOpen()) {
                doc.add(table);
            }
        } catch (Exception ignored) {
        }
        if (doc != null && doc.isOpen()) {
            doc.close();
        }
    }

    private BaseFont createBaseFont() {
        try {
            return BaseFont.createFont("STSong-Light", "UniGB-UCS2-H", BaseFont.NOT_EMBEDDED);
        } catch (Exception e) {
            try {
                return BaseFont.createFont(BaseFont.HELVETICA, BaseFont.WINANSI, BaseFont.NOT_EMBEDDED);
            } catch (Exception ex) {
                throw new RuntimeException("字体初始化失败", ex);
            }
        }
    }
}