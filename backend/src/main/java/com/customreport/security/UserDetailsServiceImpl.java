/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.security;

import com.customreport.module.user.entity.SysRole;
import com.customreport.module.user.entity.SysUser;
import com.customreport.module.user.entity.SysUserRole;
import com.customreport.module.user.mapper.SysRoleMapper;
import com.customreport.module.user.mapper.SysUserMapper;
import com.customreport.module.user.mapper.SysUserRoleMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class UserDetailsServiceImpl implements UserDetailsService {

    private final SysUserMapper userMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final SysRoleMapper roleMapper;

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        SysUser user = userMapper.selectByUsername(username);
        if (user == null) {
            throw new UsernameNotFoundException("用户不存在：" + username);
        }
        if (user.getStatus() == null || user.getStatus() != 1) {
            throw new UsernameNotFoundException("用户已禁用：" + username);
        }
        if (!SysUser.AUTH_SOURCE_PASSWORD.equals(user.getAuthSource())) {
            throw new UsernameNotFoundException("账号未启用密码登录");
        }
        List<SysUserRole> urs = userRoleMapper.selectByUserId(user.getId());
        List<String> roles = urs.stream()
                .map(ur -> roleMapper.selectById(ur.getRoleId()))
                .filter(r -> r != null)
                .map(SysRole::getCode)
                .collect(Collectors.toList());
        LoginUser loginUser = new LoginUser(user.getId(), user.getUsername(), user.getPasswordHash(), roles, true);
        loginUser.setDeptId(user.getDeptId());
        loginUser.setPasswordChangeRequired(Boolean.TRUE.equals(user.getPasswordChangeRequired()));
        return loginUser;
    }
}
