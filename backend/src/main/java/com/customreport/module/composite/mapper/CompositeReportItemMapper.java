/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.composite.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.customreport.module.composite.entity.CompositeReportItem;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface CompositeReportItemMapper extends BaseMapper<CompositeReportItem> {

    @Select("SELECT * FROM composite_report_item WHERE composite_report_id = #{compositeId} ORDER BY sort_order ASC, id ASC")
    List<CompositeReportItem> selectByCompositeId(Long compositeId);

    @Delete("DELETE FROM composite_report_item WHERE composite_report_id = #{compositeId}")
    int deleteByCompositeId(Long compositeId);

    @Delete("DELETE FROM composite_report_item WHERE composite_report_id = #{compositeId} AND sub_report_id = #{subId}")
    int deleteOne(Long compositeId, Long subId);
}
