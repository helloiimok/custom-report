/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.composite;

import com.customreport.common.BizException;
import com.customreport.common.contract.CompositeReportQueryService;
import com.customreport.common.contract.CompositeSubReportRef;
import com.customreport.module.composite.dto.CompositeExecuteRequest;
import com.customreport.module.composite.dto.CompareChartRequest;
import com.customreport.module.composite.dto.CompareChartResult;
import com.customreport.module.composite.dto.SubReportRef;
import com.customreport.module.composite.dto.SubReportResult;
import com.customreport.module.composite.entity.CompositeReportItem;
import com.customreport.module.composite.mapper.CompositeReportItemMapper;
import com.customreport.module.report.dto.ExecuteRequest;
import com.customreport.module.report.dto.ExecuteResponse;
import com.customreport.module.report.entity.ReportDefinition;
import com.customreport.module.report.entity.ReportParam;
import com.customreport.module.report.mapper.ReportDefinitionMapper;
import com.customreport.module.report.mapper.ReportParamMapper;
import com.customreport.module.report.ReportService;
import com.customreport.infra.exec.ColumnMeta;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
public class CompositeReportService implements CompositeReportQueryService {

    private final CompositeReportItemMapper itemMapper;
    private final ReportDefinitionMapper defMapper;
    private final ReportParamMapper paramMapper;
    private final ReportService reportService;

    public CompositeReportService(CompositeReportItemMapper itemMapper,
                                  ReportDefinitionMapper defMapper,
                                  ReportParamMapper paramMapper,
                                  @Lazy ReportService reportService) {
        this.itemMapper = itemMapper;
        this.defMapper = defMapper;
        this.paramMapper = paramMapper;
        this.reportService = reportService;
    }

    public List<SubReportRef> listSubReports(Long compositeId) {
        ReportDefinition composite = defMapper.selectById(compositeId);
        if (composite == null) throw new BizException("报表不存在: " + compositeId);
        if (!Boolean.TRUE.equals(composite.getIsComposite())) throw new BizException("非合订报表: " + compositeId);
        return toRefs(itemMapper.selectByCompositeId(compositeId));
    }

    @Override
    public List<CompositeSubReportRef> listSubReportRefs(Long compositeId) {
        return listSubReports(compositeId).stream().map(this::toContractRef).toList();
    }

    @Transactional
    public List<SubReportRef> setSubReports(Long compositeId, List<Long> subReportIds) {
        ReportDefinition composite = defMapper.selectById(compositeId);
        if (composite == null) throw new BizException("报表不存在: " + compositeId);
        if (!Boolean.TRUE.equals(composite.getIsComposite())) throw new BizException("非合订报表: " + compositeId);
        if (subReportIds == null) subReportIds = Collections.emptyList();
        Set<Long> seen = new HashSet<>();
        List<Long> ordered = new ArrayList<>();
        for (Long id : subReportIds) {
            if (id != null && seen.add(id)) ordered.add(id);
        }
        if (!ordered.isEmpty()) {
            List<ReportDefinition> subs = defMapper.selectBatchIds(ordered);
            if (subs.size() != ordered.size()) throw new BizException("部分子报表不存在");
            for (ReportDefinition d : subs) {
                if (Boolean.TRUE.equals(d.getIsComposite())) throw new BizException("子报表不能是合订报表: " + d.getId());
                if (d.getId().equals(compositeId)) throw new BizException("子报表不能是自身");
            }
        }
        itemMapper.deleteByCompositeId(compositeId);
        int order = 0;
        for (Long subId : ordered) {
            CompositeReportItem it = new CompositeReportItem();
            it.setCompositeReportId(compositeId);
            it.setSubReportId(subId);
            it.setSortOrder(order++);
            itemMapper.insert(it);
        }
        return toRefs(itemMapper.selectByCompositeId(compositeId));
    }

    @Override
    public List<CompositeSubReportRef> replaceSubReportRefs(Long compositeId, List<Long> subReportIds) {
        return setSubReports(compositeId, subReportIds).stream().map(this::toContractRef).toList();
    }

    private CompositeSubReportRef toContractRef(SubReportRef ref) {
        return new CompositeSubReportRef(ref.getId(), ref.getSubReportId(), ref.getSubReportName(),
                ref.getSubReportCode(), ref.getSortOrder());
    }

    public List<CompositeReportItem> listItems(Long compositeId) {
        return itemMapper.selectByCompositeId(compositeId);
    }

    public List<SubReportRef> toRefs(List<CompositeReportItem> items) {
        if (items == null || items.isEmpty()) return Collections.emptyList();
        List<Long> subIds = items.stream().map(CompositeReportItem::getSubReportId).collect(Collectors.toList());
        Map<Long, ReportDefinition> defMap = defMapper.selectBatchIds(subIds).stream()
            .collect(Collectors.toMap(ReportDefinition::getId, d -> d));
        return items.stream().map(it -> {
            ReportDefinition d = defMap.get(it.getSubReportId());
            SubReportRef r = new SubReportRef();
            r.setId(it.getId());
            r.setSubReportId(it.getSubReportId());
            r.setSortOrder(it.getSortOrder());
            if (d != null) {
                r.setSubReportName(d.getName());
                r.setSubReportCode(d.getCode());
            }
            return r;
        }).collect(Collectors.toList());
    }

    // ===== M10: 组合执行 =====

    /**
     * 合并所有子报表的参数定义 (同名列合并, 保持首次出现的 label/dictCode)
     */
    public List<ReportParam> mergeParams(Long compositeId) {
        List<SubReportRef> subs = listSubReports(compositeId);
        if (subs.isEmpty()) return Collections.emptyList();
        Map<String, ReportParam> merged = new LinkedHashMap<>();
        for (SubReportRef sub : subs) {
            List<ReportParam> params = paramMapper.selectByReportId(sub.getSubReportId());
            for (ReportParam p : params) {
                if (!merged.containsKey(p.getParamName())) {
                    merged.put(p.getParamName(), p);
                }
            }
        }
        return new ArrayList<>(merged.values());
    }

    /**
     * 执行单个子报表
     */
    public SubReportResult executeSub(Long compositeId, Long subReportId, CompositeExecuteRequest req, String ip, String userAgent) {
        List<SubReportRef> subs = listSubReports(compositeId);
        SubReportRef target = subs.stream().filter(s -> s.getSubReportId().equals(subReportId)).findFirst()
            .orElseThrow(() -> new BizException("子报表不属于此合订报表: " + subReportId));

        ExecuteRequest execReq = new ExecuteRequest();
        execReq.setParams(req.getParams() != null ? req.getParams() : new HashMap<>());
        execReq.setMaxRows(req.getMaxRows());
        execReq.setTimeoutSec(req.getTimeoutSec());

        try {
            ExecuteResponse resp = reportService.execute(subReportId, execReq, ip, userAgent);
            return SubReportResult.ok(subReportId, target.getSubReportName(), target.getSubReportCode(), resp);
        } catch (BizException e) {
            log.warn("子报表执行失败 compositeId={}, subReportId={}, error={}", compositeId, subReportId, e.getMessage());
            return SubReportResult.fail(subReportId, target.getSubReportName(), target.getSubReportCode(), e.getMessage());
        }
    }

    /**
     * 执行全部子报表
     */
    public List<SubReportResult> executeAll(Long compositeId, CompositeExecuteRequest req, String ip, String userAgent) {
        List<SubReportRef> subs = listSubReports(compositeId);
        List<SubReportResult> results = new ArrayList<>();
        for (SubReportRef sub : subs) {
            results.add(executeSub(compositeId, sub.getSubReportId(), req, ip, userAgent));
        }
        return results;
    }

    // ===== M13: 跨子报表对比图表 =====

    public CompareChartResult compareChart(Long compositeId, CompareChartRequest req, String ip, String userAgent) {
        CompositeExecuteRequest execReq = new CompositeExecuteRequest();
        execReq.setParams(req.getParams() != null ? req.getParams() : new HashMap<>());
        List<SubReportResult> results = executeAll(compositeId, execReq, ip, userAgent);

        String xColumn = req.getXColumn();
        String yColumn = req.getYColumn();
        String aggregation = req.getAggregation() != null ? req.getAggregation() : "sum";

        Map<String, Map<String, Object>> aggregated = new LinkedHashMap<>();
        Set<String> allXValues = new TreeSet<>();
        List<ColumnMeta> columns = null;

        for (SubReportResult result : results) {
            if (!result.isSuccess()) continue;
            ExecuteResponse data = result.getData();
            if (data == null) continue;

            if (columns == null) {
                columns = data.getColumns().stream()
                    .filter(c -> c.getKey().equals(xColumn) || c.getKey().equals(yColumn))
                    .collect(Collectors.toList());
            }

            Map<String, Object> agg = aggregateByX(data, xColumn, yColumn, aggregation);
            aggregated.put(result.getSubReportName(), agg);
            allXValues.addAll(agg.keySet());
        }

        List<String> xLabels = new ArrayList<>(allXValues);
        List<CompareChartResult.ChartSeries> series = new ArrayList<>();

        for (SubReportResult result : results) {
            if (!result.isSuccess()) continue;
            Map<String, Object> agg = aggregated.get(result.getSubReportName());
            if (agg == null) continue;

            List<Object> seriesData = xLabels.stream()
                .map(x -> agg.getOrDefault(x, 0))
                .collect(Collectors.toList());

            CompareChartResult.ChartSeries s = new CompareChartResult.ChartSeries();
            s.setName(result.getSubReportName());
            s.setCode(result.getSubReportCode());
            s.setData(seriesData);
            series.add(s);
        }

        CompareChartResult res = new CompareChartResult();
        res.setXLabels(xLabels);
        res.setSeries(series);
        res.setColumns(columns);
        res.setAggregation(aggregation);
        res.setChartType(req.getChartType() != null ? req.getChartType() : "bar");
        return res;
    }

    private Map<String, Object> aggregateByX(ExecuteResponse data, String xColumn, String yColumn, String aggregation) {
        Map<String, Object> result = new LinkedHashMap<>();

        int xIdx = -1, yIdx = -1;
        List<ColumnMeta> cols = data.getColumns();
        log.info("【对比图表】列信息: {}, xColumn={}, yColumn={}", cols, xColumn, yColumn);
        for (int i = 0; i < cols.size(); i++) {
            if (cols.get(i).getKey().equals(xColumn)) xIdx = i;
            if (cols.get(i).getKey().equals(yColumn)) yIdx = i;
        }

        log.info("【对比图表】xIdx={}, yIdx={}, rows={}", xIdx, yIdx, data.getRows() != null ? data.getRows().size() : 0);
        if (xIdx < 0 || yIdx < 0) return result;

        Map<String, List<Object>> groups = new LinkedHashMap<>();
        for (List<Object> row : data.getRows()) {
            String xValue = String.valueOf(row.get(xIdx));
            groups.computeIfAbsent(xValue, k -> new ArrayList<>()).add(row.get(yIdx));
        }

        for (Map.Entry<String, List<Object>> entry : groups.entrySet()) {
            result.put(entry.getKey(), computeAggregation(entry.getValue(), aggregation));
        }
        log.info("【对比图表】聚合结果: {}", result);
        return result;
    }

    private Object computeAggregation(List<Object> values, String aggregation) {
        List<Number> nums = values.stream()
            .filter(v -> v != null)
            .map(v -> {
                if (v instanceof Number) return (Number) v;
                try { return Double.parseDouble(String.valueOf(v)); } catch (Exception e) { return null; }
            })
            .filter(v -> v != null)
            .collect(Collectors.toList());

        if (nums.isEmpty()) return 0;

        return switch (aggregation.toLowerCase()) {
            case "count" -> nums.size();
            case "sum" -> nums.stream().mapToDouble(Number::doubleValue).sum();
            case "avg" -> nums.stream().mapToDouble(Number::doubleValue).average().orElse(0);
            case "max" -> nums.stream().mapToDouble(Number::doubleValue).max().orElse(0);
            case "min" -> nums.stream().mapToDouble(Number::doubleValue).min().orElse(0);
            default -> nums.stream().mapToDouble(Number::doubleValue).sum();
        };
    }
}
