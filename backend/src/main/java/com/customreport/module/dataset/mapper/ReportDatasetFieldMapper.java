/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dataset.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.customreport.module.dataset.entity.ReportDatasetField;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ReportDatasetFieldMapper extends BaseMapper<ReportDatasetField> {
    @Select("SELECT * FROM report_dataset_field WHERE dataset_id = #{datasetId} ORDER BY sort_order, id")
    List<ReportDatasetField> selectByDatasetId(@Param("datasetId") Long datasetId);

    @Delete("DELETE FROM report_dataset_field WHERE dataset_id = #{datasetId}")
    int deleteByDatasetId(@Param("datasetId") Long datasetId);
}
