/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.category.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.customreport.module.category.entity.ReportCategory;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface ReportCategoryMapper extends BaseMapper<ReportCategory> {
}
