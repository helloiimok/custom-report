/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.license;

import com.customreport.common.BizException;
import com.customreport.common.TenantContext;
import com.customreport.common.contract.TenantFeatureEntitlements;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class LicenseFeatureGuardTest {

    @Mock private LicenseService licenseService;
    @Mock private TenantFeatureEntitlements entitlementService;
    @InjectMocks private LicenseFeatureGuard guard;

    @AfterEach
    void clearTenantContext() {
        TenantContext.clear();
    }

    @Test
    void businessTenantRequiresDeploymentAndTenantEntitlementInOrder() {
        try (var ignored = TenantContext.open(2L, "sample")) {
            guard.requireFeature(LicenseFeature.SCREEN);
        }

        InOrder checks = inOrder(licenseService, entitlementService);
        checks.verify(licenseService).requireFeature(LicenseFeature.SCREEN);
        checks.verify(entitlementService).requireFeature("screen");
    }

    @Test
    void platformTenantStillRequiresTenantChannelEntitlement() {
        try (var ignored = TenantContext.open(TenantContext.PLATFORM_TENANT_ID, "default")) {
            guard.requireFeature(LicenseFeature.AI);
        }

        InOrder checks = inOrder(licenseService, entitlementService);
        checks.verify(licenseService).requireFeature(LicenseFeature.AI);
        checks.verify(entitlementService).requireFeature("ai");
    }

    @Test
    void noTenantContextRequiresOnlyDeploymentLicense() {
        guard.requireFeature(LicenseFeature.SCREEN);

        verify(licenseService).requireFeature(LicenseFeature.SCREEN);
        verifyNoInteractions(entitlementService);
    }

    @Test
    void deploymentLicenseDenialPreventsTenantEntitlementLookup() {
        var denied = new BizException(403, "部署授权未开通");
        doThrow(denied).when(licenseService).requireFeature(LicenseFeature.SCREEN);

        try (var ignored = TenantContext.open(2L, "sample")) {
            assertThatThrownBy(() -> guard.requireFeature(LicenseFeature.SCREEN)).isSameAs(denied);
        }

        verifyNoInteractions(entitlementService);
    }

    @Test
    void tenantEntitlementDenialPropagates() {
        var denied = new BizException(403, "当前套餐未开通");
        doThrow(denied).when(entitlementService).requireFeature("screen");

        try (var ignored = TenantContext.open(2L, "sample")) {
            assertThatThrownBy(() -> guard.requireFeature(LicenseFeature.SCREEN)).isSameAs(denied);
        }
    }

    @Test
    void combinedFeaturesRequireEveryDeploymentAndTenantEntitlement() {
        try (var ignored = TenantContext.open(2L, "sample")) {
            guard.requireFeatures(LicenseFeature.DATA_COLLECTION, LicenseFeature.APPROVAL);
        }

        InOrder checks = inOrder(licenseService, entitlementService);
        checks.verify(licenseService).requireFeatures(
                LicenseFeature.DATA_COLLECTION, LicenseFeature.APPROVAL);
        checks.verify(entitlementService).requireFeature("datacollection");
        checks.verify(entitlementService).requireFeature("approval");
    }
}
