/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.cellstyle.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.customreport.module.cellstyle.entity.ReportColumnStyle;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ReportColumnStyleMapper extends BaseMapper<ReportColumnStyle> {

    @Select("SELECT * FROM report_column_style WHERE report_id = #{reportId} ORDER BY priority, id")
    List<ReportColumnStyle> selectByReportId(Long reportId);

    @Delete("DELETE FROM report_column_style WHERE report_id = #{reportId}")
    int deleteByReportId(Long reportId);
}
