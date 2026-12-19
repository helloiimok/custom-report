/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dataset.controller;

import com.customreport.common.PageResult;
import com.customreport.common.R;
import com.customreport.module.dataset.dto.MetricSaveRequest;
import com.customreport.module.dataset.dto.MetricVO;
import com.customreport.module.dataset.service.MetricService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/metrics")
@RequiredArgsConstructor
@Tag(name = "Metric 管理", description = "Dataset 公共指标定义管理")
public class MetricController {

    private final MetricService service;

    @GetMapping
    @Operation(summary = "分页查询 Metric")
    public R<PageResult<MetricVO>> page(
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "20") long pageSize,
            @RequestParam(required = false) Long datasetId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer status) {
        return R.ok(service.page(pageNum, pageSize, datasetId, keyword, status));
    }

    @GetMapping("/{id}")
    @Operation(summary = "获取 Metric 详情")
    public R<MetricVO> get(@PathVariable Long id) {
        return R.ok(service.get(id));
    }

    @PostMapping
    @Operation(summary = "创建 Metric")
    public R<Long> create(@RequestBody MetricSaveRequest request) {
        return R.ok(service.create(request));
    }

    @PutMapping("/{id}")
    @Operation(summary = "更新 Metric")
    public R<Void> update(@PathVariable Long id, @RequestBody MetricSaveRequest request) {
        service.update(id, request);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "删除 Metric")
    public R<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return R.ok();
    }
}
