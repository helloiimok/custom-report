/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.exporttask.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 定时清理过期导出任务文件 (默认每 1 小时扫一次, 清理 24h 前的成功任务)。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ExportTaskCleanup {

    private final ExportTaskExecutor executor;

    @Scheduled(cron = "0 0 * * * *")
    public void cleanup() {
        executor.cleanupExpired();
    }
}
