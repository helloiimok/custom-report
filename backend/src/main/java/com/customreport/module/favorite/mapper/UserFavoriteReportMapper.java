/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.favorite.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.customreport.module.favorite.entity.UserFavoriteReport;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

@Mapper
public interface UserFavoriteReportMapper extends BaseMapper<UserFavoriteReport> {

    /** 用户收藏的报表 ID 列表 (按 sort_order, created_at 排序) */
    @Select("SELECT report_id FROM user_favorite_report WHERE user_id = #{userId} ORDER BY sort_order, created_at")
    List<Long> selectFavoriteReportIds(@Param("userId") Long userId);

    /** 查询用户是否已收藏某报表 */
    @Select("SELECT COUNT(*) FROM user_favorite_report WHERE user_id = #{userId} AND report_id = #{reportId}")
    int countByUserAndReport(@Param("userId") Long userId, @Param("reportId") Long reportId);

    /** 用户最近执行过的报表 (从 execution_log 去重, 取最近 N 个) */
    @Select("SELECT report_id, MAX(report_name) AS report_name FROM report_execution_log " +
            "WHERE user_id = #{userId} AND status = 'success' " +
            "GROUP BY report_id ORDER BY MAX(id) DESC")
    IPage<Map<String, Object>> selectRecentReportsPage(IPage<Map<String, Object>> page,
                                                       @Param("userId") Long userId);

    default List<Map<String, Object>> selectRecentReports(Long userId, int limit) {
        return selectRecentReportsPage(new Page<>(1, Math.max(1, limit)), userId).getRecords();
    }
}
