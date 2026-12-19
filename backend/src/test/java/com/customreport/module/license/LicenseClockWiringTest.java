/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.license;

import com.customreport.common.contract.TenantFeatureEntitlements;
import com.customreport.config.RuntimeEnvironment;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import java.time.Clock;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("授权时钟 Spring 装配")
class LicenseClockWiringTest {

    @Test
    @DisplayName("授权服务启动时不因时钟 Bean 和 MVC 配置相互依赖而循环")
    void shouldCreateLicenseServiceAndClockWithoutCircularDependency() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.register(TestConfiguration.class);
            context.refresh();

            assertThat(context.getBean(LicenseService.class)).isNotNull();
            assertThat(context.getBean(Clock.class)).isNotNull();
        }
    }

    @Configuration(proxyBeanMethods = false)
    @Import({LicenseClockConfiguration.class, LicenseWebConfig.class, LicenseService.class,
            LicenseProperties.class, RuntimeEnvironment.class, LicenseFeatureGuard.class})
    static class TestConfiguration {
        @Bean
        TenantFeatureEntitlements tenantFeatureEntitlements() {
            return new TenantFeatureEntitlements() {
                @Override
                public Set<String> activeFeatureKeys(long tenantId) {
                    return Set.of();
                }

                @Override
                public void requireFeature(String featureKey) {}
            };
        }
    }
}
