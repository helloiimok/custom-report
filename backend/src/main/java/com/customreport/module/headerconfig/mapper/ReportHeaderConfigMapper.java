/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.headerconfig.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.customreport.module.headerconfig.entity.ReportHeaderConfig;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ReportHeaderConfigMapper extends BaseMapper<ReportHeaderConfig> {

    @Select("SELECT * FROM report_header_config WHERE report_id = #{reportId} ORDER BY sort_order, id")
    List<ReportHeaderConfig> selectByReportId(Long reportId);

    @Delete("DELETE FROM report_header_config WHERE report_id = #{reportId}")
    int deleteByReportId(Long reportId);
}
