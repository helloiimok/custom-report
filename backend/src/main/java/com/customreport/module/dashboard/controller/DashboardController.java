/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dashboard.controller;

import com.customreport.common.PageResult;
import com.customreport.common.R;
import com.customreport.module.dashboard.dto.DashboardCopyRequest;
import com.customreport.module.dashboard.dto.DashboardFilterRequest;
import com.customreport.module.dashboard.dto.DashboardSaveRequest;
import com.customreport.module.dashboard.dto.DashboardShareRequest;
import com.customreport.module.dashboard.dto.DashboardShareVO;
import com.customreport.module.dashboard.dto.DashboardVO;
import com.customreport.module.dashboard.dto.DashboardWidgetRequest;
import com.customreport.module.dashboard.service.DashboardService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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

import java.util.List;

@RestController
@RequestMapping("/api/dashboards")
@RequiredArgsConstructor
@Tag(name = "Dashboard 管理", description = "Dashboard 看板、组件和公共筛选器配置")
public class DashboardController {

    private final DashboardService service;

    @GetMapping
    @Operation(summary = "分页查询 Dashboard", description = "返回当前用户拥有或被分享的 Dashboard")
    public R<PageResult<DashboardVO>> page(
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "20") long pageSize,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer status) {
        return R.ok(service.page(pageNum, pageSize, keyword, status));
    }

    @GetMapping("/{id}")
    @Operation(summary = "获取 Dashboard 详情", description = "返回 widgets 和 filters，并校验每个引用报表的可见性")
    public R<DashboardVO> get(@PathVariable Long id) {
        return R.ok(service.get(id));
    }

    @PostMapping
    @Operation(summary = "创建 Dashboard", description = "创建看板并可同时保存 widgets 和 filters")
    public R<Long> create(@Valid @RequestBody DashboardSaveRequest request) {
        return R.ok(service.create(request));
    }

    @PutMapping("/{id}")
    @Operation(summary = "更新 Dashboard", description = "更新看板元数据；传入 widgets/filters 时按全量配置替换")
    public R<Void> update(@PathVariable Long id, @Valid @RequestBody DashboardSaveRequest request) {
        service.update(id, request);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "删除 Dashboard", description = "仅 Dashboard 所有者或 SUPER_ADMIN 可删除")
    public R<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return R.ok();
    }

    @PostMapping("/{id}/copy")
    @Operation(summary = "复制 Dashboard", description = "复制看板元数据、widgets 和 filters，复制结果归当前用户所有")
    public R<Long> copy(@PathVariable Long id, @RequestBody(required = false) DashboardCopyRequest request) {
        return R.ok(service.copy(id, request));
    }

    @PutMapping("/{id}/widgets")
    @Operation(summary = "保存 Dashboard widgets", description = "全量替换指定 Dashboard 的 widgets")
    public R<Void> saveWidgets(@PathVariable Long id, @RequestBody List<DashboardWidgetRequest> requests) {
        service.replaceWidgets(id, requests);
        return R.ok();
    }

    @PutMapping("/{id}/filters")
    @Operation(summary = "保存 Dashboard filters", description = "全量替换指定 Dashboard 的公共 filters")
    public R<Void> saveFilters(@PathVariable Long id, @RequestBody List<DashboardFilterRequest> requests) {
        service.replaceFilters(id, requests);
        return R.ok();
    }

    // ===== 分享管理 =====

    @PostMapping("/{id}/share")
    @Operation(summary = "分享 Dashboard", description = "仅 Dashboard 所有者可分享")
    public R<Void> share(@PathVariable Long id, @RequestBody DashboardShareRequest request) {
        service.share(id, request);
        return R.ok();
    }

    @DeleteMapping("/{id}/share/{shareId}")
    @Operation(summary = "撤销分享", description = "仅 Dashboard 所有者可撤销")
    public R<Void> revokeShare(@PathVariable Long id, @PathVariable Long shareId) {
        service.revokeShare(id, shareId);
        return R.ok();
    }

    @GetMapping("/{id}/shares")
    @Operation(summary = "获取分享列表", description = "返回 Dashboard 的所有分享记录（含用户/角色名）")
    public R<List<DashboardShareVO>> listShares(@PathVariable Long id) {
        return R.ok(service.listShares(id));
    }
}
