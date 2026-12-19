/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.common.export;

import com.customreport.common.contract.ExportHeaderConfig;
import com.customreport.infra.exec.ExecutionResult;
import com.customreport.common.export.StyleSupport;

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
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

@Slf4j
@Component
public class PdfExporter {

    public void writeToStream(ExecutionResult result, String title, ByteArrayOutputStream out) {
        writeToStream(result, title, out, null);
    }

    public void writeToStream(ExecutionResult result, String title, ByteArrayOutputStream out, ExportHeaderConfig headerConfig) {
        Document doc = new Document(PageSize.A4.rotate());
        try {
            PdfWriter.getInstance(doc, out);
            doc.open();
            BaseFont bf = createBaseFont();
            Font titleFont = new Font(bf, 14, Font.BOLD);
            Font headFont = new Font(bf, 9, Font.BOLD);
            Font cellFont = new Font(bf, 8, Font.NORMAL);

            doc.add(new Paragraph(title == null ? "报表" : title, titleFont));
            doc.add(new Paragraph(" "));

            HeaderTableBuilder.Built built = HeaderTableBuilder.build(toColumnLike(result.getColumns()), headerConfig);
            int totalCols = built.leafColumns.size();
            if (totalCols == 0) {
                doc.add(new Paragraph("(无数据)", cellFont));
                return;
            }
            PdfPTable table = new PdfPTable(totalCols);
            table.setWidthPercentage(100);
            // 多级表头：按 groupRows 逐行写入，colspan > 1 用 setColspan
            for (HeaderTableBuilder.GroupRow row : built.groupRows) {
                for (HeaderTableBuilder.Cell cell : row.cells) {
                    PdfPCell h = new PdfPCell(new Phrase(cell.label, headFont));
                    if (cell.colspan > 1) h.setColspan(cell.colspan);
                    h.setBackgroundColor(new java.awt.Color(230, 230, 230));
                    h.setHorizontalAlignment(Element.ALIGN_CENTER);
                    table.addCell(h);
                }
            }
            // 数据行：按过滤后列名取 (条件样式: 逐格查 styleDef, 字色/底色/加粗)
            java.util.Map<String, java.util.Map<Integer, Integer>> styleIndex =
                    StyleSupport.index(result.getCellStyles());
            java.util.List<com.fasterxml.jackson.databind.JsonNode> styleDefs = result.getStyleDefs();
            int dataRowIdx = 0;
            for (var row : result.getRows()) {
                for (String colKey : built.leafColumns) {
                    int idx = indexOf(result.getColumns(), colKey);
                    Object v = (idx >= 0 && idx < row.size()) ? row.get(idx) : "";
                    String s = v == null ? "" : String.valueOf(v);

                    Integer defIdx = StyleSupport.defAt(styleIndex, colKey, dataRowIdx);
                    com.fasterxml.jackson.databind.JsonNode def = StyleSupport.defAt(styleDefs, defIdx);
                    PdfPCell cell;
                    if (def != null) {
                        Font f = cellFont;
                        int[] rgb = StyleSupport.parseRgb(StyleSupport.color(def, "color"));
                        if (rgb != null) {
                            f = new Font(bf, 8,
                                    StyleSupport.bold(def) ? Font.BOLD : Font.NORMAL,
                                    new java.awt.Color(rgb[0], rgb[1], rgb[2]));
                        } else if (StyleSupport.bold(def)) {
                            f = new Font(bf, 8, Font.BOLD);
                        }
                        cell = new PdfPCell(new Phrase(s, f));
                        int[] bg = StyleSupport.parseRgb(StyleSupport.color(def, "background"));
                        if (bg != null) cell.setBackgroundColor(new java.awt.Color(bg[0], bg[1], bg[2]));
                    } else {
                        cell = new PdfPCell(new Phrase(s, cellFont));
                    }
                    table.addCell(cell);
                }
                dataRowIdx++;
            }
            doc.add(table);
        } catch (Exception e) {
            log.error("PDF 导出失败", e);
            throw new RuntimeException("PDF 导出失败: " + e.getMessage(), e);
        } finally {
            if (doc.isOpen()) doc.close();
        }
    }

    public void writeToResponse(ExecutionResult result, String fileName, HttpServletResponse response) throws IOException {
        writeToResponse(result, fileName, response, null);
    }

    public void writeToResponse(ExecutionResult result, String fileName, HttpServletResponse response, ExportHeaderConfig headerConfig) throws IOException {
        response.setContentType("application/pdf");
        response.setCharacterEncoding("utf-8");
        String encoded = URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20");
        response.setHeader("Content-disposition", "attachment;filename*=utf-8''" + encoded + ".pdf");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeToStream(result, fileName, out, headerConfig);
        response.getOutputStream().write(out.toByteArray());
    }

    private int indexOf(List<com.customreport.infra.exec.ColumnMeta> cols, String key) {
        for (int i = 0; i < cols.size(); i++) if (key.equals(cols.get(i).getKey())) return i;
        return -1;
    }

    private List<HeaderTableBuilder.ColumnLike> toColumnLike(List<com.customreport.infra.exec.ColumnMeta> cols) {
        List<HeaderTableBuilder.ColumnLike> list = new java.util.ArrayList<>();
        for (com.customreport.infra.exec.ColumnMeta c : cols) {
            list.add(new HeaderTableBuilder.ColumnLike() {
                public String getKey() { return c.getKey(); }
                public String getLabel() { return c.getLabel(); }
            });
        }
        return list;
    }

    private BaseFont createBaseFont() {
        try {
            return BaseFont.createFont("STSong-Light", "UniGB-UCS2-H", BaseFont.NOT_EMBEDDED);
        } catch (Exception e) {
            log.warn("STSong-Light 字体不可用, 回退 Helvetica: {}", e.getMessage());
            try {
                return BaseFont.createFont(BaseFont.HELVETICA, BaseFont.WINANSI, BaseFont.NOT_EMBEDDED);
            } catch (Exception ex) {
                throw new RuntimeException("字体初始化失败", ex);
            }
        }
    }
}
