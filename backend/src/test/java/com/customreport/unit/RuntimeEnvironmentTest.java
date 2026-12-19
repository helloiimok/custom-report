/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.unit;

import com.customreport.config.RuntimeEnvironment;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("运行时环境判定")
class RuntimeEnvironmentTest {

    @Test
    @DisplayName("没有显式 profile 时使用安全默认 prod")
    void shouldUseDefaultProductionProfile() {
        MockEnvironment environment = new MockEnvironment();
        environment.setDefaultProfiles("prod");
        RuntimeEnvironment runtime = new RuntimeEnvironment(environment);

        assertThat(runtime.isProduction()).isTrue();
        assertThat(runtime.isExplicitDevelopmentProfile()).isFalse();
    }

    @Test
    @DisplayName("只有显式 active dev/test 才视为开发环境")
    void shouldRecognizeExplicitDevelopmentProfiles() {
        MockEnvironment dev = new MockEnvironment();
        dev.setActiveProfiles("dev");
        MockEnvironment test = new MockEnvironment();
        test.setActiveProfiles("test");

        assertThat(new RuntimeEnvironment(dev).isExplicitDevelopmentProfile()).isTrue();
        assertThat(new RuntimeEnvironment(test).isExplicitDevelopmentProfile()).isTrue();
        assertThat(new RuntimeEnvironment(dev).isProduction()).isFalse();
    }

    @Test
    @DisplayName("显式 prod 覆盖默认 profile")
    void shouldRecognizeExplicitProd() {
        MockEnvironment environment = new MockEnvironment();
        environment.setDefaultProfiles("dev");
        environment.setActiveProfiles("prod");
        RuntimeEnvironment runtime = new RuntimeEnvironment(environment);

        assertThat(runtime.isProduction()).isTrue();
        assertThat(runtime.isExplicitDevelopmentProfile()).isFalse();
    }

    @Test
    @DisplayName("未知 profile 按生产环境 fail-closed")
    void shouldTreatUnknownProfileAsProduction() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("staging");

        RuntimeEnvironment runtime = new RuntimeEnvironment(environment);

        assertThat(runtime.isProduction()).isTrue();
        assertThat(runtime.isExplicitDevelopmentProfile()).isFalse();
    }
}
