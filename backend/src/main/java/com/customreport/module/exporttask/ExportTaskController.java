/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.exporttask;

import com.customreport.common.PageResult;
import com.customreport.common.R;
import com.customreport.module.exporttask.entity.ExportTask;
import com.customreport.module.exporttask.service.ExportTaskService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.File;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Map;

@RestController
@RequestMapping("/api/export-tasks")
@RequiredArgsConstructor
@Tag(name = "异步导出任务", description = "提交导出任务、查询状态、下载文件")
public class ExportTaskController {

    private final ExportTaskService service;

    /**
     * 提交导出任务。异步执行, 立即返回 taskId。
     * body: { format: "xlsx"|"pdf", params: {...} }
     */
    @PostMapping("/reports/{reportId}")
    @Operation(summary = "提交导出任务", description = "异步导出报表为 xlsx 或 pdf，立即返回 taskId")
    public R<Long> submit(@PathVariable Long reportId, @RequestBody(required = false) Map<String, Object> body) {
        String format = body == null ? "xlsx" : (String) body.getOrDefault("format", "xlsx");
        @SuppressWarnings("unchecked")
        Map<String, Object> params = body == null ? null : (Map<String, Object>) body.get("params");
        String headerConfig = body == null ? null : (String) body.get("headerConfig");
        return R.ok(service.submit(reportId, format, params, headerConfig));
    }

    /** 查询单个任务状态 */
    @GetMapping("/{id}")
    @Operation(summary = "查询导出任务状态")
    @ApiResponse(responseCode = "404", description = "任务不存在")
    public R<ExportTask> get(@PathVariable Long id) {
        return R.ok(service.getAuthorized(id));
    }

    /** 分页查询任务列表 (普通用户只看自己的) */
    @GetMapping
    @Operation(summary = "分页查询导出任务列表", description = "普通用户只看自己的任务，管理员可看全部")
    public R<PageResult<ExportTask>> page(
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "20") long pageSize,
            @RequestParam(required = false) String status) {
        return R.ok(service.page(pageNum, pageSize, status));
    }

    /**
     * 下载已完成任务的文件。
     */
    @GetMapping("/{id}/download")
    @Operation(summary = "下载导出文件", description = "下载已完成的导出任务生成的文件")
    @ApiResponse(responseCode = "400", description = "任务未完成或失败")
    public ResponseEntity<?> download(@PathVariable Long id) {
        ExportTask t = service.getAuthorized(id);
        if (!"success".equals(t.getStatus())) {
            return ResponseEntity.badRequest().body(Map.of("message", "任务未完成或失败"));
        }
        if (service.isExpired(t)) {
            return ResponseEntity.notFound().build();
        }
        if (t.getFilePath() == null || t.getFilePath().isBlank()
            || t.getFileName() == null || t.getFileName().isBlank()) {
            return ResponseEntity.notFound().build();
        }
        File file = new File(t.getFilePath());
        if (!file.exists()) {
            return ResponseEntity.notFound().build();
        }
        String encoded = URLEncoder.encode(t.getFileName(), StandardCharsets.UTF_8).replace("+", "%20");
        FileSystemResource resource = new FileSystemResource(file);
        String contentType = "pdf".equals(t.getFormat()) ? "application/pdf" :
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment;filename*=utf-8''" + encoded)
            .contentType(MediaType.parseMediaType(contentType))
            .contentLength(file.length())
            .body(resource);
    }
}
