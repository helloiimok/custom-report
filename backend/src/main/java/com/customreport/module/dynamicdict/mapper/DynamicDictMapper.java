/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dynamicdict.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.customreport.module.dynamicdict.entity.DynamicDict;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface DynamicDictMapper extends BaseMapper<DynamicDict> {
}