/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.unit;

import com.customreport.common.BizException;
import com.customreport.module.exporttask.ExportTaskController;
import com.customreport.module.exporttask.entity.ExportTask;
import com.customreport.module.exporttask.service.ExportTaskService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@DisplayName("ExportTaskController - 下载资源边界")
class ExportTaskControllerTest {

    private final ExportTaskService service = mock(ExportTaskService.class);
    private final ExportTaskController controller = new ExportTaskController(service);

    private ExportTask completedTask(Path file) {
        ExportTask task = new ExportTask();
        task.setId(100L);
        task.setUserId(7L);
        task.setReportName("销售报表");
        task.setStatus("success");
        task.setFormat("xlsx");
        task.setFileName("sales.xlsx");
        task.setFilePath(file.toString());
        task.setFinishedAt(LocalDateTime.now());
        return task;
    }

    @Test
    @DisplayName("下载先经过服务层授权，再读取服务端文件")
    void downloadUsesAuthorizedTask() throws IOException {
        Path file = Files.createTempFile("export-controller-test", ".xlsx");
        try {
            ExportTask task = completedTask(file);
            when(service.getAuthorized(100L)).thenReturn(task);
            when(service.isExpired(task)).thenReturn(false);

            ResponseEntity<?> response = controller.download(100L);

            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            verify(service).getAuthorized(100L);
        } finally {
            Files.deleteIfExists(file);
        }
    }

    @Test
    @DisplayName("无权限或无任务时由服务层返回 404，不读取文件")
    void unauthorizedDoesNotReadFile() {
        when(service.getAuthorized(100L)).thenThrow(new BizException(404, "导出任务不存在或无权访问"));

        assertThatThrownBy(() -> controller.download(100L))
            .isInstanceOf(BizException.class)
            .satisfies(e -> assertThat(((BizException) e).getCode()).isEqualTo(404));
    }

    @Test
    @DisplayName("过期任务不可下载")
    void expiredTaskIsNotDownloadable() {
        ExportTask task = completedTask(Path.of("/tmp/not-needed.xlsx"));
        task.setFinishedAt(LocalDateTime.now().minusHours(25));
        when(service.getAuthorized(100L)).thenReturn(task);
        when(service.isExpired(task)).thenReturn(true);

        ResponseEntity<?> response = controller.download(100L);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    @DisplayName("文件丢失返回 404")
    void missingFileReturnsNotFound() {
        ExportTask task = completedTask(Path.of("/tmp/definitely-missing-export-task.xlsx"));
        when(service.getAuthorized(100L)).thenReturn(task);
        when(service.isExpired(task)).thenReturn(false);

        ResponseEntity<?> response = controller.download(100L);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    @DisplayName("成功任务缺少文件元数据返回 404，不抛空指针")
    void incompleteFileMetadataReturnsNotFound() {
        ExportTask task = completedTask(Path.of("/tmp/unused.xlsx"));
        task.setFilePath(null);
        when(service.getAuthorized(100L)).thenReturn(task);
        when(service.isExpired(task)).thenReturn(false);

        ResponseEntity<?> response = controller.download(100L);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    @DisplayName("任务 API 序列化不暴露服务端绝对文件路径")
    void serializedTaskDoesNotExposeFilePath() throws IOException {
        Path file = Files.createTempFile("export-controller-secret-path", ".xlsx");
        try {
            String json = new ObjectMapper().findAndRegisterModules()
                .writeValueAsString(completedTask(file));

            assertThat(json).doesNotContain("filePath").doesNotContain(file.toString());
        } finally {
            Files.deleteIfExists(file);
        }
    }
}
