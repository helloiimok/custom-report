/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.user.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.customreport.common.BizException;
import com.customreport.module.user.entity.SysRole;
import com.customreport.module.user.entity.SysUser;
import com.customreport.module.user.entity.SysUserRole;
import com.customreport.module.user.mapper.SysRoleMapper;
import com.customreport.module.user.mapper.SysUserMapper;
import com.customreport.module.user.mapper.SysUserRoleMapper;
import com.customreport.module.permission.service.PermissionVersionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Public user authorization read/write boundary for authentication modules.
 */
@Service
@RequiredArgsConstructor
public class UserAuthorizationService {

    private static final String SUPER_ADMIN = "SUPER_ADMIN";

    private final SysUserMapper userMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final SysRoleMapper roleMapper;
    private final PermissionVersionService permissionVersionService;

    public SysUser findById(Long userId) {
        return userMapper.selectById(userId);
    }

    public SysUser findActiveById(Long userId) {
        SysUser user = findById(userId);
        return user != null && Integer.valueOf(1).equals(user.getStatus()) ? user : null;
    }

    public SysUser findByEmailIgnoreCase(String email) {
        return userMapper.selectByEmailIgnoreCase(email);
    }

    public List<String> roleCodes(Long userId) {
        List<Long> roleIds = userRoleMapper.selectByUserId(userId).stream()
            .map(SysUserRole::getRoleId)
            .toList();
        if (roleIds.isEmpty()) {
            return List.of();
        }
        return roleMapper.selectBatchIds(roleIds).stream()
            .map(SysRole::getCode)
            .toList();
    }

    public boolean isSuperAdmin(Long userId) {
        return roleCodes(userId).contains(SUPER_ADMIN);
    }

    public List<Long> requireExistingRoleIds(Collection<Long> roleIds) {
        if (roleIds == null || roleIds.isEmpty()) return List.of();
        Set<Long> distinct = new LinkedHashSet<>(roleIds);
        if (distinct.stream().anyMatch(java.util.Objects::isNull)) {
            throw new BizException(400, "角色 ID 不能为空");
        }
        List<SysRole> roles = roleMapper.selectBatchIds(distinct);
        if (roles.size() != distinct.size()) {
            throw new BizException(400, "角色不存在或已被删除");
        }
        return List.copyOf(distinct);
    }

    public void rejectSuperAdminRoleIds(Collection<Long> roleIds) {
        List<Long> existing = requireExistingRoleIds(roleIds);
        if (existing.isEmpty()) return;
        boolean forbidden = roleMapper.selectBatchIds(existing).stream()
            .map(SysRole::getCode)
            .anyMatch(SUPER_ADMIN::equals);
        if (forbidden) {
            throw new BizException(409, "自动身份同步不能授予 SUPER_ADMIN");
        }
    }

    public long countOtherActiveSuperAdmins(Long excludedUserId) {
        return userRoleMapper.countOtherActiveSuperAdmins(excludedUserId);
    }

    public Set<Long> effectiveRoleIds(Long userId, Collection<Long> manualRoleIds) {
        Set<Long> result = new LinkedHashSet<>();
        if (manualRoleIds != null) {
            result.addAll(manualRoleIds);
        }
        return result;
    }

    public Set<Long> currentRoleIds(Long userId) {
        Set<Long> result = new LinkedHashSet<>();
        userRoleMapper.selectByUserId(userId).stream()
            .map(SysUserRole::getRoleId)
            .filter(java.util.Objects::nonNull)
            .forEach(result::add);
        return result;
    }

    @Transactional
    public boolean replaceUserRoles(Long userId, Collection<Long> roleIds) {
        Set<Long> desired = roleIds == null ? Set.of() : new LinkedHashSet<>(roleIds);
        if (desired.equals(currentRoleIds(userId))) {
            return false;
        }
        userRoleMapper.deleteByUserId(userId);
        for (Long roleId : desired) {
            if (roleId == null) continue;
            SysUserRole relation = new SysUserRole();
            relation.setUserId(userId);
            relation.setRoleId(roleId);
            userRoleMapper.insert(relation);
        }
        permissionVersionService.incrementByUserId(userId);
        return true;
    }

    @Transactional
    public void markLogin(Long userId) {
        SysUser update = new SysUser();
        update.setId(userId);
        update.setLastLoginAt(LocalDateTime.now());
        userMapper.updateById(update);
    }

    @Transactional
    public void markLogin(Long userId, String authSource) {
        SysUser update = new SysUser();
        update.setId(userId);
        update.setLastLoginAt(LocalDateTime.now());
        update.setAuthSource(authSource);
        userMapper.updateById(update);
    }

    @Transactional
    public void invalidateSessions(Long userId) {
        permissionVersionService.incrementByUserId(userId);
    }

    @Transactional
    public void invalidateSessions(Collection<Long> userIds) {
        permissionVersionService.incrementByUserIds(
            userIds == null ? List.of() : List.copyOf(userIds));
    }

    public List<SysUser> findScimUsers(Long providerId, String userName, long offset, long limit) {
        return userMapper.selectScimUsersPage(
            providerId, userName, Math.max(0, offset), Math.max(1, limit));
    }

    public long countScimUsers(Long providerId, String userName) {
        return userMapper.countScimUsers(providerId, userName);
    }

    public SysUser requireScimUser(Long providerId, Long userId) {
        SysUser user = findById(userId);
        if (user == null
                || !SysUser.AUTH_SOURCE_SCIM.equals(user.getAuthSource())
                || !providerId.equals(user.getIdentityProviderId())) {
            throw new BizException(404, "SCIM 用户不存在");
        }
        return user;
    }
}
