/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.permission.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.customreport.module.permission.entity.SysRoleReport;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Collection;
import java.util.List;

@Mapper
public interface SysRoleReportMapper extends BaseMapper<SysRoleReport> {

    @Select("SELECT report_id FROM sys_role_report WHERE role_id = #{roleId}")
    List<Long> selectReportIdsByRoleId(@Param("roleId") Long roleId);

    @Select("SELECT role_id FROM sys_role_report WHERE report_id = #{reportId}")
    List<Long> selectRoleIdsByReportId(@Param("reportId") Long reportId);

    @Delete("DELETE FROM sys_role_report WHERE report_id = #{reportId}")
    int deleteByReportId(@Param("reportId") Long reportId);

    @Select({
        "<script>",
        "SELECT report_id FROM sys_role_report WHERE role_id IN",
        "<foreach collection='roleIds' item='rid' open='(' separator=',' close=')'>#{rid}</foreach>",
        "</script>"
    })
    List<Long> selectReportIdsByRoleIds(@Param("roleIds") Collection<Long> roleIds);
}
