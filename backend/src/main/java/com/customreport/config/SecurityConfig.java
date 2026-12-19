/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.config;

import com.customreport.common.R;
import com.customreport.security.DedicatedAuthenticationFilter;
import com.customreport.security.JwtAuthFilter;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthFilter jwtAuthFilter;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration cfg) throws Exception {
        return cfg.getAuthenticationManager();
    }

    /**
     * CORS 配置: 允许前端开发服务器和生产域名跨域访问。
     * 生产环境应通过 CORS_ALLOWED_ORIGINS 环境变量限制具体域名。
     */
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        // 生产环境通过环境变量配置: CORS_ALLOWED_ORIGINS=https://report.example.com
        String allowedOrigins = System.getenv("CORS_ALLOWED_ORIGINS");
        if (allowedOrigins != null && !allowedOrigins.isBlank()) {
            config.setAllowedOrigins(List.of(allowedOrigins.split(",")));
        } else {
            // 本地开发不锁定具体端口：前端 dev server 端口会随环境变化
            // (3008 留给 E2E 时改跑 3010)，写死端口曾导致浏览器 POST 登录被判定跨域并返回
            // 403 —— 而 curl 不带 Origin 头所以测不出来，表现为"密码正确也登不进去"。
            config.setAllowedOriginPatterns(List.of(
                "http://localhost:[*]",
                "http://127.0.0.1:[*]",
                "http://localhost",
                "http://127.0.0.1"
            ));
        }
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        config.setAllowCredentials(true);
        config.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http,
                                           ObjectProvider<DedicatedAuthenticationFilter.OpenApi> openApiFilters,
                                           ObjectProvider<DedicatedAuthenticationFilter.Scim> scimFilters) throws Exception {
        var openApi = openApiFilters.getIfAvailable();
        var scim = scimFilters.getIfAvailable();
        http
            .csrf(AbstractHttpConfigurer::disable)
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> {
                // 专用过滤器缺席时，即使 Controller 被误装配也不能进入增强端点。
                var openApiPaths = auth.requestMatchers("/api/open/**", "/api/v1/open/**");
                if (openApi == null) {
                    openApiPaths.denyAll();
                } else {
                    openApiPaths.permitAll();
                }
                if (scim == null) {
                    auth.requestMatchers("/api/scim/v2", "/api/scim/v2/**",
                        "/api/v1/scim/v2", "/api/v1/scim/v2/**").denyAll();
                }
                auth.requestMatchers(
                    // v1 版本化路径
                    "/api/v1/auth/login",
                    "/api/v1/auth/login-options",
                    "/api/v1/auth/sso/providers",
                    "/api/v1/auth/sso/*/authorize",
                    "/api/v1/auth/sso/callback",
                    "/api/v1/embed/**",
                    "/api/v1/embed-tokens/usage",
                    "/api/v1/dynamic-dicts/by-code/*",
                    "/api/v1/dynamic-dicts/*/options",
                    "/api/v1/dynamic-dicts/*/children",
                    "/api/v1/dynamic-dicts/*/label",
                    // 原始路径（向后兼容）
                    "/api/auth/login",
                    "/api/auth/login-options",
                    "/api/auth/sso/providers",
                    "/api/auth/sso/*/authorize",
                    "/api/auth/sso/callback",
                    "/api/embed/**",
                    "/api/embed-tokens/usage",
                    // 仅放行行政区划这两只读接口；不要恢复 /api/custom/**，
                    // 否则该前缀下将来任何新接口都会默认匿名可访问。
                    "/api/custom/region-tree",
                    "/api/custom/region-label",
                    "/api/dynamic-dicts/by-code/*",
                    "/api/dynamic-dicts/*/options",
                    "/api/dynamic-dicts/*/children",
                    "/api/dynamic-dicts/*/label",
                    // 授权状态：登录页需要展示版本与到期信息
                    "/api/license/status",
                    "/api/v1/license/status",
                    "/v3/api-docs/**",
                    "/swagger-ui/**",
                    "/swagger-ui.html",

                    "/embed/**",
                    "/*.html",
                    "/error",
                    "/actuator/health",
                    "/actuator/health/readiness",
                    "/actuator/health/liveness"
                ).permitAll().anyRequest().authenticated();
            })
            .exceptionHandling(eh -> eh
                .authenticationEntryPoint((req, resp, e) -> writeJson(resp, 401, "未登录或登录已过期"))
                .accessDeniedHandler((req, resp, e) -> writeJson(resp, 403, "无权限访问"))
            );
        if (openApi != null) {
            http.addFilterBefore(openApi, UsernamePasswordAuthenticationFilter.class);
        }
        http.addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);
        if (scim != null) {
            http.addFilterAfter(scim, JwtAuthFilter.class);
        }
        return http.build();
    }

    private void writeJson(HttpServletResponse resp, int code, String message) throws java.io.IOException {
        resp.setStatus(code == 401 ? HttpServletResponse.SC_UNAUTHORIZED : HttpServletResponse.SC_FORBIDDEN);
        resp.setContentType(MediaType.APPLICATION_JSON_VALUE);
        resp.setCharacterEncoding("UTF-8");
        resp.getWriter().write(objectMapper.writeValueAsString(R.fail(code, message)));
    }
}
