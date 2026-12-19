/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.license;

import com.customreport.common.contract.TenantFeatureEntitlements;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 商业功能拦截器。根据 {@link RequiresFeature} 注解决定是否放行。
 */
public class LicenseFeatureInterceptor implements HandlerInterceptor {

    private final LicenseFeatureGuard featureGuard;

    public LicenseFeatureInterceptor(LicenseFeatureGuard featureGuard) {
        this.featureGuard = featureGuard;
    }

    /** 兼容直接构造拦截器的测试与嵌入方；生产配置注入共享 Guard Bean。 */
    public LicenseFeatureInterceptor(LicenseService licenseService,
                                     TenantFeatureEntitlements entitlementService) {
        this(new LicenseFeatureGuard(licenseService, entitlementService));
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return true;
        }

        RequiresFeature annotation = handlerMethod.getMethodAnnotation(RequiresFeature.class);
        if (annotation == null) {
            annotation = handlerMethod.getBeanType().getAnnotation(RequiresFeature.class);
        }
        if (annotation == null) {
            return true;
        }

        // 拦截器与直接服务调用共用同一部署授权 + 租户权益判定。
        featureGuard.requireFeature(annotation.value());
        return true;
    }
}
