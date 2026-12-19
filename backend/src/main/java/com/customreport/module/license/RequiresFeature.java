/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.license;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标记接口/控制器需要的商业功能。未授权时由 {@link LicenseFeatureInterceptor}
 * 拦截并返回 403 与中文提示。
 * <p>
 * 可以打在类上（整个控制器）或方法上（单个接口），方法上的优先级更高。
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequiresFeature {

    LicenseFeature value();
}
