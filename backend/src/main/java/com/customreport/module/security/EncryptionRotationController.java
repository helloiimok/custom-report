/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.security;

import com.customreport.common.BizException;
import com.customreport.common.R;
import com.customreport.common.TenantContext;
import com.customreport.infra.audit.AdminAuditService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/admin/encryption")
@PreAuthorize("hasRole('SUPER_ADMIN')")
@RequiredArgsConstructor
public class EncryptionRotationController {

    private final EncryptionRotationService service;
    private final AdminAuditService adminAudit;
    @GetMapping("/status")
    public R<Map<String, Object>> status() {
        requirePlatformTenant();
        return R.ok(service.status());
    }

    @PostMapping("/rotate")
    @Transactional
    public R<Map<String, Object>> rotate(HttpServletRequest request) {
        requirePlatformTenant();
        long start = System.currentTimeMillis();
        try {
            Map<String, Object> result = service.rotate();
            adminAudit.success("ENCRYPTION_ROTATE", "encryption", null, null,
                result, start, request);
            return R.ok(result);
        } catch (RuntimeException e) {
            adminAudit.failure("ENCRYPTION_ROTATE", "encryption", null, null,
                Map.of("requested", true),
                e, start, request);
            throw e;
        }
    }

    private void requirePlatformTenant() {
        if (TenantContext.requireTenantId() != TenantContext.PLATFORM_TENANT_ID) {
            throw new BizException(403, "仅平台租户管理员可执行部署级密钥轮换");
        }
    }
}
