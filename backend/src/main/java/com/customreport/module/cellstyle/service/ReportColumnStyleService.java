/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.cellstyle.service;

import com.customreport.common.BizException;
import com.customreport.infra.exec.ColumnMeta;
import com.customreport.infra.expr.BandCompiler;
import com.customreport.infra.expr.ExprException;
import com.customreport.infra.expr.ExprJson;
import com.customreport.infra.expr.ExprNode;
import com.customreport.infra.expr.ExprParser;
import com.customreport.module.cellstyle.dto.CellStylePreviewRequest;
import com.customreport.module.cellstyle.dto.CellStyleValidateRequest;
import com.customreport.common.contract.StyleEvaluationRule;
import com.customreport.module.cellstyle.entity.ReportColumnStyle;
import com.customreport.module.cellstyle.mapper.ReportColumnStyleMapper;
import com.customreport.module.report.mapper.ReportDefinitionMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 条件样式规则 CRUD。条件/样式载荷在此只做"JSON 对象"级校验,
 * 语义级校验(表达式语法/AST 白名单)走 /validate 端点 (任务4.3), 求值端兜底不中断执行。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReportColumnStyleService {

    private final ReportColumnStyleMapper mapper;
    private final ReportDefinitionMapper defMapper;
    private final StyleEngine styleEngine;

    private static final ObjectMapper JSON = new ObjectMapper();

    /** 按 priority 升序返回 (mapper ORDER BY priority, id) */
    public List<ReportColumnStyle> list(Long reportId) {
        ensureReport(reportId);
        return mapper.selectByReportId(reportId);
    }

    @Transactional
    public ReportColumnStyle create(Long reportId, ReportColumnStyle req) {
        ensureReport(reportId);
        validate(req);

        ReportColumnStyle entity = new ReportColumnStyle();
        entity.setReportId(reportId);
        copyEditableFields(req, entity);

        // priority 缺省 = 现有最大 + 1 (追加到规则链末尾)
        if (req.getPriority() != null) {
            entity.setPriority(req.getPriority());
        } else {
            List<ReportColumnStyle> existing = mapper.selectByReportId(reportId);
            entity.setPriority(existing.isEmpty()
                    ? 0
                    : existing.get(existing.size() - 1).getPriority() + 1);
        }
        entity.setEnabled(req.getEnabled() == null || req.getEnabled());

        LocalDateTime now = LocalDateTime.now();
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        mapper.insert(entity);
        log.info("创建条件样式规则: reportId={}, id={}, column={}, priority={}",
                reportId, entity.getId(), entity.getTargetColumn(), entity.getPriority());
        return entity;
    }

    @Transactional
    public void update(Long reportId, Long styleId, ReportColumnStyle req) {
        ReportColumnStyle entity = loadOwned(reportId, styleId);
        validate(req);
        copyEditableFields(req, entity);
        if (req.getPriority() != null) entity.setPriority(req.getPriority());
        if (req.getEnabled() != null) entity.setEnabled(req.getEnabled());
        entity.setUpdatedAt(LocalDateTime.now());
        mapper.updateById(entity);
        log.info("更新条件样式规则: reportId={}, id={}", reportId, styleId);
    }

    @Transactional
    public void delete(Long reportId, Long styleId) {
        loadOwned(reportId, styleId);
        mapper.deleteById(styleId);
        log.info("删除条件样式规则: reportId={}, id={}", reportId, styleId);
    }

    // ===== 内部 =====

    private ReportColumnStyle loadOwned(Long reportId, Long styleId) {
        if (styleId == null) throw new BizException(400, "规则 ID 不能为空");
        ReportColumnStyle entity = mapper.selectById(styleId);
        if (entity == null || !reportId.equals(entity.getReportId())) {
            throw new BizException(404, "样式规则不存在: " + styleId);
        }
        return entity;
    }

    private void ensureReport(Long reportId) {
        if (reportId == null || defMapper.selectById(reportId) == null) {
            throw new BizException(404, "报表不存在: " + reportId);
        }
    }

    private void validate(ReportColumnStyle req) {
        if (req == null || req.getTargetColumn() == null || req.getTargetColumn().isBlank()) {
            throw new BizException(400, "目标列不能为空");
        }
        requireJsonObject(req.getConditionJson(), "条件");
        requireJsonObject(req.getStyleJson(), "样式");
    }

    /** 条件/样式必须是合法 JSON 对象 (AST 或 bands/expr 包装形态均可, 语义校验在 validate 端点) */
    private void requireJsonObject(String payload, String what) {
        if (payload == null || payload.isBlank()) {
            throw new BizException(400, what + "配置不能为空");
        }
        try {
            JsonNode node = JSON.readTree(payload);
            if (!node.isObject()) {
                throw new BizException(400, what + "必须是 JSON 对象");
            }
        } catch (JsonProcessingException e) {
            throw new BizException(400, what + "不是合法 JSON: " + e.getOriginalMessage());
        }
    }

    private void copyEditableFields(ReportColumnStyle req, ReportColumnStyle entity) {
        entity.setTargetColumn(req.getTargetColumn());
        entity.setConditionJson(req.getConditionJson());
        entity.setStyleJson(req.getStyleJson());
        entity.setDictCode(req.getDictCode());
    }

    // ===== 校验与试算 (任务4.3) =====

    /**
     * 语法校验：mode=expr 解析表达式文本；mode=band 编译单档区间。
     * 成功返回 {ast}；失败 BizException(400, 位置+原因, details{position})，不执行任何报表。
     */
    public Map<String, Object> validateCondition(CellStyleValidateRequest req) {
        if (req == null) throw new BizException(400, "请求不能为空");
        try {
            ExprNode ast;
            if ("band".equalsIgnoreCase(req.getMode())) {
                ast = BandCompiler.band(req.getField(), parseBound(req.getLow()), parseBound(req.getHigh()));
            } else {
                ast = ExprParser.parse(req.getText());
            }
            return Map.of("ok", true, "ast", ExprJson.write(ast));
        } catch (ExprException e) {
            Map<String, Object> details = new java.util.HashMap<>();
            details.put("position", e.getPosition());
            throw new BizException(400, e.getMessage(), details);
        }
    }

    /**
     * 样本行试算：以提交的规则 + 样本行跑同一引擎，返回 {styleDefs, cellStyles}
     */
    public Map<String, Object> preview(CellStylePreviewRequest req) {
        if (req == null || req.getColumns() == null || req.getRows() == null) {
            throw new BizException(400, "试算需要 columns 与 rows");
        }
        List<ColumnMeta> columns = new java.util.ArrayList<>();
        for (String c : req.getColumns()) columns.add(new ColumnMeta(c, c, null));

        List<StyleEvaluationRule> rules = req.getRules() == null ? List.of() : req.getRules().stream()
                .filter(r -> !Boolean.FALSE.equals(r.getEnabled()))
                .map(r -> new StyleEvaluationRule(r.getId(), r.getTargetColumn(), r.getConditionJson(),
                        r.getStyleJson(), r.getEnabled()))
                .toList();

        StyleEngine.StyleMeta meta = styleEngine.evaluateRules(rules, columns, req.getRows());
        Map<String, Object> out = new java.util.HashMap<>();
        out.put("styleDefs", meta == null ? List.of() : meta.styleDefs());
        out.put("cellStyles", meta == null ? Map.of() : meta.cells());
        return out;
    }

    private java.math.BigDecimal parseBound(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            return new java.math.BigDecimal(s.trim());
        } catch (NumberFormatException e) {
            throw new ExprException(-1, "分档边界不是合法数字: " + s);
        }
    }
}
