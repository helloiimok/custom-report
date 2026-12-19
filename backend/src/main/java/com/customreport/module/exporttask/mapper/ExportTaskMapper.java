/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.exporttask.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.customreport.module.exporttask.entity.ExportTask;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface ExportTaskMapper extends BaseMapper<ExportTask> {

    /** 查找同一用户已完成且未过期的导出任务（去重用，含 format 匹配） */
    default ExportTask findCompleted(Long reportId, String paramHash, String format,
                                     Long userId, LocalDateTime since) {
        return selectPage(new Page<>(1, 1),
            new LambdaQueryWrapper<ExportTask>()
                .eq(ExportTask::getReportId, reportId)
                .eq(ExportTask::getParamHash, paramHash)
                .eq(ExportTask::getFormat, format)
                .eq(ExportTask::getUserId, userId)
                .eq(ExportTask::getStatus, "success")
                .ge(ExportTask::getFinishedAt, since)
                .isNotNull(ExportTask::getFilePath)
                .orderByDesc(ExportTask::getId))
            .getRecords().stream().findFirst().orElse(null);
    }

    /** 查找同一用户在同一报表上正在运行的任务（互斥用） */
    default ExportTask findRunning(Long reportId, Long userId) {
        return selectPage(new Page<>(1, 1),
            new LambdaQueryWrapper<ExportTask>()
                .eq(ExportTask::getReportId, reportId)
                .eq(ExportTask::getUserId, userId)
                .eq(ExportTask::getStatus, "running"))
            .getRecords().stream().findFirst().orElse(null);
    }

    /** 查找同一用户待处理的任务（限流用） */
    default ExportTask findUserActive(Long userId) {
        return selectPage(new Page<>(1, 1),
            new LambdaQueryWrapper<ExportTask>()
                .eq(ExportTask::getUserId, userId)
                .in(ExportTask::getStatus, "pending", "running"))
            .getRecords().stream().findFirst().orElse(null);
    }

    /** 查找待处理的导出任务（队列调度用） */
    default List<ExportTask> selectPending(int limit) {
        return selectPage(new Page<>(1, Math.max(1, limit)),
            new LambdaQueryWrapper<ExportTask>()
                .eq(ExportTask::getStatus, "pending")
                .orderByAsc(ExportTask::getId))
            .getRecords();
    }

    /**
     * 原子抢占一个 pending 导出任务（多节点安全）。
     * 拆为两步（Oracle 11g 不支持 UPDATE...RETURNING *）：
     * 1) claimId: SELECT id = MIN(pending id) FOR UPDATE SKIP LOCKED（双库兼容，无需方言改写）
     * 2) markRunning + selectById（由 Service 事务包裹保证原子）
     * PostgreSQL 下 FOR UPDATE SKIP LOCKED 原生支持。
     */
    @Select("SELECT id FROM export_task WHERE status = 'pending' "
          + "AND id = (SELECT MIN(id) FROM export_task WHERE status = 'pending') "
          + "FOR UPDATE SKIP LOCKED")
    Long claimId();

    @Update("UPDATE export_task SET status = 'running', progress = 0 WHERE id = #{id}")
    int markRunning(Long id);
}
