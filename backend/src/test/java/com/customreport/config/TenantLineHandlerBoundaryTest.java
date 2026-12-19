/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.config;

import com.customreport.common.TenantAccessException;
import com.customreport.common.TenantContext;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TenantLineHandlerBoundaryTest {

    @Test
    void rejectsCollectionTablesWithoutTheCollectionModule() {
        var handler = new TenantLineHandlerImpl(Optional.empty());
        try (var scope = TenantContext.open(37L, "sample")) {
            assertThat(handler.ignoreTable("report_definition")).isFalse();
            assertThat(handler.getTenantId().toString()).isEqualTo("37");
            assertThatThrownBy(() -> handler.ignoreTable("public.dc_collect_sample_v001"))
                .isInstanceOf(TenantAccessException.class);
        }
    }
}
