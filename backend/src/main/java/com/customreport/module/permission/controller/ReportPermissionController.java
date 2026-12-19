/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.permission.controller;

import com.customreport.common.BizException;
import com.customreport.common.R;
import com.customreport.module.permission.entity.SysRoleReport;
import com.customreport.module.permission.mapper.SysRoleReportMapper;
import com.customreport.module.permission.service.PermissionVersionService;
import com.customreport.module.report.entity.ReportDefinition;
import com.customreport.module.report.mapper.ReportDefinitionMapper;
import com.customreport.module.user.entity.SysRole;
import com.customreport.module.user.mapper.SysRoleMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 报表级单独授权管理 (超管使用)
 *
 * 端点:
 *   GET  /api/report-permissions/{reportId}/roles -> 列出已授权角色
 *   PUT  /api/report-permissions/{reportId}/roles -> 全量替换
 *   GET  /api/report-permissions/all              -> 全部报表-角色映射
 */
@Slf4j
@RestController
@RequestMapping("/api/report-permissions")
@RequiredArgsConstructor
@Tag(name = "报表权限管理", description = "报表的角色单独授权管理（超管使用）")
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class ReportPermissionController {

    private final SysRoleReportMapper rrMapper;
    private final SysRoleMapper roleMapper;
    private final ReportDefinitionMapper reportMapper;
    private final PermissionVersionService permissionVersionService;

    @GetMapping("/{reportId}/roles")
    @Operation(summary = "获取报表的角色授权列表", description = "返回所有角色及其对该报表的授权状态")
    public R<List<Map<String, Object>>> rolesOfReport(@PathVariable Long reportId) {
        List<Long> roleIds = rrMapper.selectRoleIdsByReportId(reportId);
        List<SysRole> all = roleMapper.selectList(null);
        List<Map<String, Object>> result = all.stream().map(r -> {
            Map<String, Object> m = new HashMap<>();
            m.put("id", r.getId());
            m.put("code", r.getCode());
            m.put("name", r.getName());
            m.put("granted", roleIds.contains(r.getId()));
            return m;
        }).collect(Collectors.toList());
        return R.ok(result);
    }

    @PutMapping("/{reportId}/roles")
    @Transactional
    @Operation(summary = "设置报表的角色授权", description = "全量替换报表的角色单独授权（传入 roleIds 列表）。变更后受影响用户需重新登录以生效。")
    @ApiResponse(responseCode = "404", description = "报表不存在")
    public R<Void> setRoles(@PathVariable Long reportId, @RequestBody Map<String, Object> body) {
        ReportDefinition r = reportMapper.selectById(reportId);
        if (r == null) throw new BizException("报表不存在: " + reportId);

        List<Long> oldRoleIds = rrMapper.selectRoleIdsByReportId(reportId)
            .stream().collect(Collectors.toList());

        @SuppressWarnings("unchecked")
        List<Object> ids = (List<Object>) body.get("roleIds");
        rrMapper.deleteByReportId(reportId);
        List<Long> newRoleIds = new ArrayList<>();
        if (ids != null) {
            LocalDateTime now = LocalDateTime.now();
            for (Object o : ids) {
                Long rid = Long.valueOf(o.toString());
                SysRoleReport rr = new SysRoleReport();
                rr.setRoleId(rid);
                rr.setReportId(reportId);
                rr.setCreatedAt(now);
                rrMapper.insert(rr);
                newRoleIds.add(rid);
            }
        }

        List<Long> affectedRoleIds = new ArrayList<>(oldRoleIds);
        for (Long rid : newRoleIds) {
            if (!affectedRoleIds.contains(rid)) affectedRoleIds.add(rid);
        }
        if (!affectedRoleIds.isEmpty()) {
            permissionVersionService.incrementByRoleIds(affectedRoleIds);
            log.info("报表授权变更 reportId={}, 受影响角色={}, 用户权限版本号已更新", reportId, affectedRoleIds);
        }
        return R.ok();
    }

    @GetMapping("/all")
    @Operation(summary = "获取全部报表-角色映射", description = "返回所有有单独授权的报表及其已授权的角色ID列表")
    public R<List<Map<String, Object>>> all() {
        List<SysRoleReport> rrs = rrMapper.selectList(null);
        List<Long> reportIds = rrs.stream()
            .map(SysRoleReport::getReportId)
            .distinct()
            .collect(Collectors.toList());
        if (reportIds.isEmpty()) return R.ok(List.of());

        List<ReportDefinition> reports = reportMapper.selectBatchIds(reportIds);
        Map<Long, String> reportNames = reports.stream()
            .collect(Collectors.toMap(ReportDefinition::getId, ReportDefinition::getName, (a, b) -> a));

        return R.ok(reportIds.stream().map(rid -> {
            Map<String, Object> m = new HashMap<>();
            m.put("reportId", rid);
            m.put("reportName", reportNames.getOrDefault(rid, "(已删除)"));
            m.put("roleIds", rrs.stream()
                .filter(rr -> rr.getReportId().equals(rid))
                .map(SysRoleReport::getRoleId)
                .collect(Collectors.toList()));
            return m;
        }).collect(Collectors.toList()));
    }
}
