/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.cellstyle.service;

import com.customreport.common.contract.ReportStyleService;
import com.customreport.common.contract.StyleEvaluationRule;
import com.customreport.infra.exec.ColumnMeta;
import com.customreport.infra.expr.ExprEvaluator;
import com.customreport.infra.expr.ExprException;
import com.customreport.infra.expr.ExprJson;
import com.customreport.infra.expr.ExprNode;
import com.customreport.module.cellstyle.mapper.StyleRuleLookupMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 条件样式引擎（设计决策 1：单后端引擎，前端零求值）。
 * <p>
 * 输入是【已脱敏、已列字典翻译的显示值】（接入点位于 applyMasks/applyTransforms 之后）。
 * 产出稀疏列式元数据：styleDefs 去重 + cellStyles {列key → [[行下标, defIdx], ...]}。
 * 规则按 mapper 序（priority 升序）首命中短路；单条规则解析/求值异常只跳过该规则，永不断执行。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StyleEngine implements ReportStyleService {

    private final StyleRuleLookupMapper mapper;

    private static final ObjectMapper JSON = new ObjectMapper();

    /** 求值结果元数据，随 ExecuteResponse/ExecutionResult 下发 */
    /** 已编译规则（AST 只在每次评估开始时解析一次，不逐行解析） */
    private record CompiledRule(ExprNode ast, String styleJson) {}

    /** DB 路径：加载启用规则后委托 */
    public ReportStyleService.StyleMeta evaluate(Long reportId, List<ColumnMeta> columns, List<List<Object>> rows) {
        List<StyleEvaluationRule> rules = mapper.selectByReportId(reportId);
        if (rules == null || rules.isEmpty()) return null;
        List<StyleEvaluationRule> enabled = rules.stream()
                .filter(r -> !Boolean.FALSE.equals(r.enabled()))
                .toList();
        return evaluateRules(enabled, columns, rows);
    }

    /** 试算路径：直接给规则（不落库），复用同一求值逻辑 */
    public ReportStyleService.StyleMeta evaluateRules(List<StyleEvaluationRule> rules, List<ColumnMeta> columns,
                                                       List<List<Object>> rows) {
        if (rules == null || rules.isEmpty() || rows == null || rows.isEmpty()
                || columns == null || columns.isEmpty()) {
            return null;
        }

        // 列 key → 下标
        Map<String, Integer> colIdx = new HashMap<>();
        for (int i = 0; i < columns.size(); i++) {
            colIdx.put(columns.get(i).getKey(), i);
        }

        // 按目标列分组（保持 priority 输入序），预解析 AST
        Map<String, List<CompiledRule>> byColumn = new LinkedHashMap<>();
        Map<String, Integer> styleDefIndex = new LinkedHashMap<>(); // styleJson → defIdx（去重）
        List<JsonNode> styleDefs = new ArrayList<>();

        for (StyleEvaluationRule rule : rules) {
            if (rule.targetColumn() == null || !colIdx.containsKey(rule.targetColumn())) {
                log.debug("条件样式跳过: 结果中无目标列 {}", rule.targetColumn());
                continue;
            }
            ExprNode ast;
            try {
                ast = ExprJson.read(rule.conditionJson());
            } catch (ExprException e) {
                log.warn("条件样式规则 {} 条件非法, 跳过: {}", rule.id(), e.getMessage());
                continue;
            }
            JsonNode styleNode;
            try {
                styleNode = JSON.readTree(rule.styleJson());
            } catch (Exception e) {
                log.warn("条件样式规则 {} 样式非法, 跳过: {}", rule.id(), e.getMessage());
                continue;
            }
            styleDefIndex.computeIfAbsent(rule.styleJson(), k -> {
                styleDefs.add(styleNode);
                return styleDefs.size() - 1;
            });
            byColumn.computeIfAbsent(rule.targetColumn(), k -> new ArrayList<>())
                    .add(new CompiledRule(ast, rule.styleJson()));
        }
        if (byColumn.isEmpty()) return null;

        // 逐行逐列首命中短路（复用可变 Map 避免每行分配）
        Map<String, List<int[]>> cells = new LinkedHashMap<>();
        Map<String, Object> rowView = new HashMap<>(columns.size());
        for (int r = 0; r < rows.size(); r++) {
            List<Object> row = rows.get(r);
            buildRowView(rowView, columns, row);
            for (Map.Entry<String, List<CompiledRule>> entry : byColumn.entrySet()) {
                for (CompiledRule rule : entry.getValue()) {
                    int defIdx = styleDefIndex.get(rule.styleJson());
                    try {
                        if (ExprEvaluator.hits(rule.ast(), rowView)) {
                            cells.computeIfAbsent(entry.getKey(), k -> new ArrayList<>())
                                    .add(new int[]{r, defIdx});
                            break; // 首命中
                        }
                    } catch (Exception e) {
                        // 求值兜底: 单规则异常不影响该行其余规则与整体执行
                        log.warn("条件样式求值异常, 该规则本行不命中: {}", e.getMessage());
                    }
                }
            }
        }

        if (cells.isEmpty()) return null;
        return new ReportStyleService.StyleMeta(styleDefs, cells);
    }

    private void buildRowView(Map<String, Object> rowView, List<ColumnMeta> columns, List<Object> row) {
        rowView.clear();
        for (int c = 0; c < columns.size(); c++) {
            rowView.put(columns.get(c).getKey(), c < row.size() ? row.get(c) : null);
        }
    }
}
