/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.composite.controller;

import com.customreport.common.R;
import com.customreport.module.composite.CompositeReportService;
import com.customreport.module.composite.dto.CompareChartRequest;
import com.customreport.module.composite.dto.CompareChartResult;
import com.customreport.infra.web.ClientIpResolver;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

@Slf4j
@RestController
@RequestMapping("/api/composite-reports")
@RequiredArgsConstructor
@Tag(name = "合订报表对比图表", description = "跨子报表数据对比可视化")
public class CompositeChartController {

    private final CompositeReportService compositeService;
    private final ClientIpResolver ipResolver;

    @PostMapping("/{id}/compare-chart")
    @Operation(summary = "获取跨子报表对比图表数据", description = "执行所有子报表，按配置的X/Y列聚合后返回对比图表数据")
    public R<CompareChartResult> compareChart(@PathVariable Long id,
                                               @RequestBody CompareChartRequest req,
                                               HttpServletRequest request) {
        log.info("【对比图表】收到请求: req={}, xColumn={}, yColumn={}, aggregation={}", 
            req, req.getXColumn(), req.getYColumn(), req.getAggregation());
        return R.ok(compositeService.compareChart(id, req, ipResolver.resolve(request), request.getHeader("User-Agent")));
    }
}
