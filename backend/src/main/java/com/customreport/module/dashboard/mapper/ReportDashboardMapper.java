/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dashboard.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.customreport.module.dashboard.entity.ReportDashboard;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface ReportDashboardMapper extends BaseMapper<ReportDashboard> {

    @Select("SELECT COUNT(*) FROM report_dashboard")
    long countCurrentTenant();

    default ReportDashboard selectByCode(String code) {
        return selectPage(new Page<>(1, 1),
            new LambdaQueryWrapper<ReportDashboard>()
                .eq(ReportDashboard::getCode, code))
            .getRecords().stream().findFirst().orElse(null);
    }
}
