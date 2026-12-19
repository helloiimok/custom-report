/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.unit;

import com.customreport.common.BizException;
import com.customreport.common.tenant.EnabledTenantLookup;
import com.customreport.common.tenant.TenantDescriptor;
import com.customreport.config.TenantDeploymentMode;
import com.customreport.config.TenantDeploymentProperties;
import com.customreport.module.auth.LoginTenantResolver;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LoginTenantResolverTest {

    @Mock
    private EnabledTenantLookup tenantLookup;

    @Test
    @DisplayName("单租户省略编码和携带默认编码都固定到默认租户")
    void singleTenantUsesDefaultForBlankOrMatchingCode() {
        TenantDescriptor tenant = tenant(7L, "default");
        when(tenantLookup.requireEnabled("default")).thenReturn(tenant);
        LoginTenantResolver resolver = resolver(TenantDeploymentMode.SINGLE, "default");

        assertThat(resolver.resolve(null)).isSameAs(tenant);
        assertThat(resolver.resolve("  ")).isSameAs(tenant);
        assertThat(resolver.resolve(" default ")).isSameAs(tenant);
        verify(tenantLookup, org.mockito.Mockito.times(3)).requireEnabled("default");
    }

    @Test
    @DisplayName("单租户携带其他编码返回 403，不查询其他租户")
    void singleTenantRejectsAnotherCode() {
        LoginTenantResolver resolver = resolver(TenantDeploymentMode.SINGLE, "default");

        assertThatThrownBy(() -> resolver.resolve("acme"))
            .isInstanceOfSatisfying(BizException.class,
                error -> assertThat(error.getCode()).isEqualTo(403));
        verify(tenantLookup, never()).requireEnabled("acme");
    }

    @Test
    @DisplayName("平台模式省略编码返回 400，合法编码按原值解析")
    void platformRequiresAndResolvesCode() {
        LoginTenantResolver resolver = resolver(TenantDeploymentMode.PLATFORM, "default");
        TenantDescriptor tenant = tenant(9L, "acme");
        when(tenantLookup.requireEnabled("acme")).thenReturn(tenant);

        assertThatThrownBy(() -> resolver.resolve(" "))
            .isInstanceOfSatisfying(BizException.class,
                error -> assertThat(error.getCode()).isEqualTo(400));
        assertThat(resolver.resolve(" acme ")).isSameAs(tenant);
    }

    private LoginTenantResolver resolver(TenantDeploymentMode mode, String defaultCode) {
        TenantDeploymentProperties properties = new TenantDeploymentProperties();
        properties.setMode(mode);
        properties.setDefaultCode(defaultCode);
        properties.validate();
        return new LoginTenantResolver(properties, tenantLookup);
    }

    private TenantDescriptor tenant(long id, String code) {
        return new TenantDescriptor(id, code);
    }
}
