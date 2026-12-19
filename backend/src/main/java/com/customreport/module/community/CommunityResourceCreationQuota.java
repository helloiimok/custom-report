/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.community;

import com.customreport.common.BizException;
import com.customreport.common.TenantContext;
import com.customreport.common.contract.ResourceCreationQuota;
import com.customreport.config.TenantDeploymentProperties;
import com.customreport.module.license.LicenseQuotaService;
import com.customreport.common.tenant.EnabledTenantLookup;
import org.springframework.boot.autoconfigure.condition.ConditionalOnResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 社区单租户准入。沿用调用方的创建事务，确保容量锁持有到资源写入提交。 */
@Service
@ConditionalOnResource(resources = "classpath:META-INF/customreport/community-channel")
@Transactional(propagation = Propagation.MANDATORY)
public class CommunityResourceCreationQuota implements ResourceCreationQuota {
    private final TenantDeploymentProperties deployment;
    private final EnabledTenantLookup tenants;
    private final LicenseQuotaService license;

    public CommunityResourceCreationQuota(TenantDeploymentProperties deployment, EnabledTenantLookup tenants,
                                          LicenseQuotaService license) {
        if (!deployment.isSingleTenant()) {
            throw new IllegalStateException("社区版必须使用 SINGLE 租户部署模式");
        }
        this.deployment = deployment;
        this.tenants = tenants;
        this.license = license;
    }

    @Override
    public void assertCanAddUser() {
        requireDefaultTenant();
        license.assertCanAddUser();
    }

    @Override
    public void assertCanAddDatasource() {
        requireDefaultTenant();
        license.assertCanAddDatasource();
    }

    @Override
    public void assertCanAddReport() {
        requireDefaultTenant();
    }

    @Override
    public void assertCanAddDashboard() {
        requireDefaultTenant();
    }

    private void requireDefaultTenant() {
        long currentTenantId = TenantContext.requireTenantId();
        var tenant = tenants.requireEnabled(deployment.getDefaultCode());
        if (currentTenantId != tenant.id()) {
            throw new BizException(403, "当前租户不是社区版绑定的默认租户");
        }
    }
}
