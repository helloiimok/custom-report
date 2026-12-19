/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dataset.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.customreport.module.dataset.entity.ReportDataset;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface ReportDatasetMapper extends BaseMapper<ReportDataset> {

    default ReportDataset selectByCode(String code) {
        return selectPage(new Page<>(1, 1),
            new LambdaQueryWrapper<ReportDataset>()
                .eq(ReportDataset::getCode, code))
            .getRecords().stream().findFirst().orElse(null);
    }

    default ReportDataset selectByName(String name) {
        return selectPage(new Page<>(1, 1),
            new LambdaQueryWrapper<ReportDataset>()
                .eq(ReportDataset::getName, name))
            .getRecords().stream().findFirst().orElse(null);
    }
}
