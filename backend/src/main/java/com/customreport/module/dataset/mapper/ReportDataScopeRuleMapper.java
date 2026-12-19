/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dataset.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.customreport.module.dataset.entity.ReportDataScopeRule;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ReportDataScopeRuleMapper extends BaseMapper<ReportDataScopeRule> {

    @Select("SELECT * FROM report_data_scope_rule WHERE dataset_id = #{datasetId} ORDER BY id")
    List<ReportDataScopeRule> selectByDatasetId(Long datasetId);

    /**
     * 查询指定 Dataset 上对当前用户可见的规则：
     * - role_id IS NULL (全局规则) 或
     * - role_id 匹配当前用户的角色
     */
    @Select("SELECT r.* FROM report_data_scope_rule r " +
            "WHERE r.dataset_id = #{datasetId} " +
            "AND (r.role_id IS NULL " +
            "     OR r.role_id IN (SELECT role_id FROM sys_user_role WHERE user_id = #{userId})) " +
            "ORDER BY r.id")
    List<ReportDataScopeRule> selectByDatasetIdAndRoles(@Param("datasetId") Long datasetId,
                                                         @Param("userId") Long userId);
}