/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.config;

import com.customreport.common.TenantContext;
import org.springframework.core.task.TaskDecorator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * 公共异步任务与导出线程池配置。
 */
@Configuration
@EnableScheduling
public class AsyncConfig {

    /**
     * 捕获提交线程的租户作用域，在异步执行线程中恢复，并在任务结束时清理。
     */
    @Bean
    public TaskDecorator tenantTaskDecorator() {
        return runnable -> {
            TenantContext.TenantScope scope = TenantContext.capture();
            return () -> {
                // Pooled threads must never inherit a stale tenant from a previous task.
                TenantContext.clear();
                try (TenantContext.Scope ignored =
                         scope == null ? null : TenantContext.open(scope.tenantId(), scope.tenantCode())) {
                    runnable.run();
                } finally {
                    TenantContext.clear();
                }
            };
        };
    }

    /**
     * Spring @Async 的默认执行器。显式命名让 @Async 无参调用也使用租户传播装饰器。
     */
    @Bean({"applicationTaskExecutor", "taskExecutor"})
    public Executor applicationTaskExecutor(TaskDecorator tenantTaskDecorator) {
        ThreadPoolTaskExecutor exec = new ThreadPoolTaskExecutor();
        exec.setCorePoolSize(2);
        exec.setMaxPoolSize(4);
        exec.setQueueCapacity(200);
        exec.setThreadNamePrefix("app-async-");
        exec.setTaskDecorator(tenantTaskDecorator);
        exec.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        exec.initialize();
        return exec;
    }

    @Bean("exportExecutor")
    public Executor exportExecutor(TaskDecorator tenantTaskDecorator) {
        ThreadPoolTaskExecutor exec = new ThreadPoolTaskExecutor();
        exec.setCorePoolSize(2);
        exec.setMaxPoolSize(4);
        exec.setQueueCapacity(20);
        exec.setThreadNamePrefix("export-");
        exec.setTaskDecorator(tenantTaskDecorator);
        exec.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        exec.initialize();
        return exec;
    }
}
