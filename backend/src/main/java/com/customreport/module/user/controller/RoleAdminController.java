/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.user.controller;

import com.customreport.common.PageResult;
import com.customreport.common.R;
import com.customreport.infra.audit.AdminAuditService;
import com.customreport.module.user.dto.AdminRoleVO;
import com.customreport.module.user.dto.RoleRequest;
import com.customreport.module.user.service.RoleAdminService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/roles")
@RequiredArgsConstructor
@Tag(name = "角色管理", description = "商业版角色定义与关联清理")
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class RoleAdminController {

    private static final String RESOURCE_TYPE = "sys_role";

    private final RoleAdminService service;
    private final AdminAuditService adminAudit;

    @GetMapping
    @Operation(summary = "分页查询角色")
    public R<PageResult<AdminRoleVO>> page(
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "20") long pageSize,
            @RequestParam(required = false) String keyword) {
        return R.ok(service.page(pageNum, pageSize, keyword));
    }

    @GetMapping("/options")
    @Operation(summary = "获取角色选项")
    public R<List<AdminRoleVO>> options() {
        return R.ok(service.options());
    }

    @GetMapping("/{id}")
    @Operation(summary = "获取角色详情")
    @ApiResponse(responseCode = "404", description = "角色不存在")
    public R<AdminRoleVO> get(@PathVariable Long id) {
        return R.ok(service.get(id));
    }

    @PostMapping
    @Transactional
    @Operation(summary = "创建角色")
    public R<Long> create(@Valid @RequestBody RoleRequest req, HttpServletRequest request) {
        long start = System.currentTimeMillis();
        String code = normalizedCode(req.getCode());
        try {
            Long id = service.create(req);
            adminAudit.success("ROLE_CREATE", RESOURCE_TYPE, id, code,
                payload(id, code), start, request);
            return R.ok(id);
        } catch (RuntimeException e) {
            adminAudit.failure("ROLE_CREATE", RESOURCE_TYPE, null, code,
                payload(null, code), e, start, request);
            throw e;
        }
    }

    @PutMapping("/{id}")
    @Transactional
    @Operation(summary = "更新角色")
    @ApiResponse(responseCode = "404", description = "角色不存在")
    public R<Void> update(@PathVariable Long id, @Valid @RequestBody RoleRequest req,
                          HttpServletRequest request) {
        long start = System.currentTimeMillis();
        String code = normalizedCode(req.getCode());
        try {
            service.update(id, req);
            adminAudit.success("ROLE_UPDATE", RESOURCE_TYPE, id, code,
                payload(id, code), start, request);
            return R.ok();
        } catch (RuntimeException e) {
            adminAudit.failure("ROLE_UPDATE", RESOURCE_TYPE, id, code,
                payload(id, code), e, start, request);
            throw e;
        }
    }

    @DeleteMapping("/{id}")
    @Transactional
    @Operation(summary = "删除角色", description = "删除前清理角色在用户和报表资源上的全部关联")
    @ApiResponse(responseCode = "404", description = "角色不存在")
    public R<Void> delete(@PathVariable Long id, HttpServletRequest request) {
        long start = System.currentTimeMillis();
        try {
            service.delete(id);
            adminAudit.success("ROLE_DELETE", RESOURCE_TYPE, id, null,
                payload(id, null), start, request);
            return R.ok();
        } catch (RuntimeException e) {
            adminAudit.failure("ROLE_DELETE", RESOURCE_TYPE, id, null,
                payload(id, null), e, start, request);
            throw e;
        }
    }

    private Map<String, Object> payload(Long id, String code) {
        Map<String, Object> payload = new LinkedHashMap<>();
        if (id != null) payload.put("roleId", id);
        if (code != null) payload.put("code", code);
        return payload;
    }

    private String normalizedCode(String code) {
        return code == null ? null : code.trim().toUpperCase(Locale.ROOT);
    }
}
