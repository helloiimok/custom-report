/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dashboard.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.customreport.module.dashboard.entity.ReportDashboardWidget;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ReportDashboardWidgetMapper extends BaseMapper<ReportDashboardWidget> {
    @Select("SELECT * FROM report_dashboard_widget WHERE dashboard_id = #{dashboardId} ORDER BY sort_order, id")
    List<ReportDashboardWidget> selectByDashboardId(@Param("dashboardId") Long dashboardId);

    @Delete("DELETE FROM report_dashboard_widget WHERE dashboard_id = #{dashboardId}")
    int deleteByDashboardId(@Param("dashboardId") Long dashboardId);
}
