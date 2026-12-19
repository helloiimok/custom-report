/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.common.tenant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.customreport.common.BizException;
import com.customreport.common.TenantContext;
import com.customreport.common.tenant.mapper.EnabledTenantMapper;
import com.customreport.common.tenant.mapper.TenantRow;

class EnabledTenantLookupServiceTest {

    private final EnabledTenantMapper mapper = mock(EnabledTenantMapper.class);
    private final EnabledTenantLookupService service = new EnabledTenantLookupService(mapper);

    @Test
    void resolvesEnabledTenantByCodeWithoutCallerScope() {
        TenantRow row = row(23L, "sample", 1, "ACTIVE");
        when(mapper.selectByCode("sample")).thenAnswer(call -> {
            assertThat(TenantContext.hasTenant()).isFalse();
            return List.of(row);
        });

        try (var scope = TenantContext.open(7L, "caller")) {
            assertThat(service.requireEnabled(" sample ")).isEqualTo(new TenantDescriptor(23L, "sample"));
            assertThat(TenantContext.requireTenantId()).isEqualTo(7L);
        }
    }

    @Test
    void blankCodeResolvesDefaultTenant() {
        when(mapper.selectByCode(TenantContext.DEFAULT_TENANT_CODE))
                .thenReturn(List.of(row(1L, "default", 1, "ACTIVE")));

        assertThat(service.requireEnabled("  ").code()).isEqualTo("default");
    }

    @Test
    void rejectsMissingTenantById() {
        when(mapper.selectById(99L)).thenReturn(null);
        assertThatThrownBy(() -> service.requireEnabled(99L))
                .isInstanceOfSatisfying(BizException.class, error -> assertThat(error.getCode()).isEqualTo(403));
    }

    @Test
    void rejectsInactiveLifecycleEvenWhenStatusEnabled() {
        when(mapper.selectById(23L)).thenReturn(row(23L, "sample", 1, "DEREGISTERED"));
        assertThatThrownBy(() -> service.requireEnabled(23L))
                .isInstanceOfSatisfying(BizException.class, error -> assertThat(error.getCode()).isEqualTo(403));
    }

    @Test
    void rejectsAmbiguousCode() {
        when(mapper.selectByCode("sample")).thenReturn(List.of(
                row(1L, "sample", 1, "ACTIVE"), row(2L, "sample", 1, "ACTIVE")));
        assertThatThrownBy(() -> service.requireEnabled("sample"))
                .isInstanceOfSatisfying(BizException.class, error -> assertThat(error.getCode()).isEqualTo(409));
    }

    @Test
    void rejectsMissingCode() {
        when(mapper.selectByCode("nope")).thenReturn(List.of());
        assertThatThrownBy(() -> service.requireEnabled("nope"))
                .isInstanceOfSatisfying(BizException.class, error -> assertThat(error.getCode()).isEqualTo(401));
    }

    private static TenantRow row(long id, String code, int status, String lifecycle) {
        TenantRow row = new TenantRow();
        row.setId(id);
        row.setCode(code);
        row.setStatus(status);
        row.setLifecycleStatus(lifecycle);
        return row;
    }
}
