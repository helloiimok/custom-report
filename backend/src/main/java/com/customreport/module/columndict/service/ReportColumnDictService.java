/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.columndict.service;

import com.customreport.common.contract.ColumnDictionaryService;
import com.customreport.common.contract.ReportColumnDictConfig;
import com.customreport.common.contract.ReportColumnDictConfigService;
import com.customreport.infra.exec.ColumnMeta;
import com.customreport.infra.exec.ExecutionResult;
import com.customreport.module.columndict.entity.ReportColumnDict;
import com.customreport.module.columndict.mapper.ReportColumnDictMapper;
import com.customreport.module.dynamicdict.entity.DynamicDict;
import com.customreport.module.dynamicdict.service.DynamicDictService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 报表结果列转换服务
 * 支持：字典值映射（1→男）、日期格式化（yyyy-MM-dd HH:mm:ss）
 *
 * 性能优化：字典映射一次性加载到 Map，逐行 O(1) 查找，不逐行调 getLabelByValue。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReportColumnDictService implements ColumnDictionaryService, ReportColumnDictConfigService {

    private final ReportColumnDictMapper mapper;
    private final DynamicDictService dictService;
    private final ObjectMapper objectMapper;

    @Override
    public List<ReportColumnDictConfig> listConfigs(Long reportId) {
        return mapper.selectByReportId(reportId).stream()
                .map(config -> new ReportColumnDictConfig(config.getId(), config.getReportId(),
                        config.getColumnName(), config.getDictCode(), config.getDateFormat(), config.getSortOrder()))
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    public void replaceConfigs(Long reportId, List<ReportColumnDictConfig> configs) {
        mapper.deleteByReportId(reportId);
        if (configs == null) return;

        int order = 0;
        for (ReportColumnDictConfig config : configs) {
            if (config.columnName() == null || config.columnName().isBlank()) continue;
            if (config.dictCode() == null && config.dateFormat() == null) continue;

            ReportColumnDict entity = new ReportColumnDict();
            entity.setReportId(reportId);
            entity.setColumnName(config.columnName());
            entity.setDictCode(config.dictCode());
            entity.setDateFormat(config.dateFormat());
            entity.setSortOrder(order++);
            mapper.insert(entity);
        }
    }

    /**
     * 对执行结果逐列应用转换（字典映射 + 日期格式化）
     */
    public void applyTransforms(Long reportId, ExecutionResult result) {
        List<ReportColumnDict> configs = mapper.selectByReportId(reportId);
        if (configs.isEmpty()) return;

        List<ColumnMeta> cols = result.getColumns();
        List<List<Object>> rows = result.getRows();
        if (cols == null || rows == null || rows.isEmpty()) return;

        // 列名 → 列下标
        Map<String, Integer> colIndex = new HashMap<>();
        for (int i = 0; i < cols.size(); i++) {
            colIndex.put(cols.get(i).getKey(), i);
        }

        for (ReportColumnDict cfg : configs) {
            Integer idx = colIndex.get(cfg.getColumnName());
            if (idx == null) {
                log.debug("列转换跳过: 结果中无此列 {}", cfg.getColumnName());
                continue;
            }

            // 字典映射：一次性加载字典选项到 Map，逐行 O(1) 查找
            if (cfg.getDictCode() != null && !cfg.getDictCode().isBlank()) {
                Map<String, String> valueLabelMap = loadDictMap(cfg.getDictCode());
                if (valueLabelMap != null && !valueLabelMap.isEmpty()) {
                    for (List<Object> row : rows) {
                        Object val = row.get(idx);
                        if (val == null) continue;
                        String label = valueLabelMap.get(val.toString());
                        if (label != null) row.set(idx, label);
                    }
                }
            }

            // 日期格式化
            if (cfg.getDateFormat() != null && !cfg.getDateFormat().isBlank()) {
                DateTimeFormatter fmt = DateTimeFormatter.ofPattern(cfg.getDateFormat());
                for (List<Object> row : rows) {
                    Object val = row.get(idx);
                    if (val == null) continue;
                    try {
                        String formatted = null;
                        if (val instanceof LocalDateTime ldt) {
                            formatted = ldt.format(fmt);
                        } else if (val instanceof LocalDate ld) {
                            formatted = ld.format(fmt);
                        } else if (val instanceof java.sql.Timestamp ts) {
                            formatted = ts.toLocalDateTime().format(fmt);
                        } else if (val instanceof java.sql.Date d) {
                            formatted = d.toLocalDate().format(fmt);
                        } else if (val instanceof String s) {
                            try { formatted = LocalDateTime.parse(s).format(fmt); }
                            catch (Exception e1) {
                                try { formatted = LocalDate.parse(s).format(fmt); }
                                catch (Exception e2) { /* 跳过 */ }
                            }
                        }
                        if (formatted != null) row.set(idx, formatted);
                    } catch (Exception e) {
                        log.debug("日期格式化失败 column={} value={}", cfg.getColumnName(), val);
                    }
                }
            }
        }
    }

    /**
     * 预构建报表的字典值映射（列名 → {原始值 → 显示值}）
     * 供导出流式处理使用，避免逐行调用 getLabelByValue
     */
    public Map<String, Map<String, String>> buildDictValueMaps(Long reportId) {
        List<ReportColumnDict> configs = mapper.selectByReportId(reportId);
        if (configs.isEmpty()) return Map.of();
        Map<String, Map<String, String>> result = new HashMap<>();
        for (ReportColumnDict cfg : configs) {
            if (cfg.getDictCode() != null && !cfg.getDictCode().isBlank()) {
                Map<String, String> valueLabelMap = loadDictMap(cfg.getDictCode());
                if (valueLabelMap != null && !valueLabelMap.isEmpty()) {
                    result.put(cfg.getColumnName(), valueLabelMap);
                }
            }
        }
        return result;
    }

    /**
     * 将字典加载为 value→label 的 Map（支持 manual / SQL 模式）
     */
    public Map<String, String> loadDictMap(String dictCode) {
        try {
            DynamicDict d = dictService.getByCode(dictCode);
            if (d == null || d.getStatus() == null || d.getStatus() != 1) return null;

            List<Map<String, Object>> options = null;
            if ("manual".equals(d.getSourceType())) {
                // 手动模式：解析 manual_options JSON
                if (d.getManualOptions() == null || d.getManualOptions().isBlank()) return null;
                options = objectMapper.readValue(d.getManualOptions(),
                    new TypeReference<List<Map<String, Object>>>() {});
            } else if ("sql".equals(d.getSourceType())) {
                // SQL 模式：执行 SQL 获取选项
                Object raw = dictService.loadOptions(dictCode, null, null);
                if (raw instanceof List<?>) {
                    @SuppressWarnings("unchecked")
                    List<Map<String, Object>> list = (List<Map<String, Object>>) raw;
                    options = list;
                }
            } else {
                // API 模式暂不支持
                log.debug("字典映射跳过: API 模式不支持 code={}", dictCode);
                return null;
            }

            if (options == null || options.isEmpty()) return null;

            // 手动模式固定用 value/label；SQL 模式从结果集探测
            final String[] keys = resolveDictKeys(d, options);
            final String idKey = keys[0];
            final String labelKey = keys[1];
            Map<String, String> result = new java.util.LinkedHashMap<>();
            for (Map<String, Object> o : options) {
                Object idVal = o.get(idKey);
                Object labelVal = o.get(labelKey);
                if (idVal != null && labelVal != null) {
                    result.putIfAbsent(String.valueOf(idVal), String.valueOf(labelVal));
                }
            }
            return result;
        } catch (Exception e) {
            log.warn("加载字典映射失败 code={}: {}", dictCode, e.getMessage());
            return null;
        }
    }

    /**
     * 自定义筛选反查: 把筛选值从"显示值(label)"映射回"存储值(value)"。
     *
     * <p>背景: 结果集展示前经 applyTransforms 做了字典映射 (库里存 '1', 页面显示 "男")。
     * 用户按显示值筛选 ("性别 = 女"), 但下推到 SQL 必须用存储值 ('2') 才能命中。
     *
     * <p>规则: value 精确等于该列字典的某个 label -> 返回对应存储值;
     * 否则原样返回 (用户可能直接输入原始存储值, 如 "2")。
     * 列未配置字典 / 字典加载失败 -> 原样返回, 不影响主流程。
     */
    public String toStorageValue(Long reportId, String columnName, String value) {
        try {
            if (value == null || value.isEmpty() || columnName == null) return value;
            List<ReportColumnDict> configs = mapper.selectByReportId(reportId);
            if (configs.isEmpty()) return value;
            for (ReportColumnDict cfg : configs) {
                if (!columnName.equals(cfg.getColumnName())) continue;
                if (cfg.getDictCode() == null || cfg.getDictCode().isBlank()) return value;
                Map<String, String> valueLabelMap = loadDictMap(cfg.getDictCode());
                if (valueLabelMap == null || valueLabelMap.isEmpty()) return value;
                for (Map.Entry<String, String> e : valueLabelMap.entrySet()) {
                    if (value.equals(e.getValue())) return e.getKey();
                }
                return value; // 精确 label 未命中 -> 按原始存储值处理
            }
            return value;
        } catch (Exception e) {
            log.debug("筛选值字典反查失败(不影响执行): reportId={}, col={}, {}", reportId, columnName, e.getMessage());
            return value;
        }
    }

    /**
     * 解析字典的 id/label 列名
     */
    private static String[] resolveDictKeys(DynamicDict d, List<Map<String, Object>> options) {
        if ("manual".equals(d.getSourceType())) {
            return new String[]{"value", "label"};
        }
        if (options != null && !options.isEmpty()) {
            Map<String, Object> first = options.get(0);
            String idKey = findKey(first, "value", "id");
            String labelKey = findKey(first, "label", "name");
            if (idKey != null && labelKey != null) return new String[]{idKey, labelKey};
            String[] keys = first.keySet().toArray(new String[0]);
            return new String[]{
                keys.length > 0 ? keys[0] : "value",
                keys.length > 1 ? keys[1] : "label"
            };
        }
        return new String[]{
            d.getTreeIdCol() == null ? "value" : d.getTreeIdCol(),
            d.getTreeLabelCol() == null ? "label" : d.getTreeLabelCol()
        };
    }

    /**
     * 在 Map 中大小写不敏感地查找第一个匹配的 key
     * 按 candidates 优先级顺序匹配
     */
    private static String findKey(Map<String, Object> map, String... candidates) {
        for (String c : candidates) {
            for (String key : map.keySet()) {
                if (key.equalsIgnoreCase(c)) return key;
            }
        }
        return null;
    }
}
