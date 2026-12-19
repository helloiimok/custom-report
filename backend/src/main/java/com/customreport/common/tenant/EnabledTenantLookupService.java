/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.common.tenant;

import java.util.List;

import org.springframework.stereotype.Service;

import com.customreport.common.BizException;
import com.customreport.common.TenantContext;
import com.customreport.common.tenant.mapper.EnabledTenantMapper;
import com.customreport.common.tenant.mapper.TenantRow;

import lombok.RequiredArgsConstructor;

/**
 * 基于共享表 {@code sys_tenant} 的已启用租户查询实现，行为与原 {@code TenantService}
 * 的 {@code requireEnabled} 保持一致。
 */
@Service
@RequiredArgsConstructor
public class EnabledTenantLookupService implements EnabledTenantLookup {

    private static final String ACTIVE = "ACTIVE";

    private final EnabledTenantMapper mapper;

    @Override
    public TenantDescriptor requireEnabled(String tenantCode) {
        String code = tenantCode == null || tenantCode.isBlank()
                ? TenantContext.DEFAULT_TENANT_CODE : tenantCode.trim();
        List<TenantRow> tenants = TenantContext.runAsSystem(() -> mapper.selectByCode(code));
        if (tenants == null || tenants.isEmpty()) {
            throw new BizException(401, "租户不存在");
        }
        if (tenants.size() > 1) {
            throw new BizException(409, "租户编码不唯一，请联系管理员");
        }
        return toDescriptor(requireActive(tenants.get(0)));
    }

    @Override
    public TenantDescriptor requireEnabled(long tenantId) {
        TenantRow tenant = TenantContext.runAsSystem(() -> mapper.selectById(tenantId));
        if (tenant == null) {
            throw new BizException(403, "租户不存在或已停用");
        }
        return toDescriptor(requireActive(tenant));
    }

    @Override
    public List<TenantDescriptor> listEnabled() {
        return TenantContext.runAsSystem(() -> mapper.selectEnabled()).stream()
                .map(this::toDescriptor)
                .toList();
    }

    private TenantRow requireActive(TenantRow tenant) {
        if (tenant.getStatus() == null || tenant.getStatus() != 1
                || !ACTIVE.equals(tenant.getLifecycleStatus())) {
            throw new BizException(403, "租户已停用");
        }
        return tenant;
    }

    private TenantDescriptor toDescriptor(TenantRow row) {
        return new TenantDescriptor(row.getId(), row.getCode());
    }
}
