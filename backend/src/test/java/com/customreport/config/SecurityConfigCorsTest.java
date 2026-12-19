/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.cors.CorsConfiguration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * 本地开发默认 CORS 白名单回归测试。
 * <p>
 * 背景：白名单曾写死 localhost:3008/5173，而前端 dev server 实际跑在别的端口
 * （如 3010），浏览器 POST 登录被 Spring 判定为跨域直接 403 —— 表现为
 * "账号密码正确也登不进去"，curl 因不带 Origin 头却一切正常。
 */
class SecurityConfigCorsTest {

    private CorsConfiguration config;

    @BeforeEach
    void setUp() {
        // 该用例只验证"未配置环境变量"时的默认行为
        assumeTrue(System.getenv("CORS_ALLOWED_ORIGINS") == null,
            "配置了 CORS_ALLOWED_ORIGINS，跳过默认白名单用例");
        SecurityConfig securityConfig = new SecurityConfig(null);
        config = (CorsConfiguration) securityConfig.corsConfigurationSource()
            .getCorsConfiguration(new org.springframework.mock.web.MockHttpServletRequest());
    }

    @Test
    void anyLocalhostPortIsAllowedInDevelopment() {
        assertEquals("http://127.0.0.1:3010", config.checkOrigin("http://127.0.0.1:3010"));
        assertEquals("http://localhost:3010", config.checkOrigin("http://localhost:3010"));
        assertEquals("http://localhost:3008", config.checkOrigin("http://localhost:3008"));
        assertEquals("http://localhost:5173", config.checkOrigin("http://localhost:5173"));
        assertEquals("http://localhost", config.checkOrigin("http://localhost"));
    }

    @Test
    void foreignOriginsAreStillRejected() {
        assertNull(config.checkOrigin("https://report.example.com"));
        assertNull(config.checkOrigin("http://localhost.evil.example:3010"));
        assertNull(config.checkOrigin("http://127.0.0.1.evil.example"));
    }
}
