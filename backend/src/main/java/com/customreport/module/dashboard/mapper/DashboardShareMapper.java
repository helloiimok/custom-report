/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dashboard.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.customreport.module.dashboard.entity.DashboardShare;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface DashboardShareMapper extends BaseMapper<DashboardShare> {

    @Select("SELECT * FROM dashboard_share WHERE dashboard_id = #{dashboardId} ORDER BY created_at DESC")
    List<DashboardShare> selectByDashboardId(@Param("dashboardId") Long dashboardId);

    @Select("SELECT * FROM dashboard_share WHERE share_type = 'user' AND share_to_id = #{userId}")
    List<DashboardShare> selectByUserId(@Param("userId") Long userId);

    @Select("SELECT * FROM dashboard_share WHERE share_type = 'role' AND share_to_id IN (SELECT role_id FROM sys_user_role WHERE user_id = #{userId})")
    List<DashboardShare> selectByUserRoles(@Param("userId") Long userId);

    @Delete("DELETE FROM dashboard_share WHERE dashboard_id = #{dashboardId} AND id = #{shareId}")
    int deleteByDashboardAndId(@Param("dashboardId") Long dashboardId, @Param("shareId") Long shareId);
}