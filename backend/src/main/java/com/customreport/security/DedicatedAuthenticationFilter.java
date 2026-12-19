/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.security;

import org.springframework.web.filter.OncePerRequestFilter;

/** 专用认证过滤器的接线类型，由各渠道提供实现。 */
public abstract class DedicatedAuthenticationFilter extends OncePerRequestFilter {
    public abstract static class OpenApi extends DedicatedAuthenticationFilter {
    }

    public abstract static class Scim extends DedicatedAuthenticationFilter {
    }
}
