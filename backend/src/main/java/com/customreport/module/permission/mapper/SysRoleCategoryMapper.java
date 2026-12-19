/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.permission.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.customreport.module.permission.entity.SysRoleCategory;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface SysRoleCategoryMapper extends BaseMapper<SysRoleCategory> {

    @Select("SELECT category_id FROM sys_role_category WHERE role_id = #{roleId}")
    List<Long> selectCategoryIdsByRoleId(@Param("roleId") Long roleId);

    @Select("SELECT role_id FROM sys_role_category WHERE category_id = #{categoryId}")
    List<Long> selectRoleIdsByCategoryId(@Param("categoryId") Long categoryId);

    @Delete("DELETE FROM sys_role_category WHERE category_id = #{categoryId}")
    int deleteByCategoryId(@Param("categoryId") Long categoryId);
}
