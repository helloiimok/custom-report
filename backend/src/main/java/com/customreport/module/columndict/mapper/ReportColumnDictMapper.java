/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.columndict.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.customreport.module.columndict.entity.ReportColumnDict;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ReportColumnDictMapper extends BaseMapper<ReportColumnDict> {

    @Select("SELECT * FROM report_column_dict WHERE report_id = #{reportId} ORDER BY sort_order, id")
    List<ReportColumnDict> selectByReportId(Long reportId);

    @Delete("DELETE FROM report_column_dict WHERE report_id = #{reportId}")
    int deleteByReportId(Long reportId);
}