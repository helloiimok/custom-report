/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.config;

import com.customreport.security.JwtAuthFilter;
import com.customreport.security.JwtUtil;
import com.customreport.module.user.mapper.SysUserMapper;
import com.customreport.common.tenant.EnabledTenantLookup;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import static org.mockito.Mockito.mock;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;

@SpringJUnitConfig(SecurityFilterBoundaryTest.TestConfig.class)
@WebAppConfiguration
class SecurityFilterBoundaryTest {
    @Autowired private WebApplicationContext context;

    @ParameterizedTest
    @ValueSource(strings = {"/api/open/reports", "/api/v1/open/reports", "/api/scim/v2/Users", "/api/v1/scim/v2/Users"})
    void rejectsProtectedPathsWithoutTheirDedicatedFilter(String path) throws Exception {
        var mvc = webAppContextSetup(context).addFilters(new ApiVersionFilter()).apply(springSecurity()).build();
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        mvc.perform(get(path).with(user("sample").roles("SUPER_ADMIN", "APP", "SCIM")))
                .andExpect(status().isForbidden());
    }

    @Test
    void doesNotExposeTokenEndpointWithoutOpenApiFilter() throws Exception {
        var mvc = webAppContextSetup(context).addFilters(new ApiVersionFilter()).apply(springSecurity()).build();
        mvc.perform(post("/api/v1/open/auth/token")).andExpect(status().isUnauthorized());
    }

    @Test
    void preservesPublicLoginPathWithOnlySharedAuthentication() throws Exception {
        var mvc = webAppContextSetup(context).addFilters(new ApiVersionFilter()).apply(springSecurity()).build();
        mvc.perform(get("/api/v1/auth/login-options")).andExpect(status().isOk())
                .andExpect(content().string("login options"));
    }

    @Test
    void keepsRegionEndpointsPublicForEmbedAndDictionarySelectors() throws Exception {
        var mvc = webAppContextSetup(context).addFilters(new ApiVersionFilter()).apply(springSecurity()).build();
        // EmbedView.vue 走 /api/v1/custom/region-label（经 ApiVersionFilter 重写），
        // DynamicDict.vue 配置的外部下拉走 /api/custom/region-tree，二者都必须匿名可用。
        mvc.perform(get("/api/custom/region-tree")).andExpect(status().isOk())
                .andExpect(content().string("region tree"));
        mvc.perform(get("/api/v1/custom/region-label").param("value", "360321"))
                .andExpect(status().isOk()).andExpect(content().string("region label"));
    }

    @Test
    void requiresAuthenticationForOtherPathsUnderApiCustom() throws Exception {
        var mvc = webAppContextSetup(context).addFilters(new ApiVersionFilter()).apply(springSecurity()).build();
        // 不能因为新增区域接口就把 /api/custom/** 整体放行，新端点默认必须登录。
        mvc.perform(get("/api/custom/internal-only")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/custom/internal-only")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/custom/internal-only").with(user("sample").roles("SUPER_ADMIN")))
                .andExpect(status().isOk());
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    @org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
    @Import({SecurityConfig.class, SampleEndpoints.class})
    static class TestConfig {
        @Bean
        JwtAuthFilter jwtAuthFilter() {
            return new JwtAuthFilter(mock(JwtUtil.class), mock(SysUserMapper.class), mock(EnabledTenantLookup.class));
        }
    }

    @RestController
    static class SampleEndpoints {
        @GetMapping({"/api/open/reports", "/api/scim/v2/Users"})
        String protectedResource() {
            return "protected";
        }

        @PostMapping("/api/open/auth/token")
        String issueToken() {
            return "token endpoint";
        }

        @GetMapping("/api/auth/login-options")
        String loginOptions() {
            return "login options";
        }

        @GetMapping("/api/custom/region-tree")
        String regionTree() {
            return "region tree";
        }

        @GetMapping("/api/custom/region-label")
        String regionLabel() {
            return "region label";
        }

        @GetMapping("/api/custom/internal-only")
        String internalOnly() {
            return "internal";
        }
    }
}
