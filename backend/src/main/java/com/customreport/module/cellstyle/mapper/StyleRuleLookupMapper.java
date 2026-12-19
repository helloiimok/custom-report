/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.cellstyle.mapper;

import com.customreport.common.contract.StyleEvaluationRule;
import org.apache.ibatis.annotations.Arg;
import org.apache.ibatis.annotations.ConstructorArgs;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/** 报表执行和导出使用的只读样式规则查询。 */
@Mapper
public interface StyleRuleLookupMapper {
    @Select("""
        SELECT id, target_column, condition_json, style_json, enabled
          FROM report_column_style
         WHERE report_id = #{reportId}
         ORDER BY priority, id
        """)
    @ConstructorArgs({
        @Arg(column = "id", javaType = Long.class),
        @Arg(column = "target_column", javaType = String.class),
        @Arg(column = "condition_json", javaType = String.class),
        @Arg(column = "style_json", javaType = String.class),
        @Arg(column = "enabled", javaType = Boolean.class)
    })
    List<StyleEvaluationRule> selectByReportId(@Param("reportId") Long reportId);
}
