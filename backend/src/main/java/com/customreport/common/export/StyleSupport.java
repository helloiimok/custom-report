/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.common.export;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * StyleMeta 访问与样式解析工具，供 Excel/PDF/异步导出通道复用（任务5.x）。
 */
public final class StyleSupport {

    private StyleSupport() {}

    /**
     * 稀疏列式索引 O(1) 化：{列key → {行下标 → defIdx}}。
     * 导出逐格查表若直接线性扫 List<int[]> 会退化为 O(n²)，故预建哈希。
     */
    public static Map<String, Map<Integer, Integer>> index(Map<String, List<int[]>> cellStyles) {
        Map<String, Map<Integer, Integer>> out = new HashMap<>();
        if (cellStyles == null) return out;
        for (Map.Entry<String, List<int[]>> e : cellStyles.entrySet()) {
            Map<Integer, Integer> byRow = new HashMap<>(e.getValue().size() * 2);
            for (int[] hit : e.getValue()) {
                byRow.put(hit[0], hit[1]);
            }
            out.put(e.getKey(), byRow);
        }
        return out;
    }

    /** 某格命中的 styleDef 下标；未命中 null */
    public static Integer defAt(Map<String, Map<Integer, Integer>> index, String colKey, int rowIdx) {
        Map<Integer, Integer> byRow = index.get(colKey);
        if (byRow == null) return null;
        return byRow.get(rowIdx);
    }

    /** defIdx → 样式 JSON 节点（越界/无元数据 null） */
    public static JsonNode defAt(List<JsonNode> styleDefs, Integer defIdx) {
        if (styleDefs == null || defIdx == null || defIdx < 0 || defIdx >= styleDefs.size()) return null;
        return styleDefs.get(defIdx);
    }

    /**
     * 颜色解析：接受 "#RRGGBB" / "RRGGBB" / "#AARRGGBB" / "AARRGGBB"；
     * 非法或空返回 null（样式字段是用户输入，容错为"不着色"而非报错）。
     */
    public static int[] parseRgb(String hex) {
        if (hex == null || hex.isBlank()) return null;
        String h = hex.trim();
        if (h.startsWith("#")) h = h.substring(1);
        if (h.length() == 8) h = h.substring(2); // AARRGGBB → RRGGBB
        if (h.length() != 6) return null;
        try {
            return new int[]{
                    Integer.parseInt(h.substring(0, 2), 16),
                    Integer.parseInt(h.substring(2, 4), 16),
                    Integer.parseInt(h.substring(4, 6), 16)
            };
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 样式节点字段读取（容忍缺失） */
    public static String color(JsonNode def, String field) {
        if (def == null) return null;
        JsonNode v = def.get(field);
        return v == null || v.isNull() ? null : v.asText();
    }

    public static boolean bold(JsonNode def) {
        if (def == null) return false;
        JsonNode v = def.get("bold");
        return v != null && v.asBoolean(false);
    }
}
