/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.exporttask.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.customreport.common.BizException;
import com.customreport.common.PageResult;
import com.customreport.infra.audit.AuditService;
import com.customreport.module.exporttask.entity.ExportTask;
import com.customreport.module.exporttask.mapper.ExportTaskMapper;
import com.customreport.common.contract.ExportHeaderConfig;
import com.customreport.module.report.entity.ReportDefinition;
import com.customreport.module.report.mapper.ReportDefinitionMapper;
import com.customreport.module.permission.service.PermissionService;
import com.customreport.security.LoginUser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.io.File;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class ExportTaskService {

    private final ExportTaskMapper taskMapper;
    private final ReportDefinitionMapper reportMapper;
    private final PermissionService permissionService;
    private final ObjectMapper objectMapper;
    private final AuditService auditService;

    @Value("${app.export.retention-hours:24}")
    private int retentionHours;

    /**
     * 计算参数的稳定 MD5 哈希（key 排序，null 剔除，类型归一）
     */
    public static String calcParamHash(Map<String, Object> params, String headerConfigJson, ObjectMapper mapper) {
        try {
            Map<String, Object> identity = new LinkedHashMap<>();
            identity.put("params", params == null ? Map.of() : params);
            identity.put("headerConfig", headerConfigJson == null || headerConfigJson.isBlank()
                ? null
                : mapper.readTree(headerConfigJson));
            byte[] json = mapper.copy()
                .configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true)
                .writeValueAsBytes(identity);
            byte[] hash = MessageDigest.getInstance("MD5").digest(json);
            return HexFormat.of().formatHex(hash);
        } catch (Exception e) {
            return "";
        }
    }

    /**
     * 提交导出任务。支持：
     * 1. 参数去重 — 同参数已完成的不重复执行
     * 2. 用户级限流 — 同一用户同时最多 1 个导出任务
     * 3. 报表级互斥 — 同一报表同时只有 1 个在执行
     */
    public Long submit(Long reportId, String format, Map<String, Object> params) {
        return submit(reportId, format, params, null);
    }

    /**
     * 提交导出任务（支持自定义表头配置）。
     * headerConfigJson: 前端传入的 HeaderConfig JSON 字符串（可为 null）。
     */
    public Long submit(Long reportId, String format, Map<String, Object> params, String headerConfigJson) {
        ReportDefinition d = reportMapper.selectById(reportId);
        if (d == null) throw new BizException("报表不存在: " + reportId);
        if (Boolean.TRUE.equals(d.getIsComposite())) throw new BizException("合订报表无 SQL, 无法导出");
        ensureCanAccess(d);

        LoginUser user = currentUser();
        Long userId = user == null ? null : user.getUserId();
        String normalizedFormat = normalizeFormat(format);
        String normalizedHeaderConfig = normalizeHeaderConfig(headerConfigJson);

        // 参数、格式和表头共同构成导出结果身份，避免错误复用不同展示配置的文件。
        String paramHash = calcParamHash(params, normalizedHeaderConfig, objectMapper);

        // 去重必须包含用户维度，避免把其他用户的导出文件 ID 返回给当前用户。
        if (!paramHash.isEmpty() && userId != null) {
            ExportTask existing = taskMapper.findCompleted(reportId, paramHash, normalizedFormat, userId,
                LocalDateTime.now().minusHours(retentionHours));
            if (existing != null) {
                // 确认文件还在磁盘上
                if (existing.getFilePath() != null && new File(existing.getFilePath()).exists()) {
                    log.info("【导出去重】命中已有导出任务 id={} reportId={} hash={}", existing.getId(), reportId, paramHash);
                    return existing.getId();
                }
            }
        }

        // === 2. 用户级限流：同一用户同时只能有 1 个导出任务 ===
        if (userId != null) {
            ExportTask active = taskMapper.findUserActive(userId);
            if (active != null) {
                throw new BizException("您已有导出任务正在处理（ID: " + active.getId()
                    + "），请等待完成后再次导出");
            }
        }

        // 同一用户对同一报表保持单任务，避免相同查询重复占用导出线程。
        ExportTask running = userId == null ? null : taskMapper.findRunning(reportId, userId);
        if (running != null) {
            throw new BizException("该报表已有导出任务正在处理（ID: " + running.getId()
                + "），请等待完成后再次导出");
        }

        ExportTask task = new ExportTask();
        task.setReportId(reportId);
        task.setReportName(d.getName());
        task.setUserId(userId);
        task.setUsername(user == null ? "anon" : user.getUsername());
        task.setFormat(normalizedFormat);
        task.setStatus("pending");
        task.setProgress(0);
        task.setParamHash(paramHash);
        task.setCreatedAt(LocalDateTime.now());
        try {
            task.setParams(objectMapper.writeValueAsString(params == null ? Map.of() : params));
        } catch (JsonProcessingException e) {
            task.setParams("{}");
        }
        task.setHeaderConfig(normalizedHeaderConfig);
        taskMapper.insert(task);

        // 任务已创建（status=pending），由 ExportTaskExecutor.schedulePending() 定时扫描执行
        return task.getId();
    }

    /**
     * 查询当前用户可访问的任务。非所有者统一返回 404，避免通过任务 ID 枚举他人资源。
     */
    public ExportTask getAuthorized(Long id) {
        ExportTask t = taskMapper.selectById(id);
        if (t == null) throw new BizException(404, "导出任务不存在或无权访问");
        LoginUser user = requireCurrentUser();
        if (user == null) throw new BizException(401, "未登录或登录已过期");
        if (!isSuperAdmin(user) && !Objects.equals(t.getUserId(), user.getUserId())) {
            throw new BizException(404, "导出任务不存在或无权访问");
        }
        if (isSuperAdmin(user) && !Objects.equals(t.getUserId(), user.getUserId())) {
            auditService.log(user.getUserId(), user.getUsername(), "EXPORT_TASK_ADMIN_ACCESS",
                "export_task", t.getId(), t.getReportName(), null, null,
                Map.of("ownerUserId", t.getUserId() == null ? "anonymous" : t.getUserId()),
                true, null, 0);
        }
        return t;
    }

    public PageResult<ExportTask> page(long pageNum, long pageSize, String status) {
        LoginUser user = currentUser();
        Page<ExportTask> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<ExportTask> w = new LambdaQueryWrapper<>();
        if (!isSuperAdmin(user)) {
            w.eq(ExportTask::getUserId, user.getUserId());
        }
        if (status != null && !status.isBlank()) w.eq(ExportTask::getStatus, status);
        w.orderByDesc(ExportTask::getId);
        Page<ExportTask> result = taskMapper.selectPage(page, w);
        return new PageResult<>(result.getRecords(), result.getTotal(), pageNum, pageSize);
    }

    public boolean isExpired(ExportTask task) {
        return task.getFinishedAt() == null
            || task.getFinishedAt().isBefore(LocalDateTime.now().minusHours(retentionHours));
    }

    private void ensureCanAccess(ReportDefinition d) {
        Set<Long> allowedCats = permissionService.visibleCategoryIds();
        if (allowedCats == null) return; // SUPER_ADMIN
        if (d.getCategoryId() != null && allowedCats.contains(d.getCategoryId())) return;
        Set<Long> allowedReports = permissionService.visibleReportIds();
        if (allowedReports != null && allowedReports.contains(d.getId())) return;
        throw new BizException(403, "无权限导出此报表");
    }

    private LoginUser currentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) return null;
        Object p = auth.getPrincipal();
        return p instanceof LoginUser lu ? lu : null;
    }

    private LoginUser requireCurrentUser() {
        LoginUser user = currentUser();
        if (user == null) throw new BizException(401, "未登录或登录已过期");
        return user;
    }

    private String normalizeFormat(String format) {
        if (format == null || format.isBlank()) return "xlsx";
        String normalized = format.trim().toLowerCase();
        if ("xlsx".equals(normalized) || "pdf".equals(normalized)) return normalized;
        throw new BizException(400, "仅支持 xlsx 或 pdf 导出格式");
    }

    private String normalizeHeaderConfig(String headerConfigJson) {
        if (headerConfigJson == null || headerConfigJson.isBlank()) return null;
        try {
            ExportHeaderConfig config = objectMapper.readValue(headerConfigJson, ExportHeaderConfig.class);
            return objectMapper.writeValueAsString(config);
        } catch (JsonProcessingException e) {
            throw new BizException(400, "表头配置格式不正确");
        }
    }

    private boolean isSuperAdmin(LoginUser user) {
        return user.getRoles() != null && user.getRoles().contains("SUPER_ADMIN");
    }
}
