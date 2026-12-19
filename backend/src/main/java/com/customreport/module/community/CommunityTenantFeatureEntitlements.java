/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.community;

import com.customreport.common.BizException;
import com.customreport.common.TenantContext;
import com.customreport.common.contract.TenantFeatureEntitlements;
import com.customreport.config.TenantDeploymentProperties;
import com.customreport.common.tenant.EnabledTenantLookup;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.util.Properties;
import java.util.Set;
import java.util.stream.Collectors;

/** 社区渠道仅开放发布清单中的页面，不依赖增强套餐或订阅表。 */
@Service
@ConditionalOnResource(resources = "classpath:META-INF/customreport/community-channel")
public class CommunityTenantFeatureEntitlements implements TenantFeatureEntitlements {
    private final TenantDeploymentProperties deployment;
    private final EnabledTenantLookup tenants;
    private final Set<String> menuCodes;
    private final Set<String> routes;

    public CommunityTenantFeatureEntitlements(TenantDeploymentProperties deployment, EnabledTenantLookup tenants) {
        if (!deployment.isSingleTenant()) {
            throw new IllegalStateException("社区版必须使用 SINGLE 租户部署模式");
        }
        this.deployment = deployment;
        this.tenants = tenants;
        var yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("META-INF/customreport/community-release.yml"));
        Properties manifest = yaml.getObject();
        if (manifest == null || !"community".equals(manifest.getProperty("channel"))) {
            throw new IllegalStateException("社区渠道发布清单无效");
        }
        menuCodes = values(manifest, "community.menu_codes");
        routes = values(manifest, "community.frontend_routes");
    }

    @Override
    public Set<String> activeFeatureKeys(long tenantId) {
        requireDefaultTenant(tenantId);
        return Set.of();
    }

    @Override
    public void requireFeature(String featureKey) {
        requireMenuTenant();
        throw new BizException(403, "社区渠道不提供增强功能：" + featureKey);
    }

    @Override
    public void requireMenuTenant() {
        requireDefaultTenant(TenantContext.requireTenantId());
    }

    @Override
    public boolean allowsMenu(String code, String path, boolean directory) {
        return directory ? path == null || path.isBlank()
            : code != null && path != null && menuCodes.contains(code) && routes.contains(path);
    }

    private void requireDefaultTenant(long tenantId) {
        var tenant = tenants.requireEnabled(deployment.getDefaultCode());
        if (tenantId != tenant.id()
                || TenantContext.requireTenantId() != tenant.id()) {
            throw new BizException(403, "当前租户不是社区版绑定的默认租户");
        }
    }

    private static Set<String> values(Properties manifest, String prefix) {
        Set<String> values = manifest.stringPropertyNames().stream()
            .filter(key -> key.matches(java.util.regex.Pattern.quote(prefix) + "\\[\\d+\\]"))
            .map(manifest::getProperty)
            .filter(value -> value != null && !value.isBlank())
            .collect(Collectors.toUnmodifiableSet());
        if (values.isEmpty()) throw new IllegalStateException("社区渠道发布清单缺少 " + prefix);
        return values;
    }
}
