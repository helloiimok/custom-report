/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.config;

import lombok.RequiredArgsConstructor;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.Arrays;

/**
 * 统一判定运行时环境。
 * <p>
 * 未显式激活 profile 时使用 application.yml 的 default profiles，避免把安全默认的 prod
 * 误判为开发环境。只有显式激活 dev/test 才视为开发环境。
 */
@Component
@RequiredArgsConstructor
public class RuntimeEnvironment {

    private final Environment environment;

    public boolean isExplicitDevelopmentProfile() {
        return matchesActiveProfile("dev") || matchesActiveProfile("test");
    }

    public boolean isProduction() {
        // Fail closed for unknown profiles such as staging: only explicit dev/test are non-production.
        return !isExplicitDevelopmentProfile();
    }

    private boolean matchesActiveProfile(String expected) {
        return Arrays.stream(environment.getActiveProfiles())
                .anyMatch(profile -> expected.equalsIgnoreCase(profile));
    }
}
