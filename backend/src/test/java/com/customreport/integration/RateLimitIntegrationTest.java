/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.integration;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 登录限流集成测试。
 *
 * <p>限流语义（见 RateLimitFilter）：只统计口令失败(401)次数，登录成功清零，
 * /api/auth/login-options 不占用额度。因此下面的用例用错误口令累积失败次数。
 */
class RateLimitIntegrationTest extends AbstractIntegrationTest {

    private static final String WRONG_PASSWORD = "wrong-password-for-rate-limit";
    private static final String CORRECT_PASSWORD = "admin123";

    @Test
    void loginRateLimitIgnoresSpoofedForwardedAddressForDirectClient() throws Exception {
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(loginRequest("203.0.113.50", "198.51.100." + i, WRONG_PASSWORD))
                .andExpect(status().isUnauthorized());
        }

        mockMvc.perform(loginRequest("203.0.113.50", "192.0.2.99", WRONG_PASSWORD))
            .andExpect(status().isTooManyRequests())
            .andExpect(header().string("Retry-After", "60"))
            .andExpect(jsonPath("$.code").value(429));
    }

    @Test
    void trustedProxyUsesForwardedClientForRateLimit() throws Exception {
        for (int i = 0; i < 6; i++) {
            mockMvc.perform(loginRequest("127.0.0.1", "198.51.100.60", WRONG_PASSWORD))
                .andExpect(i < 5 ? status().isUnauthorized() : status().isTooManyRequests());
        }
    }

    @Test
    void successfulLoginClearsFailureCounter() throws Exception {
        resetAdminPasswordForTest();
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(loginRequest("198.51.100.70", "198.51.100.71", WRONG_PASSWORD))
                .andExpect(status().isUnauthorized());
        }

        // 额度耗尽后的错误口令会被拦截
        mockMvc.perform(loginRequest("198.51.100.70", "198.51.100.71", WRONG_PASSWORD))
            .andExpect(status().isTooManyRequests());

        // 正常用户不应被自己上次的错误尝试锁死：换一个 IP 验证成功登录会清零
        mockMvc.perform(loginRequest("198.51.100.80", "198.51.100.80", WRONG_PASSWORD))
            .andExpect(status().isUnauthorized());
        mockMvc.perform(loginRequest("198.51.100.80", "198.51.100.80", CORRECT_PASSWORD))
            .andExpect(status().isOk());
        mockMvc.perform(loginRequest("198.51.100.80", "198.51.100.80", WRONG_PASSWORD))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void loginOptionsDoesNotConsumeLoginQuota() throws Exception {
        for (int i = 0; i < 8; i++) {
            mockMvc.perform(get("/api/auth/login-options"))
                .andExpect(status().isOk());
        }

        for (int i = 0; i < 5; i++) {
            mockMvc.perform(loginRequest("203.0.113.60", "203.0.113.60", WRONG_PASSWORD))
                .andExpect(status().isUnauthorized());
        }
        mockMvc.perform(loginRequest("203.0.113.60", "203.0.113.60", WRONG_PASSWORD))
            .andExpect(status().isTooManyRequests());
    }

    private MockHttpServletRequestBuilder loginRequest(String remoteAddress, String forwardedFor,
                                                       String password) {
        return post("/api/auth/login")
            .with(request -> {
                request.setRemoteAddr(remoteAddress);
                request.addHeader("X-Forwarded-For", forwardedFor);
                return request;
            })
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"tenantCode":"default","username":"admin","password":"%s"}
                """.formatted(password));
    }
}
