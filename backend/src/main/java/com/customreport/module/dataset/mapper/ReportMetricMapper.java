/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dataset.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.customreport.module.dataset.entity.ReportMetric;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface ReportMetricMapper extends BaseMapper<ReportMetric> {

    default ReportMetric selectByCode(String code) {
        return selectPage(new Page<>(1, 1),
            new LambdaQueryWrapper<ReportMetric>()
                .eq(ReportMetric::getCode, code))
            .getRecords().stream().findFirst().orElse(null);
    }
}
