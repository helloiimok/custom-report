/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.common.export;

import cn.idev.excel.FastExcel;
import cn.idev.excel.ExcelWriter;
import cn.idev.excel.write.metadata.WriteSheet;
import com.customreport.common.contract.ExportHeaderConfig;
import com.customreport.infra.exec.ColumnMeta;
import com.customreport.infra.exec.ExecutionResult;


import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.CellStyle;

/**
 * 流式 Excel 导出 (大数据量): 用 ExcelWriter 分批 write, 避免全量 List 进内存。
 * 配合 SqlExecutor.streamExecute 使用。
 * 支持自定义多级表头 + 列过滤（按 headerConfig）。
 * 支持自动分 Sheet：单 Sheet 最大 1,048,500 行，超出自动创建新 Sheet。
 */
public class StreamingExcelExporter {

    /** 单 Sheet 最大行数 (留 76 行余量，避免接近上限) */
    private static final int MAX_ROWS_PER_SHEET = 1_048_500;

    private final OutputStream out;
    private final String baseSheetName;
    private final ExportHeaderConfig headerConfig;
    private ExcelWriter writer;
    private WriteSheet currentSheet;
    private List<List<String>> head;
    /** 过滤重排后的列索引（基于原始 columns 列表），用于 writeBatch 选列 */
    private int[] columnIndexes;
    /** 当前 Sheet 已写入行数 */
    private long currentSheetRowCount = 0;
    /** Sheet 序号 (从 0 开始) */
    private int sheetIndex = 0;
    /** 保存列元数据，用于创建新 Sheet 时复用 */
    private List<ColumnMeta> savedColumns;

    // ===== 条件样式 (任务5.3) =====
    /** 输出列下标 → 原始列 key（cellStyles 以原始 key 为键） */
    private String[] leafKeys;
    /** 表头行数（绝对行号换算数据行用） */
    private int headRowCount = 1;
    /** 当前 Sheet 首行对应的全局数据行号 */
    private long sheetStartGlobal = 0;
    /** 全局已写数据行（exporter 唯一行号账本） */
    private long totalWritten = 0;
    /** 本批样式元数据（行号为批内局部），writeBatch 入口换算为全局 */
    private List<com.fasterxml.jackson.databind.JsonNode> pendingStyleDefs;
    private Map<String, List<int[]>> pendingStyleCells;
    private List<com.fasterxml.jackson.databind.JsonNode> activeStyleDefs;
    private Map<String, Map<Integer, Integer>> activeStyleIndex;
    private long activeStartGlobal;

    public StreamingExcelExporter(OutputStream out, String sheetName) {
        this(out, sheetName, null);
    }

    public StreamingExcelExporter(OutputStream out, String sheetName, ExportHeaderConfig headerConfig) {
        this.out = out;
        this.baseSheetName = sheetName == null ? "Data" : sheetName;
        this.headerConfig = headerConfig;
    }

    /**
     * 初始化 writer + 写表头 (在收到列头时调用)。
     * 关键：FastExcel head() 的"列转置"语义——外层 List 是 sheet 列, 内层是该列的多层 head(顶到底)。
     * 例: 2 级 head 6 列 → List<List<String>> 外层 6 项, 每项 ["组名", "叶子"]。
     */
    public void start(List<ColumnMeta> columns) {
        this.savedColumns = columns;
        // 构造列转置 head + 过滤列索引
        List<HeaderTableBuilder.ColumnLike> cols = new ArrayList<>();
        for (ColumnMeta c : columns) {
            cols.add(new HeaderTableBuilder.ColumnLike() {
                public String getKey() { return c.getKey(); }
                public String getLabel() { return c.getLabel(); }
            });
        }
        HeaderTableBuilder.Built built = HeaderTableBuilder.build(cols, headerConfig);
        head = built.excelHead;
        // 计算过滤列索引
        columnIndexes = new int[built.leafColumns.size()];
        leafKeys = new String[built.leafColumns.size()];
        for (int i = 0; i < built.leafColumns.size(); i++) {
            String key = built.leafColumns.get(i);
            leafKeys[i] = key;
            int idx = -1;
            for (int j = 0; j < columns.size(); j++) {
                if (key.equals(columns.get(j).getKey())) { idx = j; break; }
            }
            columnIndexes[i] = idx;
        }
        // 表头行数 = head 各列层数最大值 (绝对行号 → 数据行换算)
        headRowCount = head.stream().mapToInt(java.util.List::size).max().orElse(1);
        writer = FastExcel.write(out)
            .registerWriteHandler(styleHandler())
            .build();
        currentSheet = createSheet(0);
    }

    /**
     * 下一批样式元数据（行号为批内局部）。在 writeBatch 前由调用方设置；null 清空。
     * exporter 以自身 totalWritten 为唯一行号账本，避免与调用方双账本错位。
     */
    public void setStyleMeta(List<com.fasterxml.jackson.databind.JsonNode> styleDefs,
                             Map<String, List<int[]>> cellStyles) {
        this.pendingStyleDefs = styleDefs;
        this.pendingStyleCells = cellStyles;
    }

    private cn.idev.excel.write.handler.CellWriteHandler styleHandler() {
        return new cn.idev.excel.write.handler.CellWriteHandler() {
            @Override
            public void afterCellCreate(
                    cn.idev.excel.write.handler.context.CellWriteHandlerContext ctx) {
                if (activeStyleIndex == null || activeStyleDefs == null || leafKeys == null) return;
                Integer absRow = ctx.getRowIndex();
                Integer col = ctx.getColumnIndex();
                if (absRow == null || col == null || col >= leafKeys.length) return;
                // sheet 绝对行 → 全局数据行 → 批内局部行
                long globalRow = sheetStartGlobal + (absRow - headRowCount);
                long localRow = globalRow - activeStartGlobal;
                if (localRow < 0 || localRow > Integer.MAX_VALUE) return;
                Integer defIdx = com.customreport.common.export.StyleSupport
                        .defAt(activeStyleIndex, leafKeys[col], (int) localRow);
                com.fasterxml.jackson.databind.JsonNode def = com.customreport.common.export.StyleSupport
                        .defAt(activeStyleDefs, defIdx);
                if (def == null) return;
                CellStyle style = styleCache.computeIfAbsent(defIdx, k ->
                        ExcelExporter.buildStyle(ctx.getWriteWorkbookHolder().getWorkbook(), def));
                ctx.getCell().setCellStyle(style);
            }
        };
    }

    /** 每个 styleDef 一个预建样式对象，workbook 生命周期复用 */
    private final Map<Integer, CellStyle> styleCache = new java.util.HashMap<>();

    /**
     * 创建新的 Sheet。
     * @param index Sheet 序号 (0, 1, 2, ...)
     * @return 新的 WriteSheet
     */
    private WriteSheet createSheet(int index) {
        String name = index == 0 ? baseSheetName : baseSheetName + "_" + (index + 1);
        currentSheetRowCount = 0;
        sheetIndex = index;
        sheetStartGlobal = totalWritten; // 新 Sheet 首行 = 全局已写行
        return FastExcel.writerSheet(index, name).head(head).build();
    }

    /**
     * 检查是否需要切换到新 Sheet，如需要则创建。
     */
    private void switchSheetIfNeeded() {
        if (currentSheetRowCount >= MAX_ROWS_PER_SHEET) {
            currentSheet = createSheet(sheetIndex + 1);
        }
    }

    /** 写一批数据 - 按 columnIndexes 选列 + 转 Object[] 供 FastExcel */
    public void writeBatch(List<List<Object>> batch) {
        // 批样式激活: 批内局部行 0 对应全局 totalWritten
        activeStyleDefs = pendingStyleDefs;
        activeStyleIndex = pendingStyleCells == null ? null
                : com.customreport.common.export.StyleSupport.index(pendingStyleCells);
        activeStartGlobal = totalWritten;
        try {
            writeRows(batch);
        } finally {
            activeStyleIndex = null;
            activeStyleDefs = null;
            pendingStyleDefs = null;
            pendingStyleCells = null;
        }
    }

    private Object exportValue(Object value) {
        if (value == null) return "";
        if (value instanceof byte[] bytes) return Base64.getEncoder().encodeToString(bytes);
        if (value instanceof java.sql.Timestamp timestamp) {
            return new java.util.Date(timestamp.getTime());
        }
        return value;
    }

    private void writeRows(List<List<Object>> batch) {
        if (columnIndexes == null) {
            // 无 headerConfig（保持原行为）
            for (var row : batch) {
                switchSheetIfNeeded();
                List<Object> r = new ArrayList<>(row.size());
                for (Object v : row) r.add(exportValue(v));
                writer.write(List.of(r), currentSheet);
                currentSheetRowCount++;
                totalWritten++;
            }
            return;
        }
        for (var row : batch) {
            switchSheetIfNeeded();
            Object[] r = new Object[columnIndexes.length];
            for (int i = 0; i < columnIndexes.length; i++) {
                int idx = columnIndexes[i];
                Object v = (idx >= 0 && idx < row.size()) ? row.get(idx) : "";
                r[i] = exportValue(v);
            }
            writer.write(List.of(Arrays.asList(r)), currentSheet);
            currentSheetRowCount++;
            totalWritten++;
        }
    }

    /** 完成写入, 释放资源 */
    public void finish() {
        if (writer != null) {
            writer.finish();
            writer = null;
        }
    }
}
