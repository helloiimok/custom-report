/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.user.controller;

import com.customreport.common.R;
import com.customreport.infra.audit.AdminAuditService;
import com.customreport.module.user.dto.DepartmentRequest;
import com.customreport.module.user.dto.DepartmentVO;
import com.customreport.module.user.service.DepartmentAdminService;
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
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/departments")
@RequiredArgsConstructor
@Tag(name = "部门管理", description = "商业版组织树与部门引用保护")
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class DepartmentAdminController {

    private static final String RESOURCE_TYPE = "sys_department";

    private final DepartmentAdminService service;
    private final AdminAuditService adminAudit;

    @GetMapping("/tree")
    @Operation(summary = "获取部门树")
    public R<List<DepartmentVO>> tree() {
        return R.ok(service.tree());
    }

    @GetMapping("/{id}")
    @Operation(summary = "获取部门详情")
    @ApiResponse(responseCode = "404", description = "部门不存在")
    public R<DepartmentVO> get(@PathVariable Long id) {
        return R.ok(service.get(id));
    }

    @PostMapping
    @Transactional
    @Operation(summary = "创建部门")
    public R<Long> create(@Valid @RequestBody DepartmentRequest req,
                          HttpServletRequest request) {
        long start = System.currentTimeMillis();
        String name = req.getName() == null ? null : req.getName().trim();
        try {
            Long id = service.create(req);
            adminAudit.success("DEPARTMENT_CREATE", RESOURCE_TYPE, id, name,
                payload(id, req.getParentId(), name), start, request);
            return R.ok(id);
        } catch (RuntimeException e) {
            adminAudit.failure("DEPARTMENT_CREATE", RESOURCE_TYPE, null, name,
                payload(null, req.getParentId(), name), e, start, request);
            throw e;
        }
    }

    @PutMapping("/{id}")
    @Transactional
    @Operation(summary = "更新或移动部门")
    @ApiResponse(responseCode = "404", description = "部门不存在")
    public R<Void> update(@PathVariable Long id, @Valid @RequestBody DepartmentRequest req,
                          HttpServletRequest request) {
        long start = System.currentTimeMillis();
        String name = req.getName() == null ? null : req.getName().trim();
        try {
            service.update(id, req);
            adminAudit.success("DEPARTMENT_UPDATE", RESOURCE_TYPE, id, name,
                payload(id, req.getParentId(), name), start, request);
            return R.ok();
        } catch (RuntimeException e) {
            adminAudit.failure("DEPARTMENT_UPDATE", RESOURCE_TYPE, id, name,
                payload(id, req.getParentId(), name), e, start, request);
            throw e;
        }
    }

    @DeleteMapping("/{id}")
    @Transactional
    @Operation(summary = "删除部门", description = "有用户或下级部门时拒绝删除")
    @ApiResponse(responseCode = "404", description = "部门不存在")
    public R<Void> delete(@PathVariable Long id, HttpServletRequest request) {
        long start = System.currentTimeMillis();
        try {
            service.delete(id);
            adminAudit.success("DEPARTMENT_DELETE", RESOURCE_TYPE, id, null,
                payload(id, null, null), start, request);
            return R.ok();
        } catch (RuntimeException e) {
            adminAudit.failure("DEPARTMENT_DELETE", RESOURCE_TYPE, id, null,
                payload(id, null, null), e, start, request);
            throw e;
        }
    }

    private Map<String, Object> payload(Long id, Long parentId, String name) {
        Map<String, Object> payload = new LinkedHashMap<>();
        if (id != null) payload.put("departmentId", id);
        if (parentId != null) payload.put("parentId", parentId);
        if (name != null) payload.put("name", name);
        return payload;
    }
}
