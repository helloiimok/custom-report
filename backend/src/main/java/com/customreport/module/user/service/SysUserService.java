/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.user.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.customreport.module.user.dto.UserVO;
import com.customreport.module.user.entity.SysUser;
import com.customreport.module.user.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class SysUserService {

    private final SysUserMapper sysUserMapper;

    /**
     * 按关键字模糊搜索用户（匹配 username 或 realName），仅返回活跃用户。
     * @param keyword  搜索关键字
     * @param limit    返回条数上限
     */
    public List<UserVO> search(String keyword, int limit) {
        if (keyword == null || keyword.isBlank()) {
            return List.of();
        }
        LambdaQueryWrapper<SysUser> query = new LambdaQueryWrapper<SysUser>()
            .eq(SysUser::getStatus, 1)
            .and(w -> w
                .like(SysUser::getUsername, keyword.trim())
                .or()
                .like(SysUser::getRealName, keyword.trim())
            );
        return sysUserMapper.selectPage(new Page<>(1, Math.max(1, Math.min(limit, 50))), query)
            .getRecords().stream()
            .map(this::toVO)
            .toList();
    }

    private UserVO toVO(SysUser user) {
        UserVO vo = new UserVO();
        vo.setId(user.getId());
        vo.setUsername(user.getUsername());
        vo.setRealName(user.getRealName());
        vo.setEmail(user.getEmail());
        vo.setDeptId(user.getDeptId());
        vo.setStatus(user.getStatus());
        return vo;
    }
}
