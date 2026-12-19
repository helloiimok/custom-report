/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.integration;

import com.customreport.common.BizException;
import com.customreport.module.auth.AuthService;
import com.customreport.module.auth.dto.LoginResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 集成测试：AuthService
 * 测试当前用户信息获取、账号登录与角色解析
 */
class AuthServiceIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private AuthService authService;

    @Test
    void shouldReturnCurrentUser() {
        mockLogin(1L, "admin", List.of("SUPER_ADMIN"));

        LoginResponse resp = authService.me();

        assertNotNull(resp);
        assertTrue(resp.getRoles().contains("SUPER_ADMIN"));
        assertEquals("PASSWORD", resp.getAuthSource());
    }

    @Test
    void shouldThrowWhenNotLoggedIn() {
        // SecurityContext is cleared in @BeforeEach
        assertThrows(BizException.class, () -> authService.me());
    }

    @Test
    void shouldLoginWithValidCredentials() {
        resetAdminPasswordForTest();
        var req = new com.customreport.module.auth.dto.LoginRequest();
        req.setTenantCode("default");
        req.setUsername("admin");
        req.setPassword(ADMIN_BASELINE_PASSWORD);
        LoginResponse resp = authService.login(req, "127.0.0.1");

        assertNotNull(resp);
        assertNotNull(resp.getToken());
        assertEquals(1L, resp.getUserId());
        assertTrue(resp.getRoles().contains("SUPER_ADMIN"));
    }

    @Test
    void shouldRejectPlatformLoginWithoutTenantCode() {
        var req = new com.customreport.module.auth.dto.LoginRequest();
        req.setUsername("admin");
        req.setPassword("admin123");

        BizException error = assertThrows(BizException.class,
            () -> authService.login(req, "127.0.0.1"));

        assertEquals(400, error.getCode());
    }

    @Test
    void loginOptionsShouldOnlyExposeModeAndRequirement() throws Exception {
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .get("/api/v1/auth/login-options"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                .status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                .jsonPath("$.data.tenantMode").value("PLATFORM"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                .jsonPath("$.data.tenantRequired").value(true))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                .jsonPath("$.data.tenantId").doesNotExist())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                .jsonPath("$.data.tenants").doesNotExist());
    }

}
