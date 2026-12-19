/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.chart.controller;

import com.customreport.common.BizException;
import com.customreport.common.R;
import com.customreport.module.chart.entity.ReportChartConfig;
import com.customreport.module.chart.mapper.ReportChartConfigMapper;
import com.customreport.module.report.entity.ReportDefinition;
import com.customreport.module.report.mapper.ReportDefinitionMapper;
import com.customreport.security.LoginUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 报表图表配置 API（ECharts 可视化）
 * <p>
 * GET    /api/reports/{reportId}/charts   - 列出报表的所有图表配置
 * POST   /api/reports/{reportId}/charts   - 新建图表配置
 * PUT    /api/charts/{id}                 - 更新图表配置
 * DELETE /api/charts/{id}                 - 删除图表配置
 */
@RestController
@RequiredArgsConstructor
@Tag(name = "报表图表配置", description = "报表 ECharts 可视化配置的 CRUD")
public class ReportChartController {

    private final ReportChartConfigMapper chartMapper;
    private final ReportDefinitionMapper reportMapper;

    @GetMapping("/api/reports/{reportId}/charts")
    @Operation(summary = "列出报表的图表配置", description = "查询指定报表的所有图表配置，按 sort_order 排序")
    public R<List<ReportChartConfig>> list(@PathVariable Long reportId) {
        return R.ok(chartMapper.selectByReportId(reportId));
    }

    @PostMapping("/api/reports/{reportId}/charts")
    @Operation(summary = "新建图表配置", description = "为指定报表创建一个新的图表配置")
    public R<Long> create(@PathVariable Long reportId, @RequestBody ReportChartConfig cfg) {
        ensureReportExists(reportId);
        validate(cfg);
        cfg.setId(null);
        cfg.setReportId(reportId);
        if (cfg.getSortOrder() == null) {
            cfg.setSortOrder((int) (System.currentTimeMillis() / 1000));
        }
        cfg.setCreatorId(currentUserId());
        cfg.setCreatedAt(LocalDateTime.now());
        cfg.setUpdatedAt(LocalDateTime.now());
        chartMapper.insert(cfg);
        return R.ok(cfg.getId());
    }

    @PutMapping("/api/charts/{id}")
    @Operation(summary = "更新图表配置", description = "更新指定 ID 的图表配置")
    public R<Void> update(@PathVariable Long id, @RequestBody ReportChartConfig cfg) {
        ReportChartConfig existing = chartMapper.selectById(id);
        if (existing == null) throw new BizException("图表配置不存在: " + id);
        validate(cfg);
        existing.setName(cfg.getName());
        existing.setChartType(cfg.getChartType());
        existing.setXColumn(cfg.getXColumn());
        existing.setYColumns(cfg.getYColumns());
        existing.setSeriesColumn(cfg.getSeriesColumn());
        existing.setStack(cfg.getStack());
        existing.setSmooth(cfg.getSmooth());
        existing.setAggregation(cfg.getAggregation());
        existing.setExtraConfig(cfg.getExtraConfig());
        if (cfg.getSortOrder() != null) existing.setSortOrder(cfg.getSortOrder());
        existing.setUpdatedAt(LocalDateTime.now());
        chartMapper.updateById(existing);
        return R.ok();
    }

    @DeleteMapping("/api/charts/{id}")
    @Operation(summary = "删除图表配置", description = "删除指定 ID 的图表配置")
    public R<Void> delete(@PathVariable Long id) {
        chartMapper.deleteById(id);
        return R.ok();
    }

    private void ensureReportExists(Long reportId) {
        ReportDefinition d = reportMapper.selectById(reportId);
        if (d == null) throw new BizException("报表不存在: " + reportId);
    }

    private void validate(ReportChartConfig cfg) {
        if (cfg.getName() == null || cfg.getName().isBlank()) {
            throw new BizException("图表名称不能为空");
        }
        if (cfg.getChartType() == null || cfg.getChartType().isBlank()) {
            throw new BizException("图表类型不能为空");
        }
        String type = cfg.getChartType().toLowerCase();
        if (!List.of("bar", "line", "area", "pie", "scatter").contains(type)) {
            throw new BizException("不支持的图表类型: " + cfg.getChartType()
                + " (支持: bar/line/area/pie/scatter)");
        }
    }

    private Long currentUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) return null;
        Object p = auth.getPrincipal();
        return p instanceof LoginUser lu ? lu.getUserId() : null;
    }
}
