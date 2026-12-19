/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.license;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 注册授权拦截器。拦截全部 /api/** 请求，只对标注了
 * {@link RequiresFeature} 的处理器生效。
 */
@Configuration
@RequiredArgsConstructor
public class LicenseWebConfig implements WebMvcConfigurer {

    private final LicenseFeatureGuard featureGuard;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new LicenseFeatureInterceptor(featureGuard))
                .addPathPatterns("/api/**");
    }
}
