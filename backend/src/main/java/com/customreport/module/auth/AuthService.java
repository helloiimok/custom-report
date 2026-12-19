/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.auth;

import com.customreport.common.BizException;
import com.customreport.common.TenantContext;
import com.customreport.common.contract.UpstreamLogoutUrlResolver;
import com.customreport.common.tenant.EnabledTenantLookup;
import com.customreport.common.tenant.TenantDescriptor;
import com.customreport.config.TenantDeploymentProperties;
import com.customreport.module.auth.dto.LoginRequest;
import com.customreport.module.auth.dto.LoginOptionsResponse;
import com.customreport.module.auth.dto.LoginResponse;
import com.customreport.module.auth.dto.LogoutResponse;
import com.customreport.module.user.entity.SysUser;
import com.customreport.module.user.mapper.SysUserMapper;
import com.customreport.module.user.service.UserAuthorizationService;
import com.customreport.security.JwtUtil;
import com.customreport.security.LoginUser;
import lombok.extern.slf4j.Slf4j;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private final AuthenticationManager authenticationManager;
    private final SysUserMapper userMapper;
    private final JwtUtil jwtUtil;
    private final PasswordEncoder passwordEncoder;
    private final EnabledTenantLookup tenantLookup;
    private final TenantDeploymentProperties tenantDeployment;
    private final LoginTenantResolver loginTenantResolver;
    private final UserAuthorizationService authorizationService;
    private final UpstreamLogoutUrlResolver upstreamLogoutUrlResolver;

    @Value("${jwt.expire-minutes}")
    private long expireMinutes;

    public LoginOptionsResponse loginOptions() {
        return new LoginOptionsResponse(tenantDeployment.getMode().name(),
            !tenantDeployment.isSingleTenant());
    }

    public LoginResponse login(LoginRequest req, String ip) {
        TenantDescriptor tenant = loginTenantResolver.resolve(req.getTenantCode());
        return TenantContext.runAs(tenant.id(), tenant.code(), () -> loginInTenant(req, ip, tenant));
    }

    private LoginResponse loginInTenant(LoginRequest req, String ip, TenantDescriptor tenant) {
        try {
            Authentication auth = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(req.getUsername(), req.getPassword()));
            SecurityContextHolder.getContext().setAuthentication(auth);

            LoginUser user = (LoginUser) auth.getPrincipal();
            List<String> roles = rolesOf(user.getRoles());

            SysUser dbUser = userMapper.selectById(user.getUserId());
            int pv = dbUser != null && dbUser.getPermissionVersion() != null
                ? dbUser.getPermissionVersion() : 0;
            String token = jwtUtil.generate(user.getUserId(), user.getUsername(), roles, pv,
                tenant.id(), tenant.code());

            SysUser u = new SysUser();
            u.setId(user.getUserId());
            u.setLastLoginAt(LocalDateTime.now());
            userMapper.updateById(u);

            return new LoginResponse(token, user.getUserId(), user.getUsername(),
                    tenant.code(), dbUser.getAuthSource(), dbUser.getRealName(), roles,
                    expireMinutes * 60,
                    Boolean.TRUE.equals(dbUser.getPasswordChangeRequired()));
        } catch (BadCredentialsException e) {
            throw new BizException(401, "用户名或密码错误");
        } catch (Exception e) {
            throw new BizException(401, "登录失败：" + e.getMessage());
        }
    }

    public LoginResponse me() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof LoginUser user)) {
            throw new BizException(401, "未登录");
        }
        SysUser u = userMapper.selectById(user.getUserId());
        List<String> roles = rolesOf(user.getRoles());
        TenantContext.TenantScope scope = TenantContext.requireScope();
        return new LoginResponse(null, u.getId(), u.getUsername(),
                tenantLookup.requireEnabled(scope.tenantId()).code(),
                u.getAuthSource(), u.getRealName(), roles, expireMinutes * 60,
                Boolean.TRUE.equals(u.getPasswordChangeRequired()));
    }

    public void changePassword(String oldPassword, String newPassword) {
        LoginUser user = getCurrentUser();
        SysUser dbUser = userMapper.selectById(user.getUserId());
        if (dbUser == null) {
            throw new BizException(401, "用户不存在");
        }
        if (!SysUser.AUTH_SOURCE_PASSWORD.equals(dbUser.getAuthSource())) {
            throw new BizException(409, "目录账号请在身份提供方修改密码");
        }
        if (!passwordEncoder.matches(oldPassword, dbUser.getPasswordHash())) {
            throw new BizException(400, "旧密码错误");
        }
        if (passwordEncoder.matches(newPassword, dbUser.getPasswordHash())) {
            throw new BizException(400, "新密码不能与旧密码相同");
        }
        if (!isValidPassword(newPassword)) {
            throw new BizException(400, "密码长度至少12位，且包含大写字母、小写字母、数字和特殊字符");
        }
        SysUser u = new SysUser();
        u.setId(user.getUserId());
        u.setPasswordHash(passwordEncoder.encode(newPassword));
        u.setPasswordChangeRequired(false);
        u.setUpdatedAt(LocalDateTime.now());
        userMapper.updateById(u);
        authorizationService.invalidateSessions(user.getUserId());
        log.info("用户 {} 已修改密码", user.getUsername());
    }

    public LogoutResponse logout() {
        LoginUser user = getCurrentUser();
        String endSessionUrl = upstreamLogoutUrlResolver.endSessionUrl(user.getUserId());
        authorizationService.invalidateSessions(user.getUserId());
        log.info("用户 {} 已退出登录", user.getUsername());
        return new LogoutResponse(endSessionUrl);
    }

    private boolean isValidPassword(String pwd) {
        if (pwd == null || pwd.length() < 12) return false;
        boolean hasUpper = false, hasLower = false, hasDigit = false, hasSpecial = false;
        for (char c : pwd.toCharArray()) {
            if (Character.isUpperCase(c)) hasUpper = true;
            else if (Character.isLowerCase(c)) hasLower = true;
            else if (Character.isDigit(c)) hasDigit = true;
            else hasSpecial = true;
        }
        return hasUpper && hasLower && hasDigit && hasSpecial;
    }

    private LoginUser getCurrentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof LoginUser user)) {
            throw new BizException(401, "未登录");
        }
        return user;
    }

    private List<String> rolesOf(List<String> raw) {
        return raw.stream()
                .map(r -> r.startsWith("ROLE_") ? r.substring(5) : r)
                .collect(Collectors.toList());
    }
}
