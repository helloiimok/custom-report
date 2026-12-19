/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.config;

import com.customreport.infra.web.ClientIpResolver;
import com.github.benmanes.caffeine.cache.Ticker;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RateLimitFilterTest {

    private final ClientIpResolver resolver = new ClientIpResolver("10.0.0.10");
    private final AtomicLong nanoTime = new AtomicLong();
    private final Ticker ticker = nanoTime::get;
    /** 认证成功：控制器返回 200。 */
    private final FilterChain loginOk = statusOf(200);
    /** 口令错误：控制器返回 401。 */
    private final FilterChain loginFailed = statusOf(401);
    private final FilterChain passThrough = (request, response) -> {};

    // ── 通用接口限流：阈值可配置 ──

    /**
     * 通用阈值必须能配置：e2e 全量跑一分钟内打在同一个路径前缀上的请求远超 60 次，
     * 写死会让用例随机拿到 429，看起来像页面超时。
     */
    @Test
    void defaultLimitIsConfigurable() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(resolver, ticker, 5, 500);

        for (int i = 0; i < 120; i++) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(apiRequest("10.0.0.20"), response, passThrough);
            assertEquals(200, response.getStatus(), "第 " + (i + 1) + " 次请求不该被限流");
        }
    }

    @Test
    void defaultLimitStillRejectsBeyondThreshold() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(resolver, ticker, 5, 3);

        for (int i = 0; i < 3; i++) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(apiRequest("10.0.0.20"), response, passThrough);
            assertEquals(200, response.getStatus());
        }

        MockHttpServletResponse blocked = new MockHttpServletResponse();
        filter.doFilter(apiRequest("10.0.0.20"), blocked, passThrough);

        assertEquals(429, blocked.getStatus());
        assertEquals("60", blocked.getHeader("Retry-After"));
    }

    @Test
    void defaultLimitMustBePositive() {
        IllegalArgumentException error = org.junit.jupiter.api.Assertions.assertThrows(
            IllegalArgumentException.class,
            () -> new RateLimitFilter(resolver, ticker, 5, 0));
        assertEquals("接口限流阈值必须大于 0", error.getMessage());
    }

    // ── 登录限流：只统计口令失败 ──

    @Test
    void successfulLoginsDoNotConsumeQuota() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(resolver, ticker);

        // 正常用户连续登录（含刷新重登）不应被自己的成功请求挤掉额度
        for (int i = 0; i < 10; i++) {
            assertEquals(200, invoke(filter, loginRequest("203.0.113.10", null), loginOk).getStatus());
        }
    }

    @Test
    void failedLoginsAreLimitedAndReportRetryAfter() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(resolver, ticker);

        for (int i = 0; i < 5; i++) {
            assertEquals(401, invoke(filter, loginRequest("203.0.113.10", null), loginFailed).getStatus());
        }

        // 第 6 次即便口令正确也会先被拦下，不再打到认证逻辑
        MockHttpServletResponse blocked = invoke(filter, loginRequest("203.0.113.10", null), loginOk);
        assertEquals(429, blocked.getStatus());
        assertEquals("60", blocked.getHeader("Retry-After"));
    }

    @Test
    void successfulLoginResetsFailureCounter() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(resolver, ticker);

        for (int i = 0; i < 4; i++) {
            assertEquals(401, invoke(filter, loginRequest("203.0.113.10", null), loginFailed).getStatus());
        }
        assertEquals(200, invoke(filter, loginRequest("203.0.113.10", null), loginOk).getStatus());

        // 成功后计数清零，用户可以继续输错 5 次
        for (int i = 0; i < 5; i++) {
            assertEquals(401, invoke(filter, loginRequest("203.0.113.10", null), loginFailed).getStatus());
        }
        assertEquals(429, invoke(filter, loginRequest("203.0.113.10", null), loginFailed).getStatus());
    }

    @Test
    void loginOptionsDoesNotConsumeLoginQuota() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(resolver, ticker);

        // 登录页每次加载都会拉取租户/登录选项，不能被算成一次登录尝试
        for (int i = 0; i < 10; i++) {
            assertEquals(200, invoke(filter, loginOptionsRequest("203.0.113.10"), loginOk).getStatus());
        }
        for (int i = 0; i < 5; i++) {
            assertEquals(401, invoke(filter, loginRequest("203.0.113.10", null), loginFailed).getStatus());
        }
        assertEquals(429, invoke(filter, loginRequest("203.0.113.10", null), loginFailed).getStatus());
    }

    @Test
    void loginLimitCannotBeBypassedWithForgedForwardedAddresses() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(resolver, ticker);

        // 203.0.113.10 不是可信代理，X-Forwarded-For 一律忽略
        for (int i = 0; i < 5; i++) {
            assertEquals(401, invoke(
                filter, loginRequest("203.0.113.10", "198.51.100." + i), loginFailed).getStatus());
        }

        MockHttpServletResponse blocked = invoke(
            filter, loginRequest("203.0.113.10", "192.0.2.1"), loginFailed);
        assertEquals(429, blocked.getStatus());
        assertEquals("60", blocked.getHeader("Retry-After"));
    }

    @Test
    void trustedProxyKeepsSeparateLimitsForDifferentClients() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(resolver, ticker);

        for (int i = 0; i < 5; i++) {
            assertEquals(401, invoke(filter, loginRequest("10.0.0.10", "198.51.100.20"), loginFailed).getStatus());
            assertEquals(401, invoke(filter, loginRequest("10.0.0.10", "198.51.100.21"), loginFailed).getStatus());
        }

        assertEquals(429, invoke(filter, loginRequest("10.0.0.10", "198.51.100.20"), loginFailed).getStatus());
        assertEquals(429, invoke(filter, loginRequest("10.0.0.10", "198.51.100.21"), loginFailed).getStatus());
    }

    @Test
    void configuredLoginLimitIsApplied() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(resolver, ticker, 10);

        for (int i = 0; i < 10; i++) {
            assertEquals(401, invoke(filter, loginRequest("203.0.113.10", null), loginFailed).getStatus());
        }

        assertEquals(429, invoke(filter, loginRequest("203.0.113.10", null), loginFailed).getStatus());
    }

    @Test
    void loginLimitRecoversAfterWindowExpires() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(resolver, ticker);

        for (int i = 0; i < 5; i++) {
            assertEquals(401, invoke(filter, loginRequest("203.0.113.10", null), loginFailed).getStatus());
        }
        assertEquals(429, invoke(filter, loginRequest("203.0.113.10", null), loginFailed).getStatus());

        nanoTime.addAndGet(61_000_000_000L);

        assertEquals(200, invoke(filter, loginRequest("203.0.113.10", null), loginOk).getStatus());
    }

    // ── 通用 API 限流 ──

    @Test
    void genericApiLimitIsAppliedAtSixtyRequests() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(resolver, ticker);

        for (int i = 0; i < 60; i++) {
            assertEquals(200, invoke(filter, apiRequest("203.0.113.10")).getStatus());
        }
        assertEquals(429, invoke(filter, apiRequest("203.0.113.10")).getStatus());
    }

    @Test
    void genericLimitRecoversAfterWindowExpires() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(resolver, ticker);

        for (int i = 0; i < 60; i++) {
            assertEquals(200, invoke(filter, apiRequest("203.0.113.10")).getStatus());
        }
        assertEquals(429, invoke(filter, apiRequest("203.0.113.10")).getStatus());

        nanoTime.addAndGet(61_000_000_000L);

        assertEquals(200, invoke(filter, apiRequest("203.0.113.10")).getStatus());
    }

    @Test
    void concurrentRequestsDoNotLoseCounts() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(resolver, ticker);
        ExecutorService executor = Executors.newFixedThreadPool(8);
        try {
            List<Callable<Integer>> tasks = new ArrayList<>();
            for (int i = 0; i < 80; i++) {
                tasks.add(() -> invoke(filter, apiRequest("203.0.113.10")).getStatus());
            }

            int success = 0;
            int limited = 0;
            for (Future<Integer> result : executor.invokeAll(tasks)) {
                int status = result.get();
                if (status == 200) success++;
                if (status == 429) limited++;
            }

            assertEquals(60, success);
            assertEquals(20, limited);
        } finally {
            executor.shutdownNow();
        }
    }

    private MockHttpServletResponse invoke(RateLimitFilter filter,
                                           MockHttpServletRequest request) throws Exception {
        return invoke(filter, request, passThrough);
    }

    private MockHttpServletResponse invoke(RateLimitFilter filter,
                                           MockHttpServletRequest request,
                                           FilterChain chain) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, chain);
        return response;
    }

    /** 模拟认证结果：被调用的下游直接写状态码。 */
    private static FilterChain statusOf(int status) {
        return (request, response) -> ((MockHttpServletResponse) response).setStatus(status);
    }

    private MockHttpServletRequest loginRequest(String remoteAddress, String forwardedFor) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/login");
        request.setRemoteAddr(remoteAddress);
        if (forwardedFor != null) {
            request.addHeader("X-Forwarded-For", forwardedFor);
        }
        return request;
    }

    private MockHttpServletRequest loginOptionsRequest(String remoteAddress) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/auth/login-options");
        request.setRemoteAddr(remoteAddress);
        return request;
    }

    private MockHttpServletRequest apiRequest(String remoteAddress) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/reports");
        request.setRemoteAddr(remoteAddress);
        return request;
    }
}
