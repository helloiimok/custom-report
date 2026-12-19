/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dynamicdict;

import com.customreport.common.R;
import com.customreport.infra.datasource.DynamicDataSourceManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import javax.sql.DataSource;
import java.util.*;

/**
 * 行政区划专用 API: 提供懒加载树数据 + 标签路径查询。
 * 数据来自扶贫业务库 aa11 表, 通过 DynamicDataSourceManager 获取连接。
 * 数据源 ID 由配置项 custom.region.datasource-id 指定 (默认 10)。
 */
@Slf4j
@RestController
@RequestMapping("/api/custom")
@RequiredArgsConstructor
public class RegionApiController {

    private final DynamicDataSourceManager dsManager;

    @Value("${custom.region.datasource-id:10}")
    private long regionDatasourceId;

    /**
     * 行政区划树形数据（懒加载）
     * parentId = null / "0" → 返回虚拟根"国家" + 省级行政区划
     * parentId = 省级编码  → 返回市级
     * parentId = 市级编码  → 返回区县级
     */
    @GetMapping("/region-tree")
    public R<List<Map<String, Object>>> regionTree(
            @RequestParam(required = false) Object parentId) {
        DataSource ds = dsManager.get(regionDatasourceId);
        JdbcTemplate jt = new JdbcTemplate(ds);
        String pid = parentId == null ? null : String.valueOf(parentId).trim();

        List<Map<String, Object>> result = new ArrayList<>();

        if (pid == null || pid.isEmpty() || "0".equals(pid)) {
            // === 虚拟根节点：国家 ===
            Map<String, Object> country = new LinkedHashMap<>();
            country.put("value", "0");
            country.put("label", "全国");
            country.put("parent_id", null);
            country.put("hasChildren", true);
            result.add(country);

            // === 省级行政区划（aaa113 为空或 0 的顶级记录）===
            // 注意: aa11 中村级记录 aaa113 也可能为空, 所以用行政区划编码规则过滤:
            // 省级编码格式: XX0000000000（2位省码 + 10位0）, 匹配 LIKE '__0000000000'
            List<Map<String, Object>> rows = jt.queryForList(
                "SELECT p.aar001, p.aar009, p.aaa113, " +
                "  CASE WHEN EXISTS (SELECT 1 FROM aa11 c WHERE c.aaa112 > 0 AND c.aaa113 = p.aar001) THEN 1 ELSE 0 END AS has_child " +
                "FROM aa11 p WHERE p.aaa112 > 0 " +
                "  AND (p.aaa113 IS NULL OR p.aaa113 = '' OR p.aaa113 = '0') " +
                "  AND p.aar001 LIKE '__0000000000' " +
                "ORDER BY p.aar001");
            for (Map<String, Object> row : rows) {
                Map<String, Object> node = new LinkedHashMap<>();
                node.put("value", row.get("aar001"));
                node.put("label", row.get("aar009"));
                node.put("parent_id", "0");
                node.put("hasChildren", "1".equals(String.valueOf(row.get("has_child"))));
                result.add(node);
            }
        } else {
            // === 子级行政区划 ===
            List<Map<String, Object>> rows = jt.queryForList(
                "SELECT p.aar001, p.aar009, p.aaa113, " +
                "  CASE WHEN EXISTS (SELECT 1 FROM aa11 c WHERE c.aaa112 > 0 AND c.aaa113 = p.aar001) THEN 1 ELSE 0 END AS has_child " +
                "FROM aa11 p WHERE p.aaa112 > 0 AND p.aaa113 = ? ORDER BY p.aar001", pid);
            for (Map<String, Object> row : rows) {
                Map<String, Object> node = new LinkedHashMap<>();
                node.put("value", row.get("aar001"));
                node.put("label", row.get("aar009"));
                node.put("parent_id", row.get("aaa113"));
                node.put("hasChildren", "1".equals(String.valueOf(row.get("has_child"))));
                result.add(node);
            }
        }

        log.info("【行政区划树】parentId={} 返回 {} 条", pid, result.size());
        return R.ok(result);
    }

    /**
     * 根据行政区划编码查询完整路径
     * 用于嵌入页面预填场景：点开树形组件前就拿到完整路径文本
     * e.g. value=360321 → "国家 / 江西省 / 萍乡市 / 莲花县"
     */
    @GetMapping("/region-label")
    public R<Map<String, Object>> regionLabel(@RequestParam String value) {
        if ("0".equals(value)) {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("value", "0");
            result.put("label", "全国");
            result.put("fullPath", "全国");
            result.put("parentValues", List.of("0"));
            return R.ok(result);
        }

        DataSource ds = dsManager.get(regionDatasourceId);
        JdbcTemplate jt = new JdbcTemplate(ds);

        List<String> pathParts = new ArrayList<>();
        List<String> valueChain = new ArrayList<>();
        valueChain.add(value);
        String current = value;

        while (current != null && !current.isEmpty() && !"0".equals(current)) {
            List<Map<String, Object>> rows = jt.queryForList(
                "SELECT aar001, aar009, aaa113 FROM aa11 WHERE aar001 = ?", current);
            if (rows.isEmpty()) {
                log.warn("【行政区划标签】找不到编码: {}", current);
                break;
            }
            Map<String, Object> row = rows.get(0);
            pathParts.add(0, String.valueOf(row.get("aar009")));
            Object parent = row.get("aaa113");
            String parentStr = (parent == null || parent.toString().isBlank())
                ? "0" : parent.toString().trim();
            if (!"0".equals(parentStr)) {
                valueChain.add(0, parentStr);
            }
            current = parentStr;
        }

        pathParts.add(0, "全国");
        valueChain.add(0, "0");

        String label = pathParts.get(pathParts.size() - 1);
        String fullPath = String.join(" / ", pathParts);

        log.info("【行政区划标签】value={} → label={} path={} chain={}", value, label, fullPath, valueChain);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("value", value);
        result.put("label", label);
        result.put("fullPath", fullPath);
        result.put("parentValues", valueChain);
        return R.ok(result);
    }
}
