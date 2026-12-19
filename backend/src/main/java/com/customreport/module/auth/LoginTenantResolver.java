/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.auth;

import com.customreport.common.BizException;
import com.customreport.common.tenant.EnabledTenantLookup;
import com.customreport.common.tenant.TenantDescriptor;
import com.customreport.config.TenantDeploymentProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 统一解析登录请求所属租户，避免密码登录和联邦登录采用不同规则。
 */
@Component
@RequiredArgsConstructor
public class LoginTenantResolver {

    private final TenantDeploymentProperties deployment;
    private final EnabledTenantLookup tenantLookup;

    public TenantDescriptor resolve(String requestedCode) {
        if (deployment.isSingleTenant()) {
            String defaultCode = deployment.getDefaultCode();
            if (requestedCode != null && !requestedCode.isBlank()
                    && !defaultCode.equals(requestedCode.trim())) {
                throw new BizException(403, "当前为单租户部署，不允许切换租户");
            }
            return tenantLookup.requireEnabled(defaultCode);
        }
        if (requestedCode == null || requestedCode.isBlank()) {
            throw new BizException(400, "平台多租户模式必须提供租户编码");
        }
        return tenantLookup.requireEnabled(requestedCode.trim());
    }
}
