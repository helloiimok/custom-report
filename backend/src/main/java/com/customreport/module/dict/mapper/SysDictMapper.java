/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dict.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.customreport.module.dict.entity.SysDict;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface SysDictMapper extends BaseMapper<SysDict> {

    @Select("SELECT * FROM sys_dict WHERE type_code = #{typeCode} AND status = 1 ORDER BY sort_order ASC, id ASC")
    List<SysDict> selectActiveByType(String typeCode);
}
