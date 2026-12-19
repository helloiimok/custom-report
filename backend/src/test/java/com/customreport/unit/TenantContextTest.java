/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.unit;

import com.customreport.common.TenantAccessException;
import com.customreport.common.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TenantContextTest {

    @AfterEach
    void cleanup() {
        TenantContext.clear();
    }

    @Test
    void nestedScopeRestoresOuterTenant() {
        TenantContext.set(1L, "default");

        String inner = TenantContext.runAs(2L, "tenant-a", () -> {
            assertThat(TenantContext.requireTenantId()).isEqualTo(2L);
            return TenantContext.requireScope().tenantCode();
        });

        assertThat(inner).isEqualTo("tenant-a");
        assertThat(TenantContext.requireTenantId()).isEqualTo(1L);
        assertThat(TenantContext.requireScope().tenantCode()).isEqualTo("default");
    }

    @Test
    void exceptionRestoresPreviousScope() {
        TenantContext.set(1L, "default");

        assertThatThrownBy(() -> TenantContext.runAs(9L, "failing", () -> {
            throw new IllegalStateException("boom");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(TenantContext.requireTenantId()).isEqualTo(1L);
    }

    @Test
    void outerScopeClearsThreadLocalOnExit() {
        TenantContext.runAs(3L, "temporary", () -> {
            assertThat(TenantContext.hasTenant()).isTrue();
        });

        assertThat(TenantContext.hasTenant()).isFalse();
    }

    @Test
    void missingContextFailsClosed() {
        assertThatThrownBy(TenantContext::requireTenantId)
            .isInstanceOf(TenantAccessException.class)
            .hasMessageContaining("缺少租户上下文");
    }

    @Test
    void systemScopeHidesTenantAndRestoresIt() {
        TenantContext.set(5L, "tenant-five");

        String result = TenantContext.runAsSystem(() -> {
            assertThat(TenantContext.hasTenant()).isFalse();
            return "ok";
        });

        assertThat(result).isEqualTo("ok");
        assertThat(TenantContext.requireTenantId()).isEqualTo(5L);
    }

    @Test
    void closeScopeIsIdempotentAndRestoresParent() {
        TenantContext.set(7L, "parent");
        try (TenantContext.Scope ignored = TenantContext.open(8L, "child")) {
            assertThat(TenantContext.requireTenantId()).isEqualTo(8L);
        }
        assertThat(TenantContext.requireTenantId()).isEqualTo(7L);
    }
}
