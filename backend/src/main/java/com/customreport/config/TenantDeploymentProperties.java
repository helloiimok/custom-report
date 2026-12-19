/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.config;

import jakarta.annotation.PostConstruct;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 部署级租户配置。模式只允许通过部署配置切换。
 */
@Data
@Component
@ConfigurationProperties(prefix = "app.tenant")
public class TenantDeploymentProperties {

    private TenantDeploymentMode mode;

    private String defaultCode = "default";

    @PostConstruct
    public void validate() {
        if (mode == null) {
            throw new IllegalStateException("app.tenant.mode 必须配置为 SINGLE 或 PLATFORM");
        }
        if (defaultCode == null || defaultCode.isBlank()) {
            throw new IllegalStateException("app.tenant.default-code 不能为空");
        }
        defaultCode = defaultCode.trim();
    }

    public boolean isSingleTenant() {
        return mode == TenantDeploymentMode.SINGLE;
    }
}
