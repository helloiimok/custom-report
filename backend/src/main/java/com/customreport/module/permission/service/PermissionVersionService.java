/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.permission.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.customreport.module.user.entity.SysUser;
import com.customreport.module.user.mapper.SysUserMapper;
import com.customreport.module.user.mapper.SysUserRoleMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;

/**
 * 权限版本号管理
 *
 * 权限变更时对受影响用户的 permission_version +1,
 * JwtAuthFilter 比对 token 中 pv 与 DB pv, 不一致则 401 强制重新登录。
 *
 * 变更入口:
 * 1. 分类授权变更 (CategoryPermissionController.setRoles) → incrementByRoleIds
 * 2. 用户角色变更 (未来) → incrementByUserId
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PermissionVersionService {

    private final SysUserMapper userMapper;
    private final SysUserRoleMapper userRoleMapper;

    /** 按角色 ID 批量递增: 影响该角色下所有在线用户 */
    public void incrementByRoleIds(List<Long> roleIds) {
        if (roleIds == null || roleIds.isEmpty()) return;
        List<Long> userIds = userRoleMapper.selectUserIdsByRoleIds(roleIds);
        incrementByUserIds(userIds);
    }

    /** 按用户 ID 批量递增 */
    public void incrementByUserIds(List<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) return;
        LambdaUpdateWrapper<SysUser> w = new LambdaUpdateWrapper<>();
        w.setSql("permission_version = permission_version + 1")
            .in(SysUser::getId, userIds);
        int rows = userMapper.update(null, w);
        log.info("权限版本号已更新: 影响 {} 个用户, 实际更新 {} 行", userIds.size(), rows);
    }

    /** 单个用户递增 */
    public void incrementByUserId(Long userId) {
        if (userId == null) return;
        incrementByUserIds(List.of(userId));
    }

    /** 租户生命周期变化后，使该租户全部已签发令牌失效。 */
    public int incrementByTenant(long tenantId) {
        int rows = userMapper.incrementPermissionVersionByTenant(tenantId);
        log.info("租户 {} 权限版本号已更新: 实际更新 {} 行", tenantId, rows);
        return rows;
    }
}
