/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.unit;

import com.customreport.common.TenantContext;
import com.customreport.common.contract.StreamingReportExportService;
import com.customreport.infra.exec.SqlExecutor;
import com.customreport.common.contract.ColumnDictionaryService;
import com.customreport.common.contract.ReportStyleService;
import com.customreport.module.exporttask.entity.ExportTask;
import com.customreport.module.exporttask.mapper.ExportTaskMapper;
import com.customreport.module.exporttask.service.ExportTaskExecutor;
import com.customreport.module.message.service.NotificationService;
import com.customreport.module.report.ReportService;
import com.customreport.module.report.mapper.ReportDefinitionMapper;
import com.customreport.module.report.mapper.ReportParamMapper;
import com.customreport.module.report.service.ReportExecutableService;
import com.customreport.common.tenant.EnabledTenantLookup;
import com.customreport.common.tenant.TenantDescriptor;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.Executor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("ExportTaskExecutor - 过期文件清理边界")
class ExportTaskExecutorCleanupTest {

    @Mock private ExportTaskMapper taskMapper;
    @Mock private ReportDefinitionMapper reportMapper;
    @Mock private SqlExecutor sqlExecutor;
    @Mock private ObjectMapper objectMapper;
    @Mock private NotificationService notificationService;
    @Mock private ReportService reportService;
    @Mock private ColumnDictionaryService columnDictService;
    @Mock private ReportParamMapper paramMapper;
    @Mock private ReportStyleService styleEngine;
    @Mock private Executor exportExecutor;
    @Mock private ReportExecutableService executableService;
    @Mock private EnabledTenantLookup tenantLookup;
    @Mock private StreamingReportExportService streamingExportService;
    @Mock private com.customreport.common.contract.ReportMaskingService maskService;

    @TempDir
    Path tempDir;

    private ExportTaskExecutor executor;

    @BeforeEach
    void setUp() {
        executor = new ExportTaskExecutor(
            taskMapper, reportMapper, sqlExecutor, objectMapper,
            notificationService, reportService, columnDictService,
            paramMapper, styleEngine, executableService, tenantLookup,
            streamingExportService, maskService, exportExecutor);
        ReflectionTestUtils.setField(executor, "exportDir", tempDir.toString());
        ReflectionTestUtils.setField(executor, "retentionHours", 24);

        TenantDescriptor tenant = new TenantDescriptor(7L, "cleanup-test");
        when(tenantLookup.listEnabled()).thenReturn(List.of(tenant));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("过期成功任务删除租户目录内文件和任务记录")
    void expiredSuccessTaskDeletesOwnedFileAndRecord() throws IOException {
        Path file = tenantFile("expired.xlsx");
        Files.writeString(file, "expired");
        ExportTask task = task(701L, "success", file,
            LocalDateTime.now().minusHours(25));
        when(taskMapper.selectList(isNull())).thenReturn(List.of(task));

        executor.cleanupExpired();

        assertThat(Files.exists(file)).isFalse();
        verify(taskMapper).deleteById(701L);
    }

    @Test
    @DisplayName("未到期、运行中和失败任务不会被清理")
    void activeOrUnexpiredTasksRemainUntouched() throws IOException {
        ExportTask unexpired = task(702L, "success", tenantFile("fresh.xlsx"),
            LocalDateTime.now().minusHours(1));
        ExportTask running = task(703L, "running", tenantFile("running.xlsx"),
            LocalDateTime.now().minusHours(25));
        ExportTask failed = task(704L, "failed", tenantFile("failed.xlsx"),
            LocalDateTime.now().minusHours(25));
        for (ExportTask task : List.of(unexpired, running, failed)) {
            Files.writeString(Path.of(task.getFilePath()), task.getStatus());
        }
        when(taskMapper.selectList(isNull())).thenReturn(
            List.of(unexpired, running, failed));

        executor.cleanupExpired();

        for (ExportTask task : List.of(unexpired, running, failed)) {
            assertThat(Files.exists(Path.of(task.getFilePath()))).isTrue();
            verify(taskMapper, never()).deleteById(task.getId());
        }
    }

    @Test
    @DisplayName("租户目录外文件拒绝删除并保留任务记录")
    void outsideTenantFileIsNotDeletedAndTaskIsRetained() throws IOException {
        Path outside = tempDir.resolve("outside").resolve("sensitive.xlsx");
        Files.createDirectories(outside.getParent());
        Files.writeString(outside, "sensitive");
        ExportTask task = task(705L, "success", outside,
            LocalDateTime.now().minusHours(25));
        when(taskMapper.selectList(isNull())).thenReturn(List.of(task));

        executor.cleanupExpired();

        assertThat(Files.exists(outside)).isTrue();
        verify(taskMapper, never()).deleteById(705L);
    }

    @Test
    @DisplayName("租户目录内符号链接指向外部文件时拒绝删除并保留任务记录")
    void symbolicLinkOutsideTenantIsNotDeletedAndTaskIsRetained() throws IOException {
        Path outside = tempDir.resolve("outside").resolve("sensitive.xlsx");
        Files.createDirectories(outside.getParent());
        Files.writeString(outside, "sensitive");
        Path link = tenantFile("linked.xlsx");
        Files.createSymbolicLink(link, outside);
        ExportTask task = task(706L, "success", link,
            LocalDateTime.now().minusHours(25));
        when(taskMapper.selectList(isNull())).thenReturn(List.of(task));

        executor.cleanupExpired();

        assertThat(Files.exists(outside)).isTrue();
        assertThat(Files.isSymbolicLink(link)).isTrue();
        verify(taskMapper, never()).deleteById(706L);
    }

    @Test
    @DisplayName("租户目录内父目录符号链接指向外部目录时拒绝删除并保留任务记录")
    void parentSymbolicLinkOutsideTenantIsNotDeletedAndTaskIsRetained() throws IOException {
        Path outsideDir = tempDir.resolve("outside");
        Path outside = outsideDir.resolve("sensitive.xlsx");
        Files.createDirectories(outsideDir);
        Files.writeString(outside, "sensitive");
        Path linkDir = tempDir.resolve("tenant").resolve("7").resolve("linked-dir");
        Files.createDirectories(linkDir.getParent());
        Files.createSymbolicLink(linkDir, outsideDir);
        Path linkedFile = linkDir.resolve("sensitive.xlsx");
        ExportTask task = task(707L, "success", linkedFile,
            LocalDateTime.now().minusHours(25));
        when(taskMapper.selectList(isNull())).thenReturn(List.of(task));

        executor.cleanupExpired();

        assertThat(Files.exists(outside)).isTrue();
        assertThat(Files.isSymbolicLink(linkDir)).isTrue();
        verify(taskMapper, never()).deleteById(707L);
    }

    @Test
    @DisplayName("文件删除异常时保留任务记录")
    void deleteFailureRetainsTask() throws IOException {
        Path directory = tenantFile("non-empty");
        Files.createDirectories(directory);
        Files.writeString(directory.resolve("child.txt"), "child");
        ExportTask task = task(708L, "success", directory,
            LocalDateTime.now().minusHours(25));
        when(taskMapper.selectList(isNull())).thenReturn(List.of(task));

        executor.cleanupExpired();

        assertThat(Files.exists(directory)).isTrue();
        verify(taskMapper, never()).deleteById(708L);
    }

    @Test
    @DisplayName("文件已不存在时仍删除过期任务记录")
    void missingFileStillDeletesTaskRecord() throws IOException {
        Path missing = tempDir.resolve("tenant").resolve("7").resolve("missing.xlsx");
        Files.createDirectories(missing.getParent());
        ExportTask task = task(709L, "success", missing,
            LocalDateTime.now().minusHours(25));
        when(taskMapper.selectList(isNull())).thenReturn(List.of(task));

        executor.cleanupExpired();

        verify(taskMapper).deleteById(709L);
    }

    private Path tenantFile(String name) throws IOException {
        Path file = tempDir.resolve("tenant").resolve("7").resolve(name);
        Files.createDirectories(file.getParent());
        return file;
    }

    private ExportTask task(long id, String status, Path file,
                            LocalDateTime finishedAt) {
        ExportTask task = new ExportTask();
        task.setId(id);
        task.setStatus(status);
        task.setFilePath(file.toString());
        task.setFinishedAt(finishedAt);
        return task;
    }
}
