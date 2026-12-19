/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.executionlog;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.customreport.common.PageResult;
import com.customreport.module.executionlog.entity.ExecutionLog;
import com.customreport.module.executionlog.mapper.ExecutionLogMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class ExecutionLogService {

    private final ExecutionLogMapper mapper;
    private final ObjectMapper objectMapper;

    /**
     * 异步记录执行历史 (失败仅 WARN, 不影响主流程)。
     */
    public void record(Long reportId, String reportName, Long userId, String username,
                       String triggerType, Map<String, Object> params, String sqlTemplate,
                       int rowCount, int durationMs, boolean success, String errorMsg, String ip) {
        try {
            ExecutionLog log = new ExecutionLog();
            log.setReportId(reportId);
            log.setReportName(reportName);
            log.setUserId(userId);
            log.setUsername(username);
            log.setTriggerType(triggerType);
            log.setParams(params == null ? null : objectMapper.writeValueAsString(params));
            log.setSqlTemplate(sqlTemplate);
            log.setRowCount(rowCount);
            log.setDurationMs(durationMs);
            log.setStatus(success ? "success" : "failed");
            log.setErrorMsg(errorMsg);
            log.setIp(ip);
            log.setExecutedAt(LocalDateTime.now());
            mapper.insert(log);
        } catch (Exception e) {
            ExecutionLogService.log.warn("记录执行历史失败 (不影响主流程): {}", e.getMessage());
        }
    }

    public PageResult<ExecutionLog> page(long pageNum, long pageSize, Long reportId,
                                         String status, Boolean slowOnly, Integer slowThresholdMs) {
        Page<ExecutionLog> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<ExecutionLog> w = new LambdaQueryWrapper<>();
        if (reportId != null) w.eq(ExecutionLog::getReportId, reportId);
        if (status != null && !status.isBlank()) w.eq(ExecutionLog::getStatus, status);
        if (Boolean.TRUE.equals(slowOnly)) {
            int threshold = slowThresholdMs != null && slowThresholdMs > 0 ? slowThresholdMs : 5000;
            w.ge(ExecutionLog::getDurationMs, threshold);
        }
        w.orderByDesc(ExecutionLog::getId);
        Page<ExecutionLog> result = mapper.selectPage(page, w);
        return new PageResult<>(result.getRecords(), result.getTotal(), pageNum, pageSize);
    }
}