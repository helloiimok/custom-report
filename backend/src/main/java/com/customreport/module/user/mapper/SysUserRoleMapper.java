/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.user.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.customreport.module.user.entity.SysUserRole;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface SysUserRoleMapper extends BaseMapper<SysUserRole> {

    @Select("SELECT * FROM sys_user_role WHERE user_id = #{userId}")
    List<SysUserRole> selectByUserId(Long userId);

    /** 拥有指定角色 ID 的所有用户 ID (权限变更时批量更新 version 用) */
    @Select("<script>SELECT DISTINCT user_id FROM sys_user_role WHERE role_id IN " +
            "<foreach item='id' collection='roleIds' open='(' separator=',' close=')'>#{id}</foreach></script>")
    List<Long> selectUserIdsByRoleIds(@Param("roleIds") List<Long> roleIds);

    @Select("""
            SELECT COUNT(*) FROM sys_user_role ur
            JOIN sys_user u ON u.id = ur.user_id
            JOIN sys_role r ON r.id = ur.role_id
            WHERE r.code = 'SUPER_ADMIN'
              AND u.status = 1
              AND u.id <> #{excludedUserId}
            """)
    long countOtherActiveSuperAdmins(@Param("excludedUserId") Long excludedUserId);

    @Delete("DELETE FROM sys_user_role WHERE user_id = #{userId}")
    int deleteByUserId(@Param("userId") Long userId);
}
