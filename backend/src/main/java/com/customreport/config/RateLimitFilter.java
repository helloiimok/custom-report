/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.config;

import com.customreport.common.R;
import com.customreport.infra.web.ClientIpResolver;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 基于 Caffeine 的滑动窗口限流 Filter。
 * <p>
 * 限流策略：
 * - 登录接口：5 次/分钟/IP（防暴力破解）
 * - Open API：30 次/分钟/IP
 * - 嵌入接口：30 次/分钟/IP
 * - 通用 API：60 次/分钟/IP
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10) // 在 JwtAuthFilter 之前执行
public class RateLimitFilter extends OncePerRequestFilter {

    private static final int DEFAULT_LOGIN_LIMIT_PER_MINUTE = 5;
    private static final int DEFAULT_LIMIT_PER_MINUTE = 60;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final ClientIpResolver clientIpResolver;
    private final int loginLimitPerMinute;
    private final int defaultLimitPerMinute;

    /** key = "ip:path_prefix", value = 当前窗口请求数 */
    private final Cache<String, AtomicInteger> requestCounts;

    /** key = "ip", value = 登录尝试次数 */
    private final Cache<String, AtomicInteger> loginAttempts;

    @Autowired
    public RateLimitFilter(ClientIpResolver clientIpResolver,
                           @Value("${security.rate-limit.login-per-minute:5}") int loginLimitPerMinute,
                           @Value("${security.rate-limit.default-per-minute:60}") int defaultLimitPerMinute) {
        this(clientIpResolver, Ticker.systemTicker(), loginLimitPerMinute, defaultLimitPerMinute);
    }

    RateLimitFilter(ClientIpResolver clientIpResolver, Ticker ticker) {
        this(clientIpResolver, ticker, DEFAULT_LOGIN_LIMIT_PER_MINUTE, DEFAULT_LIMIT_PER_MINUTE);
    }

    RateLimitFilter(ClientIpResolver clientIpResolver, Ticker ticker, int loginLimitPerMinute) {
        this(clientIpResolver, ticker, loginLimitPerMinute, DEFAULT_LIMIT_PER_MINUTE);
    }

    RateLimitFilter(ClientIpResolver clientIpResolver, Ticker ticker,
                    int loginLimitPerMinute, int defaultLimitPerMinute) {
        if (loginLimitPerMinute < 1) {
            throw new IllegalArgumentException("登录限流阈值必须大于 0");
        }
        if (defaultLimitPerMinute < 1) {
            throw new IllegalArgumentException("接口限流阈值必须大于 0");
        }
        this.clientIpResolver = clientIpResolver;
        this.loginLimitPerMinute = loginLimitPerMinute;
        this.defaultLimitPerMinute = defaultLimitPerMinute;
        this.requestCounts = Caffeine.newBuilder()
                .maximumSize(10_000)
                .expireAfterWrite(1, TimeUnit.MINUTES)
                .ticker(ticker)
                .build();
        this.loginAttempts = Caffeine.newBuilder()
                .maximumSize(5_000)
                .expireAfterWrite(1, TimeUnit.MINUTES)
                .ticker(ticker)
                .build();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {

        String ip = clientIpResolver.resolve(request);
        String path = request.getRequestURI();

        // ── 登录接口特殊限流 ──
        // 只统计"验证口令失败"的次数：
        // 1. 登录页每次加载都会先拉 /api/auth/login-options，它不消耗登录额度；
        // 2. 登录成功立即清零，避免正常用户被自己的成功登录挤掉额度；
        // 3. 计数只在本机/同一出口 IP 间累计失败，成功不计入。
        if (isLoginEndpoint(path)) {
            if (isLoginRateLimited(ip)) {
                writeRateLimitResponse(response, "登录尝试过于频繁，请 1 分钟后重试");
                return;
            }
            filterChain.doFilter(request, response);
            recordLoginOutcome(ip, response.getStatus());
            return;
        }

        // ── Open API 业务路径按 appKey 限流（在 OpenApiAuthFilter 中处理），此处跳过避免双重限流 ──
        // /api/open/auth/token 仍按 IP 限流（防 appSecret 爆破）
        if (path.startsWith("/api/open/") && !path.equals("/api/open/auth/token")) {
            filterChain.doFilter(request, response);
            return;
        }

        // ── 通用限流 ──
        int limit = resolveLimit(path);
        if (isRateLimited(ip, path, limit)) {
            writeRateLimitResponse(response, "请求过于频繁，请稍后重试");
            return;
        }

        filterChain.doFilter(request, response);
    }

    private int resolveLimit(String path) {
        if (path.startsWith("/api/open/")) return 30;   // 仅 /api/open/auth/token 走到此分支
        if (path.startsWith("/api/embed/")) return 30;
        return defaultLimitPerMinute;
    }

    /** 登录端点：/api/auth/login 及其子路径；/api/auth/login-options 不属于登录限流范围。 */
    private boolean isLoginEndpoint(String path) {
        return path.equals("/api/auth/login") || path.startsWith("/api/auth/login/");
    }

    /** 只读判断，不计数；真正的计数发生在登录结果返回之后。 */
    private boolean isLoginRateLimited(String ip) {
        AtomicInteger count = loginAttempts.getIfPresent(ip);
        return count != null && count.get() >= loginLimitPerMinute;
    }

    /** 口令错误(401)累加失败计数；登录成功(2xx)清零。 */
    private void recordLoginOutcome(String ip, int status) {
        if (status == 401) {
            loginAttempts.get(ip, k -> new AtomicInteger(0)).incrementAndGet();
        } else if (status >= 200 && status < 300) {
            loginAttempts.invalidate(ip);
        }
    }

    /**
     * 清理仅驻留在内存中的限流计数，供集成测试隔离前序用例的请求。
     */
    public void resetCountersForTests() {
        requestCounts.invalidateAll();
        loginAttempts.invalidateAll();
    }

    private boolean isRateLimited(String ip, String path, int limit) {
        // 按路径前缀分组（取前 3 段：/api/reports → /api/reports）
        String prefix = getPrefix(path);
        String key = ip + ":" + prefix;
        AtomicInteger count = requestCounts.get(key, k -> new AtomicInteger(0));
        return count.incrementAndGet() > limit;
    }

    private String getPrefix(String path) {
        String[] parts = path.split("/");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(parts.length, 3); i++) {
            sb.append(parts[i]);
            if (i < 2) sb.append("/");
        }
        return sb.toString();
    }

    private void writeRateLimitResponse(HttpServletResponse response, String message) throws IOException {
        response.setStatus(429);
        response.setHeader("Retry-After", "60");
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(R.fail(429, message)));
    }
}
