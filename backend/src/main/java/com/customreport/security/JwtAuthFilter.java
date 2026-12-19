/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.security;

import io.jsonwebtoken.Claims;
import com.customreport.common.BizException;
import com.customreport.common.TenantContext;
import com.customreport.common.tenant.EnabledTenantLookup;
import com.customreport.common.tenant.TenantDescriptor;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import com.customreport.module.user.entity.SysUser;
import com.customreport.module.user.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Component
@RequiredArgsConstructor
public class JwtAuthFilter extends OncePerRequestFilter {

    private static final String SCIM_PATH = "/api/scim/v2";

    private final JwtUtil jwtUtil;
    private final SysUserMapper userMapper;
    private final EnabledTenantLookup tenantLookup;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.equals(SCIM_PATH) || path.startsWith(SCIM_PATH + "/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            chain.doFilter(request, response);
            return;
        }
        String token = header.substring(7);
        if (!jwtUtil.isValid(token)) {
            chain.doFilter(request, response);
            return;
        }

        Claims claims = jwtUtil.parse(token);
        Long userId = claims.get("userId", Long.class);
        String username = claims.get("username", String.class);
        @SuppressWarnings("unchecked")
        List<String> roles = claims.get("roles", List.class);
        if (roles == null) roles = List.of();

        // Open API tokens identify integration_app records, not sys_user rows.
        // OpenApiAuthFilter resolves their tenant and owns the full filter-chain scope.
        if (roles.contains("APP")) {
            chain.doFilter(request, response);
            return;
        }

        TenantDescriptor tenant;
        try {
            tenant = tenantLookup.requireEnabled(jwtUtil.parseTenantId(claims));
        } catch (BizException e) {
            writeJson(response, e.getCode(), e.getMessage());
            return;
        }

        try (TenantContext.Scope ignored = TenantContext.open(tenant.id(), tenant.code())) {
            if (!authenticateUser(request, response, claims, userId, username, roles)) {
                return;
            }
            // TenantContext must remain active while controllers, SQL and audit callbacks run.
            chain.doFilter(request, response);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private boolean authenticateUser(HttpServletRequest request, HttpServletResponse response,
                                     Claims claims, Long userId, String username, List<String> roles) {
        try {
            int tokenPv = jwtUtil.parsePermissionVersion(claims);
            SysUser sysUser = userMapper.selectAuthUserById(userId);
            if (sysUser == null || !Integer.valueOf(1).equals(sysUser.getStatus())) {
                log.info("用户不存在或已失效, token 拒绝 userId={}", userId);
                writeUnauthorized(response, "用户不存在或已失效，请重新登录");
                return false;
            }
            int dbPv = sysUser.getPermissionVersion() != null ? sysUser.getPermissionVersion() : 0;
            if (dbPv != tokenPv) {
                log.info("权限已变更, token 失效 userId={} tokenPv={}", userId, tokenPv);
                writeUnauthorized(response, "权限已变更，请重新登录");
                return false;
            }

            LoginUser user = new LoginUser(userId, username, null, roles, true);
            user.setDeptId(sysUser.getDeptId());
            user.setTenantId(TenantContext.requireTenantId());
            user.setTenantCode(TenantContext.requireScope().tenantCode());
            user.setPasswordChangeRequired(Boolean.TRUE.equals(sysUser.getPasswordChangeRequired()));
            if (user.isPasswordChangeRequired() && !isPasswordChangePath(request)) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write("{\"code\":403,\"message\":\"首次登录必须先修改密码\",\"data\":null}");
                return false;
            }
            var authorities = roles.stream()
                    .map(r -> new SimpleGrantedAuthority("ROLE_" + r))
                    .collect(Collectors.toList());
            var auth = new UsernamePasswordAuthenticationToken(user, null, authorities);
            auth.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
            SecurityContextHolder.getContext().setAuthentication(auth);
            return true;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private void writeUnauthorized(HttpServletResponse response, String message) throws IOException {
        writeJson(response, HttpServletResponse.SC_UNAUTHORIZED, message);
    }

    private void writeJson(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        String safe = message == null ? "" : message.replace("\\", "\\\\").replace("\"", "\\\"");
        response.getWriter().write("{\"code\":" + status + ",\"message\":\"" + safe + "\",\"data\":null}");
    }

    private boolean isPasswordChangePath(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.equals("/api/auth/me")
                || path.equals("/api/v1/auth/me")
                || path.equals("/api/auth/change-password")
                || path.equals("/api/v1/auth/change-password")
                || path.equals("/api/auth/logout")
                || path.equals("/api/v1/auth/logout");
    }
}
