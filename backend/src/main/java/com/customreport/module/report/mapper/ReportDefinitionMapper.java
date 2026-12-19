/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.report.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.customreport.module.report.entity.ReportDefinition;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface ReportDefinitionMapper extends BaseMapper<ReportDefinition> {

    @Select("SELECT COUNT(*) FROM report_definition")
    long countCurrentTenant();

    default ReportDefinition selectByCode(String code) {
        return selectPage(new Page<>(1, 1),
            new LambdaQueryWrapper<ReportDefinition>()
                .eq(ReportDefinition::getCode, code))
            .getRecords().stream().findFirst().orElse(null);
    }
}
