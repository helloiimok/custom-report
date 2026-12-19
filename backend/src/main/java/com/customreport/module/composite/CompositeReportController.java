/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.composite;

import com.customreport.common.R;
import com.customreport.module.composite.dto.CompositeExecuteRequest;
import com.customreport.module.composite.dto.SubReportResult;
import com.customreport.infra.web.ClientIpResolver;
import com.customreport.module.report.entity.ReportParam;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Slf4j
@RestController
@RequestMapping("/api/composite-reports")
@RequiredArgsConstructor
@Tag(name = "合订报表执行", description = "合订报表的合并参数与批量执行")
public class CompositeReportController {

    private final CompositeReportService compositeService;
    private final ClientIpResolver ipResolver;

    @GetMapping("/{id}/merged-params")
    @Operation(summary = "获取合订报表的合并参数", description = "合并所有子报表的参数定义, 同名列去重")
    public R<List<ReportParam>> mergedParams(@PathVariable Long id) {
        return R.ok(compositeService.mergeParams(id));
    }

    @PostMapping("/{id}/sub/{subId}/execute")
    @Operation(summary = "执行单个子报表", description = "用共享参数执行合订报表中的指定子报表")
    public R<SubReportResult> executeSub(@PathVariable Long id,
                                         @PathVariable Long subId,
                                         @RequestBody(required = false) CompositeExecuteRequest req,
                                         HttpServletRequest request) {
        if (req == null) req = new CompositeExecuteRequest();
        return R.ok(compositeService.executeSub(id, subId, req, ipResolver.resolve(request), request.getHeader("User-Agent")));
    }

    @PostMapping("/{id}/execute-all")
    @Operation(summary = "执行全部子报表", description = "用共享参数依次执行所有子报表")
    public R<List<SubReportResult>> executeAll(@PathVariable Long id,
                                                @RequestBody(required = false) CompositeExecuteRequest req,
                                                HttpServletRequest request) {
        if (req == null) req = new CompositeExecuteRequest();
        return R.ok(compositeService.executeAll(id, req, ipResolver.resolve(request), request.getHeader("User-Agent")));
    }
}
