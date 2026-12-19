/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.license;

import com.customreport.common.R;
import com.customreport.infra.audit.AdminAuditService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 授权状态查询。status 为公开接口：前端登录页需要提前展示版本信息，
 * 且其中只有"是否授权/到期时间"这类非敏感内容。
 */
@RestController
@RequestMapping("/api/license")
@RequiredArgsConstructor
@Tag(name = "授权管理", description = "商业授权状态查询与重新加载")
public class LicenseController {

    private final LicenseService licenseService;
    private final LicenseQuotaService licenseQuotaService;
    private final AdminAuditService adminAudit;

    @GetMapping("/status")
    @Operation(summary = "查询授权状态", description = "返回档位、被许可方、到期时间、已开通功能与本机机器指纹")
    public R<LicenseStatus> status() {
        return R.ok(withUsage(licenseService.status()));
    }

    @PostMapping("/reload")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "重新加载授权文件", description = "替换 license.key 后调用，无需重启服务")
    public R<LicenseStatus> reload(HttpServletRequest request) {
        long start = System.currentTimeMillis();
        try {
            licenseService.reload();
            LicenseStatus status = withUsage(licenseService.status());
            adminAudit.success("LICENSE_RELOAD", "license", null, null,
                java.util.Map.of("valid", status.isValid(), "edition", status.getEdition()),
                start, request);
            return R.ok(status);
        } catch (RuntimeException e) {
            adminAudit.failure("LICENSE_RELOAD", "license", null, null,
                java.util.Map.of(), e, start, request);
            throw e;
        }
    }

    private LicenseStatus withUsage(LicenseStatus status) {
        LicenseUsage usage = licenseQuotaService.usage();
        status.setMaxUsers(Math.toIntExact(usage.maxUsers()));
        status.setMaxDatasources(Math.toIntExact(usage.maxDatasources()));
        status.setUsersUsed(usage.usersUsed());
        status.setDatasourcesUsed(usage.datasourcesUsed());
        return status;
    }
}
