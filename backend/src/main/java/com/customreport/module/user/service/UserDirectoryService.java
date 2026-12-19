/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.user.service;

import com.customreport.common.BizException;
import com.customreport.common.contract.ResourceCreationQuota;
import com.customreport.module.user.entity.SysUser;
import com.customreport.module.user.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;

/**
 * Directory-managed account lifecycle. SCIM must use this service rather than
 * the user mapper directly.
 */
@Service
@RequiredArgsConstructor
public class UserDirectoryService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final SysUserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final ResourceCreationQuota tenantQuotaService;
    private final UserAuthorizationService authorizationService;

    @Transactional
    public SysUser createScimUser(Long providerId, String externalId, String username,
                                  String realName, String email, String phone, boolean active) {
        String normalized = requireUsername(username);
        if (userMapper.countByUsernameIgnoreCase(normalized) > 0) {
            throw new BizException(409, "用户名已存在");
        }
        requireUniqueExternalId(providerId, externalId, null);
        tenantQuotaService.assertCanAddUser();
        SysUser user = new SysUser();
        user.setUsername(normalized);
        // The account never authenticates with a password; store an unknowable hash.
        user.setPasswordHash(passwordEncoder.encode(randomPassword()));
        user.setAuthSource(SysUser.AUTH_SOURCE_SCIM);
        user.setIdentityProviderId(providerId);
        user.setScimExternalId(blankToNull(externalId));
        user.setRealName(blankTo(username, defaultRealName(normalized)));
        user.setEmail(blankToNull(email));
        user.setPhone(blankToNull(phone));
        user.setStatus(active ? 1 : 0);
        user.setPermissionVersion(0);
        user.setPasswordChangeRequired(false);
        user.setCreatedAt(LocalDateTime.now());
        user.setUpdatedAt(LocalDateTime.now());
        try {
            userMapper.insert(user);
        } catch (DuplicateKeyException e) {
            throw new BizException(409, "用户名已存在");
        }
        return user;
    }

    @Transactional
    public SysUser updateScimUser(Long providerId, Long userId, String externalId, String username,
                                  String realName, String email, String phone, boolean active) {
        SysUser current = authorizationService.requireScimUser(providerId, userId);
        String normalized = requireUsername(username);
        if (!normalized.equalsIgnoreCase(current.getUsername())
                && userMapper.countByUsernameIgnoreCase(normalized) > 0) {
            throw new BizException(409, "用户名已存在");
        }
        requireUniqueExternalId(providerId, externalId, userId);

        boolean statusChanged = !Integer.valueOf(active ? 1 : 0).equals(current.getStatus());
        SysUser update = new SysUser();
        update.setId(userId);
        update.setUsername(normalized);
        update.setScimExternalId(blankToNull(externalId));
        update.setRealName(blankTo(realName, defaultRealName(normalized)));
        update.setEmail(blankToNull(email));
        update.setPhone(blankToNull(phone));
        update.setStatus(active ? 1 : 0);
        update.setUpdatedAt(LocalDateTime.now());
        try {
            userMapper.updateById(update);
        } catch (DuplicateKeyException e) {
            throw new BizException(409, "用户名已存在");
        }
        if (statusChanged) {
            authorizationService.invalidateSessions(userId);
        }
        return userMapper.selectById(userId);
    }

    @Transactional
    public void disableScimUser(Long providerId, Long userId) {
        authorizationService.requireScimUser(providerId, userId);
        SysUser update = new SysUser();
        update.setId(userId);
        update.setStatus(0);
        update.setUpdatedAt(LocalDateTime.now());
        userMapper.updateById(update);
        authorizationService.invalidateSessions(userId);
    }

    public SysUser findById(Long userId) {
        return authorizationService.findById(userId);
    }

    private String requireUsername(String username) {
        if (username == null || username.isBlank()) {
            throw new BizException(400, "用户名不能为空");
        }
        return username.trim();
    }

    private String defaultRealName(String username) {
        return username;
    }

    private String blankTo(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private void requireUniqueExternalId(Long providerId, String externalId, Long excludedId) {
        String normalized = blankToNull(externalId);
        if (normalized != null
                && userMapper.countByScimExternalId(providerId, normalized, excludedId) > 0) {
            throw new BizException(409, "SCIM externalId 已存在");
        }
    }

    private String randomPassword() {
        byte[] material = new byte[32];
        RANDOM.nextBytes(material);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(material);
    }
}
