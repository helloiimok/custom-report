/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.user.controller;

import com.customreport.common.PageResult;
import com.customreport.common.R;
import com.customreport.infra.audit.AdminAuditService;
import com.customreport.module.user.dto.AdminUserVO;
import com.customreport.module.user.dto.RoleAssignmentRequest;
import com.customreport.module.user.dto.TemporaryPasswordVO;
import com.customreport.module.user.dto.UserCreateRequest;
import com.customreport.module.user.dto.UserStatusRequest;
import com.customreport.module.user.dto.UserUpdateRequest;
import com.customreport.module.user.service.UserAdminService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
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
import java.util.Map;

@RestController
@RequestMapping("/api/admin/users")
@RequiredArgsConstructor
@Tag(name = "用户管理", description = "商业版用户全生命周期与角色分配")
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class UserAdminController {

    private static final String RESOURCE_TYPE = "sys_user";

    private final UserAdminService service;
    private final AdminAuditService adminAudit;

    @GetMapping
    @Operation(summary = "分页查询用户")
    public R<PageResult<AdminUserVO>> page(
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "20") long pageSize,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long deptId,
            @RequestParam(required = false) Integer status) {
        return R.ok(service.page(pageNum, pageSize, keyword, deptId, status));
    }

    @GetMapping("/{id}")
    @Operation(summary = "获取用户详情")
    @ApiResponse(responseCode = "404", description = "用户不存在")
    public R<AdminUserVO> get(@PathVariable Long id) {
        return R.ok(service.get(id));
    }

    @PostMapping
    @Transactional
    @Operation(summary = "创建用户", description = "返回仅显示一次的临时密码")
    public R<TemporaryPasswordVO> create(
            @Valid @RequestBody UserCreateRequest req, HttpServletRequest request) {
        long start = System.currentTimeMillis();
        String username = req.getUsername() == null ? null : req.getUsername().trim();
        try {
            TemporaryPasswordVO created = service.create(req);
            adminAudit.success("USER_CREATE", RESOURCE_TYPE, created.getUserId(), username,
                payload(created.getUserId(), username, req.getStatus(), req.getDeptId(),
                    req.getRoleIds()),
                start, request);
            return R.ok(created);
        } catch (RuntimeException e) {
            adminAudit.failure("USER_CREATE", RESOURCE_TYPE, null, username,
                payload(null, username, req.getStatus(), req.getDeptId(), req.getRoleIds()),
                e, start, request);
            throw e;
        }
    }

    @PutMapping("/{id}")
    @Transactional
    @Operation(summary = "更新用户基本资料")
    @ApiResponse(responseCode = "404", description = "用户不存在")
    public R<Void> update(@PathVariable Long id, @Valid @RequestBody UserUpdateRequest req,
                          HttpServletRequest request) {
        long start = System.currentTimeMillis();
        String username = null;
        try {
            username = service.get(id).getUsername();
            service.update(id, req);
            Map<String, Object> payload = payload(id, username, null, req.getDeptId(), null);
            payload.put("realName", req.getRealName());
            payload.put("changedFields", List.of("realName", "email", "phone", "deptId"));
            adminAudit.success("USER_UPDATE", RESOURCE_TYPE, id, username,
                payload, start, request);
            return R.ok();
        } catch (RuntimeException e) {
            Map<String, Object> payload = payload(id, username, null, req.getDeptId(), null);
            payload.put("realName", req.getRealName());
            payload.put("changedFields", List.of("realName", "email", "phone", "deptId"));
            adminAudit.failure("USER_UPDATE", RESOURCE_TYPE, id, username,
                payload, e, start, request);
            throw e;
        }
    }

    @PutMapping("/{id}/status")
    @Transactional
    @Operation(summary = "启用或禁用用户")
    @ApiResponse(responseCode = "404", description = "用户不存在")
    public R<Void> updateStatus(@PathVariable Long id,
                                @Valid @RequestBody UserStatusRequest req,
                                HttpServletRequest request) {
        long start = System.currentTimeMillis();
        String username = null;
        try {
            username = service.get(id).getUsername();
            service.updateStatus(id, req.getStatus());
            adminAudit.success("USER_STATUS_UPDATE", RESOURCE_TYPE, id, username,
                payload(id, username, req.getStatus(), null, null), start, request);
            return R.ok();
        } catch (RuntimeException e) {
            adminAudit.failure("USER_STATUS_UPDATE", RESOURCE_TYPE, id, username,
                payload(id, username, req.getStatus(), null, null), e, start, request);
            throw e;
        }
    }

    @PutMapping("/{id}/roles")
    @Transactional
    @Operation(summary = "全量替换用户角色")
    @ApiResponse(responseCode = "404", description = "用户不存在")
    public R<Void> assignRoles(@PathVariable Long id,
                               @Valid @RequestBody RoleAssignmentRequest req,
                               HttpServletRequest request) {
        long start = System.currentTimeMillis();
        String username = null;
        try {
            username = service.get(id).getUsername();
            service.assignRoles(id, req.getRoleIds());
            adminAudit.success("USER_ROLE_ASSIGN", RESOURCE_TYPE, id, username,
                payload(id, username, null, null, req.getRoleIds()), start, request);
            return R.ok();
        } catch (RuntimeException e) {
            adminAudit.failure("USER_ROLE_ASSIGN", RESOURCE_TYPE, id, username,
                payload(id, username, null, null, req.getRoleIds()), e, start, request);
            throw e;
        }
    }

    @PostMapping("/{id}/password-reset")
    @Transactional
    @Operation(summary = "重置用户密码", description = "返回仅显示一次的临时密码并使旧令牌失效")
    @ApiResponse(responseCode = "404", description = "用户不存在")
    public R<TemporaryPasswordVO> resetPassword(@PathVariable Long id,
                                                HttpServletRequest request) {
        long start = System.currentTimeMillis();
        String username = null;
        try {
            username = service.get(id).getUsername();
            TemporaryPasswordVO reset = service.resetPassword(id);
            adminAudit.success("USER_PASSWORD_RESET", RESOURCE_TYPE, id, username,
                payload(id, username, null, null, null), start, request);
            return R.ok(reset);
        } catch (RuntimeException e) {
            adminAudit.failure("USER_PASSWORD_RESET", RESOURCE_TYPE, id, username,
                payload(id, username, null, null, null), e, start, request);
            throw e;
        }
    }

    private Map<String, Object> payload(Long id, String username, Integer status,
                                        Long deptId, List<Long> roleIds) {
        Map<String, Object> payload = new LinkedHashMap<>();
        if (id != null) payload.put("userId", id);
        if (username != null) payload.put("username", username);
        if (status != null) payload.put("status", status);
        if (deptId != null) payload.put("deptId", deptId);
        if (roleIds != null) payload.put("roleIds", roleIds);
        return payload;
    }
}
