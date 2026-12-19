/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.headerconfig.controller;

import com.customreport.common.R;
import com.customreport.module.headerconfig.entity.ReportHeaderConfig;
import com.customreport.module.headerconfig.service.ReportHeaderConfigService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/report-header-configs")
@RequiredArgsConstructor
public class ReportHeaderConfigController {

    private final ReportHeaderConfigService service;

    /**
     * 获取报表的表头配置
     */
    @GetMapping("/report/{reportId}")
    public R<List<ReportHeaderConfig>> getByReportId(@PathVariable Long reportId) {
        return R.ok(service.getByReportId(reportId));
    }

    /**
     * 批量保存表头配置
     */
    @PostMapping("/report/{reportId}")
    public R<Void> saveBatch(@PathVariable Long reportId,
                             @RequestBody List<ReportHeaderConfig> configs) {
        service.saveBatch(reportId, configs);
        return R.ok(null);
    }

    /**
     * 删除报表的表头配置
     */
    @DeleteMapping("/report/{reportId}")
    public R<Void> deleteByReportId(@PathVariable Long reportId) {
        service.deleteByReportId(reportId);
        return R.ok(null);
    }
}
