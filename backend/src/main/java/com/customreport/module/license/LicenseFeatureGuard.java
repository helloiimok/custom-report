/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.license;

import com.customreport.common.TenantContext;
import com.customreport.common.contract.TenantFeatureEntitlements;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 统一执行部署授权与当前租户功能权益检查。 */
@Component
@RequiredArgsConstructor
public class LicenseFeatureGuard {

    private final LicenseService licenseService;
    private final TenantFeatureEntitlements entitlementService;

    public void requireFeature(LicenseFeature feature) {
        licenseService.requireFeature(feature);
        requireTenantEntitlement(feature);
    }

    /** 在需要时探测部署授权与租户套餐是否同时开放该功能。 */
    public boolean hasFeature(LicenseFeature feature) {
        if (!licenseService.hasFeature(feature)) {
            return false;
        }
        if (TenantContext.hasTenant()) {
            return entitlementService.activeFeatureKeys(TenantContext.requireTenantId())
                    .contains(feature.getKey());
        }
        return true;
    }

    public void requireFeatures(LicenseFeature... features) {
        licenseService.requireFeatures(features);
        // 租户功能权益独立于部署级 License；平台租户也不能绕过渠道边界。
        if (TenantContext.hasTenant()) {
            for (LicenseFeature feature : features) {
                entitlementService.requireFeature(feature.getKey());
            }
        }
    }

    /** 只读判定：部署授权与当前租户权益同时满足才算可用，不抛异常。 */
    private void requireTenantEntitlement(LicenseFeature feature) {
        // 租户功能权益独立于部署级 License；平台租户也不能绕过渠道边界。
        if (TenantContext.hasTenant()) {
            entitlementService.requireFeature(feature.getKey());
        }
    }
}
