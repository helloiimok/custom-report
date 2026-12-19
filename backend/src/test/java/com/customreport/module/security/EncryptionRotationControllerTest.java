/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.security;

import com.customreport.common.BizException;
import com.customreport.common.TenantContext;
import com.customreport.infra.audit.AdminAuditService;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class EncryptionRotationControllerTest {
    private final EncryptionRotationService service = mock(EncryptionRotationService.class);
    private final AdminAuditService audit = mock(AdminAuditService.class);
    private final EncryptionRotationController controller = new EncryptionRotationController(service, audit);

    @Test
    void platformTenantCanReadDeploymentStatus() {
        var status = Map.<String, Object>of("enabled", true);
        when(service.status()).thenReturn(status);

        try (var scope = TenantContext.open(1L, "default")) {
            assertThat(controller.status().getData()).isEqualTo(status);
        }
    }

    @Test
    void businessTenantIsDeniedBeforeAccessingDeploymentStatusOrRotation() {
        try (var scope = TenantContext.open(2L, "sample")) {
            assertThatThrownBy(controller::status).isInstanceOfSatisfying(BizException.class,
                    error -> assertThat(error.getCode()).isEqualTo(403));
            assertThatThrownBy(() -> controller.rotate(null)).isInstanceOfSatisfying(BizException.class,
                    error -> assertThat(error.getCode()).isEqualTo(403));
        }
        verifyNoInteractions(service, audit);
    }
}
