/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.license;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/** 提供系统本地日期时钟；独立于依赖 LicenseService 的 MVC 配置，避免形成 Bean 循环。 */
@Configuration(proxyBeanMethods = false)
public class LicenseClockConfiguration {

    @Bean
    public Clock licenseClock() {
        return Clock.systemDefaultZone();
    }
}
