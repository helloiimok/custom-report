/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.unit;

import com.customreport.infra.exec.ColumnMeta;
import com.customreport.infra.exec.ExecutionResult;
import com.customreport.common.export.PdfExporter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 任务 5.1 验证：PDF 导出着色
 * 断言: 解压后的页面内容流中出现命中的字色/底色 fill 操作符 (openpdf 非描边颜色算子 rg)
 */
class PdfExporterStyleTest {

    private static final ObjectMapper M = new ObjectMapper();

    private static ExecutionResult resultWithStyles(boolean withStyles) {
        List<ColumnMeta> cols = List.of(new ColumnMeta("性别", "性别", "VARCHAR2"),
                new ColumnMeta("收入", "收入", "NUMBER"));
        List<List<Object>> rows = List.of(
                List.of((Object) "男", (Object) 500),
                List.of((Object) "女", (Object) 5000));
        ExecutionResult r = new ExecutionResult(cols, rows, 2, 0L, "SELECT 1");
        if (withStyles) {
            // 行0(男): 红字 #ff0000 + 绿底 #00ff00
            List<JsonNode> defs = List.of(M.createObjectNode().put("color", "#ff0000").put("background", "#00ff00"));
            r.setStyleDefs(defs);
            r.setCellStyles(Map.of("性别", List.of(new int[]{0, 0})));
        }
        return r;
    }

    @Test
    @DisplayName("命中单元格写入字色与底色 (内容流含 1 0 0 rg / 0 1 0 rg)")
    void writesFontAndBackgroundColors() throws Exception {
        PdfExporter exporter = new PdfExporter();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        exporter.writeToStream(resultWithStyles(true), "测试", out);

        byte[] pdf = out.toByteArray();
        assertThat(pdf.length).isGreaterThan(100);
        assertThat(new String(pdf, 0, 5)).isEqualTo("%PDF-");

        com.lowagie.text.pdf.PdfReader reader = new com.lowagie.text.pdf.PdfReader(pdf);
        String content = new String(reader.getPageContent(1), java.nio.charset.StandardCharsets.UTF_8);
        reader.close();

        assertThat(content).as("字色 #ff0000 → fill 算子 1 0 0 rg").contains("1 0 0 rg");
        assertThat(content).as("底色 #00ff00 → fill 算子 0 1 0 rg").contains("0 1 0 rg");
    }

    @Test
    @DisplayName("无样式元数据时导出与原有一致 (内容流不出现彩色 fill)")
    void plainExportHasNoColorOps() throws Exception {
        PdfExporter exporter = new PdfExporter();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        exporter.writeToStream(resultWithStyles(false), "测试", out);

        com.lowagie.text.pdf.PdfReader reader = new com.lowagie.text.pdf.PdfReader(out.toByteArray());
        String content = new String(reader.getPageContent(1), java.nio.charset.StandardCharsets.UTF_8);
        reader.close();

        assertThat(content).doesNotContain("1 0 0 rg").doesNotContain("0 1 0 rg");
    }
}
