/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.common.export;

import com.customreport.common.contract.ExportHeaderConfig;

import java.util.*;

/**
 * 将前端传入的扁平 ExportHeaderConfig 节点，转为「多级表头 + 过滤后列序」。
 * - null 或空 nodes：保持原列序，原单级表头
 * - 非空：按 nodes 顺序输出列；隐藏不在 nodes 中且 columnName 非空的列
 * - 节点带 parentLabel：归到对应父级组下形成多级
 */
public final class HeaderTableBuilder {

    public static class Built {
        /** Excel head：每一行是表头一行；FastExcel 多级表头约定 - 两行等长（=总列数） */
        public final List<List<String>> excelHead;
        /** PDF / 渲染用的多级结构：每个 entry 是 (label, colspan, leafColumns) */
        public final List<GroupRow> groupRows;
        /** 过滤重排后的列（按 leafColumns 顺序） */
        public final List<String> leafColumns;
        public Built(List<List<String>> excelHead, List<GroupRow> groupRows, List<String> leafColumns) {
            this.excelHead = excelHead;
            this.groupRows = groupRows;
            this.leafColumns = leafColumns;
        }
    }

    public static class GroupRow {
        public final List<Cell> cells;
        public GroupRow(List<Cell> cells) { this.cells = cells; }
    }

    public static class Cell {
        public final String label;
        public final int colspan;
        public Cell(String label, int colspan) { this.label = label; this.colspan = colspan; }
    }

    private HeaderTableBuilder() {}

    public static Built build(List<ColumnLike> columns, ExportHeaderConfig cfg) {
        if (cfg == null || cfg.getNodes() == null || cfg.getNodes().isEmpty()) {
            // 全平铺：每列单层 head
            // FastExcel head 格式：外层=列，内层=行层级
            // 正确：[[省],[市],[县],...] → 12列 × 1行 = 横排
            List<String> leaves = new ArrayList<>();
            List<List<String>> head = new ArrayList<>();
            for (ColumnLike c : columns) {
                leaves.add(c.getKey());
                head.add(java.util.Collections.singletonList(c.getLabel()));
            }
            List<GroupRow> groups = new ArrayList<>();
            List<Cell> cells = new ArrayList<>();
            for (ColumnLike c : columns) cells.add(new Cell(c.getLabel(), 1));
            groups.add(new GroupRow(cells));
            return new Built(head, groups, leaves);
        }

        // 1. 叶子节点 + 原始列名索引
        List<ExportHeaderConfig.HeaderNode> leaves = new ArrayList<>();
        for (ExportHeaderConfig.HeaderNode n : cfg.getNodes()) {
            if (n.getColumnName() != null && !n.getColumnName().isEmpty()) leaves.add(n);
        }
        Map<String, ColumnLike> colByName = new HashMap<>();
        for (ColumnLike c : columns) colByName.put(c.getKey(), c);

        // 2. 过滤重排后的列
        List<String> ordered = new ArrayList<>();
        Map<String, String> labelOverride = new HashMap<>();
        for (ExportHeaderConfig.HeaderNode n : leaves) {
            ColumnLike c = colByName.get(n.getColumnName());
            if (c == null) continue;
            ordered.add(c.getKey());
            if (n.getLabel() != null && !n.getLabel().isEmpty()) {
                labelOverride.put(c.getKey(), n.getLabel());
            }
        }

        // 3. 叶子→父组映射
        Map<String, String> leafParent = new HashMap<>();
        for (ExportHeaderConfig.HeaderNode n : cfg.getNodes()) {
            if (n.getColumnName() != null && !n.getColumnName().isEmpty()) {
                leafParent.put(n.getColumnName(), n.getParentLabel());
            }
        }
        // 按 cfg.nodes 顺序构建 groupToLeaves（保留出现顺序）
        Map<String, List<String>> groupToLeaves = new LinkedHashMap<>();
        for (String col : ordered) {
            String grp = leafParent.get(col);
            if (grp != null && !grp.isEmpty()) {
                groupToLeaves.computeIfAbsent(grp, k -> new ArrayList<>()).add(col);
            }
        }

        // 4. 构造 Excel head：FastExcel head() 写法是"列转置"——外层是 sheet 列, 内层是该列的多层 head（从顶到底）
        // head[colIdx][level] = sheet cell (colIdx, level)
        // 正确写法：head = [[col0_top, col0_leaf], [col1_top, col1_leaf], ...]（外层是列）
        // 这样 FastExcel 会转置成 2 行 × N 列 的横向表头（与 data 列数对齐）
        int total = ordered.size();
        List<List<String>> excelHead = new ArrayList<>();
        List<GroupRow> groupRows = new ArrayList<>();
        if (groupToLeaves.isEmpty()) {
            // 全平铺：每列单层 head
            for (String col : ordered) {
                excelHead.add(java.util.Collections.singletonList(
                    labelOverride.getOrDefault(col, colByName.get(col).getLabel())));
            }
            // PDF：单行单格
            List<Cell> cells = new ArrayList<>();
            for (String col : ordered) cells.add(new Cell(labelOverride.getOrDefault(col, colByName.get(col).getLabel()), 1));
            groupRows.add(new GroupRow(cells));
        } else {
            // Excel head：FastExcel head() 写法是"列转置"——外层 i = sheet 列, 内层 j = sheet 行(层级)
            // head[colIdx][level] = sheet cell (col=colIdx, row=level)
            // 例: 2 级 3 列 → [[col0_top, col0_leaf], [col1_top, col1_leaf], [col2_top, col2_leaf]]
            //    (外层 3 项,每项 2 cell) → sheet row 0 = 3 个 top, sheet row 1 = 3 个 leaf
            // FastExcel 还会自动 merge 相同相邻 cell
            for (String col : ordered) {
                String grp = leafParent.get(col);
                String leafLbl = labelOverride.getOrDefault(col, colByName.get(col).getLabel());
                List<String> colHead = new ArrayList<>(2);
                colHead.add((grp == null || grp.isEmpty()) ? "" : grp);  // 顶层（组名）
                colHead.add(leafLbl);                                       // 底层（叶子）
                excelHead.add(colHead);
            }
            // PDF：两行（顶层组名 colspan + 底层叶子 colspan=1）
            List<Cell> top = new ArrayList<>();
            for (String grp : groupToLeaves.keySet()) top.add(new Cell(grp, groupToLeaves.get(grp).size()));
            for (String col : ordered) {
                if (groupToLeaves.values().stream().anyMatch(l -> l.contains(col))) continue;
                top.add(new Cell(labelOverride.getOrDefault(col, colByName.get(col).getLabel()), 1));
            }
            groupRows.add(new GroupRow(top));
            List<Cell> bottom = new ArrayList<>();
            for (String col : ordered) bottom.add(new Cell(labelOverride.getOrDefault(col, colByName.get(col).getLabel()), 1));
            groupRows.add(new GroupRow(bottom));
        }

        return new Built(excelHead, groupRows, ordered);
    }

    public interface ColumnLike {
        String getKey();
        String getLabel();
    }
}
