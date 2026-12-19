/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * API 版本路由 Filter。
 * <p>
 * 将 {@code /api/v1/xxx} 重写为 {@code /api/xxx}，Controller 无需感知版本号。
 * <p>
 * 当需要 v2 时，只需新增 v2 Controller（映射到 /api/v2/xxx），
 * 本 Filter 自动将 /api/v2/xxx 重写为 /api/v2/xxx（不剥离）。
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 5) // 在 RateLimitFilter 之前
public class ApiVersionFilter extends OncePerRequestFilter {

    private static final String VERSION_PREFIX = "/api/v1";
    private static final String API_PREFIX = "/api";

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {

        String uri = request.getRequestURI();

        // 只处理 /api/v1/* 路径，重写为 /api/*
        if (uri.startsWith(VERSION_PREFIX + "/") || uri.equals(VERSION_PREFIX)) {
            String newUri = API_PREFIX + uri.substring(VERSION_PREFIX.length());
            log.debug("API 版本重写: {} → {}", uri, newUri);
            filterChain.doFilter(new VersionedRequest(request, newUri), response);
            return;
        }

        // /api/* (无版本前缀) 直接放行，保持向后兼容
        filterChain.doFilter(request, response);
    }

    /**
     * 包装请求，替换 URI。
     */
    private static class VersionedRequest extends HttpServletRequestWrapper {
        private final String newUri;

        VersionedRequest(HttpServletRequest request, String newUri) {
            super(request);
            this.newUri = newUri;
        }

        @Override
        public String getRequestURI() {
            return newUri;
        }

        @Override
        public String getServletPath() {
            return newUri;
        }
    }
}
