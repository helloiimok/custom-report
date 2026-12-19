/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.executionlog;

import com.customreport.common.PageResult;
import com.customreport.common.R;
import com.customreport.module.executionlog.entity.ExecutionLog;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/execution-logs")
@RequiredArgsConstructor
@Tag(name = "执行日志", description = "报表执行日志查询")
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class ExecutionLogController {

    private final ExecutionLogService service;

    @GetMapping
    @Operation(summary = "分页查询执行日志", description = "支持按报表ID、执行状态、慢查询筛选")
    public R<PageResult<ExecutionLog>> page(
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "20") long pageSize,
            @RequestParam(required = false) Long reportId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Boolean slowOnly,
            @RequestParam(required = false) Integer slowThresholdMs) {
        return R.ok(service.page(pageNum, pageSize, reportId, status, slowOnly, slowThresholdMs));
    }
}
