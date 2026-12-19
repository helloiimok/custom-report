/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dataset.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.customreport.common.BizException;
import com.customreport.common.PageResult;
import com.customreport.module.dataset.dto.MetricSaveRequest;
import com.customreport.module.dataset.dto.MetricVO;
import com.customreport.module.dataset.entity.ReportDataset;
import com.customreport.module.dataset.entity.ReportMetric;
import com.customreport.module.dataset.mapper.ReportDatasetMapper;
import com.customreport.module.dataset.mapper.ReportMetricMapper;
import com.customreport.module.permission.service.PermissionService;
import com.customreport.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class MetricService {

    private static final int MAX_PAGE_SIZE = 200;
    private static final int MAX_NAME_LENGTH = 100;
    private static final int MAX_CODE_LENGTH = 100;
    private static final int MAX_EXPRESSION_LENGTH = 500;
    private static final Set<String> AGGREGATIONS = Set.of("sum", "count", "avg", "min", "max", "none");
    private static final Set<String> FUNCTIONS = Set.of("sum", "count", "avg", "min", "max", "coalesce", "round");
    private static final Pattern FUNCTION_PATTERN = Pattern.compile("(?i)\\b([A-Za-z_][A-Za-z0-9_]*)\\s*\\(");
    private static final Pattern SAFE_EXPRESSION = Pattern.compile("[A-Za-z0-9_\\u4e00-\\u9fff\\s+*/%.,()\\-]+")
        ;

    private final ReportMetricMapper metricMapper;
    private final ReportDatasetMapper datasetMapper;
    private final PermissionService permissionService;

    public PageResult<MetricVO> page(long pageNum, long pageSize, Long datasetId, String keyword, Integer status) {
        validatePage(pageNum, pageSize);
        if (status != null && status != 0 && status != 1) {
            throw new BizException(400, "status 只支持 0 或 1");
        }
        Page<ReportMetric> page = Page.of(pageNum, pageSize);
        LambdaQueryWrapper<ReportMetric> query = new LambdaQueryWrapper<>();
        if (!permissionService.isSuperAdmin()) query.eq(ReportMetric::getOwnerId, currentUserId());
        if (datasetId != null) query.eq(ReportMetric::getDatasetId, datasetId);
        if (keyword != null && !keyword.isBlank()) {
            query.and(w -> w.like(ReportMetric::getName, keyword).or().like(ReportMetric::getCode, keyword));
        }
        if (status != null) query.eq(ReportMetric::getStatus, status);
        query.orderByDesc(ReportMetric::getUpdatedAt).orderByDesc(ReportMetric::getId);
        Page<ReportMetric> result = metricMapper.selectPage(page, query);
        return new PageResult<>(result.getRecords().stream().map(this::toVO).toList(),
            result.getTotal(), pageNum, pageSize);
    }

    public MetricVO get(Long id) {
        ReportMetric metric = getMetric(id);
        ensureCanView(metric);
        return toVO(metric);
    }

    @Transactional
    public Long create(MetricSaveRequest request) {
        validateRequest(request);
        ReportDataset dataset = getDataset(request.getDatasetId());
        ensureCanViewDataset(dataset);
        Long ownerId = currentUserId();
        ensureCodeAvailable(request.getCode(), null);
        LocalDateTime now = LocalDateTime.now();
        ReportMetric metric = new ReportMetric();
        apply(metric, request, ownerId, now);
        metric.setVersionNo(1);
        metric.setCreatedAt(now);
        metric.setUpdatedAt(now);
        metricMapper.insert(metric);
        return metric.getId();
    }

    @Transactional
    public void update(Long id, MetricSaveRequest request) {
        validateRequest(request);
        ReportMetric metric = getMetric(id);
        ensureCanManage(metric);
        ReportDataset dataset = getDataset(request.getDatasetId());
        ensureCanViewDataset(dataset);
        ensureCodeAvailable(request.getCode(), id);
        metric.setDatasetId(request.getDatasetId());
        metric.setName(request.getName().trim());
        metric.setCode(request.getCode().trim());
        metric.setExpression(request.getExpression().trim());
        metric.setAggregation(normalizeAggregation(request.getAggregation()));
        metric.setFormatPattern(request.getFormatPattern());
        metric.setDescription(request.getDescription());
        metric.setStatus(request.getStatus() == null ? metric.getStatus() : request.getStatus());
        metric.setVersionNo(metric.getVersionNo() == null ? 1 : metric.getVersionNo() + 1);
        metric.setUpdatedAt(LocalDateTime.now());
        metricMapper.updateById(metric);
    }

    @Transactional
    public void delete(Long id) {
        ReportMetric metric = getMetric(id);
        ensureCanManage(metric);
        metricMapper.deleteById(id);
    }

    private void validateRequest(MetricSaveRequest request) {
        if (request == null) throw new BizException(400, "Metric 请求不能为空");
        if (request.getDatasetId() == null) throw new BizException(400, "Metric 必须绑定 Dataset");
        if (request.getName() == null || request.getName().isBlank()) {
            throw new BizException(400, "Metric 名称不能为空");
        }
        if (request.getCode() == null || request.getCode().isBlank()) {
            throw new BizException(400, "Metric 编码不能为空");
        }
        if (!request.getCode().trim().matches("[A-Za-z][A-Za-z0-9_-]*")) {
            throw new BizException(400, "Metric 编码须以字母开头，只能包含字母、数字、下划线和连字符");
        }
        if (request.getName().trim().length() > MAX_NAME_LENGTH) {
            throw new BizException(400, "Metric 名称长度不能超过 " + MAX_NAME_LENGTH);
        }
        if (request.getCode().trim().length() > MAX_CODE_LENGTH) {
            throw new BizException(400, "Metric 编码长度不能超过 " + MAX_CODE_LENGTH);
        }
        if (request.getExpression() == null || request.getExpression().isBlank()) {
            throw new BizException(400, "Metric 表达式不能为空");
        }
        if (request.getExpression().trim().length() > MAX_EXPRESSION_LENGTH) {
            throw new BizException(400, "Metric 表达式长度不能超过 " + MAX_EXPRESSION_LENGTH);
        }
        validateExpression(request.getExpression());
        if (request.getAggregation() != null && !request.getAggregation().isBlank()
            && !AGGREGATIONS.contains(request.getAggregation().trim().toLowerCase(Locale.ROOT))) {
            throw new BizException(400, "不支持的 Metric 聚合方式: " + request.getAggregation());
        }
        if (request.getStatus() != null && request.getStatus() != 0 && request.getStatus() != 1) {
            throw new BizException(400, "status 只支持 0 或 1");
        }
    }

    private void validateExpression(String expression) {
        String value = expression.trim();
        if (!SAFE_EXPRESSION.matcher(value).matches()
            || value.contains(";") || value.contains("--") || value.contains("/*") || value.contains("*/")) {
            throw new BizException(400, "Metric 表达式包含不允许的字符或 SQL 片段");
        }
        int depth = 0;
        for (char c : value.toCharArray()) {
            if (c == '(') depth++;
            if (c == ')' && --depth < 0) throw new BizException(400, "Metric 表达式括号不匹配");
        }
        if (depth != 0) throw new BizException(400, "Metric 表达式括号不匹配");
        Matcher matcher = FUNCTION_PATTERN.matcher(value);
        while (matcher.find()) {
            String function = matcher.group(1).toLowerCase(Locale.ROOT);
            if (!FUNCTIONS.contains(function)) {
                throw new BizException(400, "Metric 表达式不允许函数: " + matcher.group(1));
            }
        }
    }

    private void apply(ReportMetric metric, MetricSaveRequest request, Long ownerId, LocalDateTime now) {
        metric.setDatasetId(request.getDatasetId());
        metric.setName(request.getName().trim());
        metric.setCode(request.getCode().trim());
        metric.setExpression(request.getExpression().trim());
        metric.setAggregation(normalizeAggregation(request.getAggregation()));
        metric.setFormatPattern(request.getFormatPattern());
        metric.setDescription(request.getDescription());
        metric.setOwnerId(ownerId);
        metric.setStatus(request.getStatus() == null ? 1 : request.getStatus());
    }

    private String normalizeAggregation(String aggregation) {
        return aggregation == null || aggregation.isBlank()
            ? "none" : aggregation.trim().toLowerCase(Locale.ROOT);
    }

    private MetricVO toVO(ReportMetric metric) {
        MetricVO vo = new MetricVO();
        BeanUtils.copyProperties(metric, vo);
        ReportDataset dataset = datasetMapper.selectById(metric.getDatasetId());
        if (dataset != null) vo.setDatasetName(dataset.getName());
        return vo;
    }

    private ReportMetric getMetric(Long id) {
        ReportMetric metric = metricMapper.selectById(id);
        if (metric == null) throw new BizException("Metric 不存在: " + id);
        return metric;
    }

    private ReportDataset getDataset(Long id) {
        ReportDataset dataset = datasetMapper.selectById(id);
        if (dataset == null) throw new BizException("Dataset 不存在: " + id);
        return dataset;
    }

    private void ensureCodeAvailable(String code, Long currentId) {
        ReportMetric existing = metricMapper.selectByCode(code.trim());
        if (existing != null && !existing.getId().equals(currentId)) {
            throw new BizException(409, "Metric 编码已存在: " + code);
        }
    }

    private void ensureCanView(ReportMetric metric) {
        if (permissionService.isSuperAdmin()) return;
        if (metric.getOwnerId() == null || !metric.getOwnerId().equals(currentUserId())) {
            throw new BizException(403, "无权查看此 Metric");
        }
    }

    private void ensureCanManage(ReportMetric metric) {
        if (permissionService.isSuperAdmin()) return;
        if (metric.getOwnerId() == null || !metric.getOwnerId().equals(currentUserId())) {
            throw new BizException(403, "仅 Metric 所有者或 SUPER_ADMIN 可操作");
        }
    }

    private void ensureCanViewDataset(ReportDataset dataset) {
        if (permissionService.isSuperAdmin()) return;
        if (dataset.getOwnerId() == null || !dataset.getOwnerId().equals(currentUserId())) {
            throw new BizException(403, "无权使用此 Dataset");
        }
    }

    private void validatePage(long pageNum, long pageSize) {
        if (pageNum < 1) throw new BizException(400, "pageNum 必须大于 0");
        if (pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new BizException(400, "pageSize 必须在 1 到 " + MAX_PAGE_SIZE + " 之间");
        }
    }

    private Long currentUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof LoginUser user) || user.getUserId() == null) {
            throw new BizException(401, "未登录");
        }
        return user.getUserId();
    }
}
