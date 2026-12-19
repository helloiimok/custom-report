/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.unit;

import com.customreport.common.TenantContext;
import com.customreport.config.AsyncConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.task.TaskDecorator;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class TenantTaskDecoratorTest {

    @AfterEach
    void cleanup() {
        TenantContext.clear();
    }

    @Test
    void propagatesSubmittingTenantAndClearsAfterRun() {
        TaskDecorator decorator = new AsyncConfig().tenantTaskDecorator();
        TenantContext.set(12L, "tenant-12");
        AtomicReference<Long> seen = new AtomicReference<>();
        Runnable decorated = decorator.decorate(
            () -> seen.set(TenantContext.requireTenantId()));

        TenantContext.clear();
        decorated.run();

        assertThat(seen).hasValue(12L);
        assertThat(TenantContext.hasTenant()).isFalse();
    }

    @Test
    void clearsStaleTenantWhenSubmittingWithoutTenant() {
        TaskDecorator decorator = new AsyncConfig().tenantTaskDecorator();
        Runnable decorated = decorator.decorate(
            () -> assertThat(TenantContext.hasTenant()).isFalse());

        TenantContext.set(99L, "stale");
        decorated.run();

        assertThat(TenantContext.hasTenant()).isFalse();
    }
}
