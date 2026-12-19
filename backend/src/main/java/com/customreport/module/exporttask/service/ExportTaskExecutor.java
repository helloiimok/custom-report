/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.exporttask.service;

import com.customreport.common.BizException;
import com.customreport.common.TenantContext;
import com.customreport.infra.exec.ColumnMeta;
import com.customreport.infra.exec.RowConsumer;
import com.customreport.infra.exec.SqlExecutor;
import com.customreport.common.contract.ColumnDictionaryService;
import com.customreport.common.contract.ReportMaskingService;
import com.customreport.common.contract.ReportStyleService;
import com.customreport.module.exporttask.entity.ExportTask;
import com.customreport.module.exporttask.mapper.ExportTaskMapper;
import com.customreport.common.contract.ExportFormat;
import com.customreport.common.contract.ExportHeaderConfig;
import com.customreport.common.contract.StreamingExportSession;
import com.customreport.common.contract.StreamingReportExportService;
import com.customreport.module.message.service.NotificationService;
import com.customreport.module.report.ReportService;
import com.customreport.module.report.entity.ReportDefinition;
import com.customreport.module.report.entity.ReportParam;
import com.customreport.module.report.mapper.ReportParamMapper;
import com.customreport.module.report.mapper.ReportDefinitionMapper;
import com.customreport.module.report.service.ReportExecutableService;
import com.customreport.common.tenant.EnabledTenantLookup;
import com.customreport.common.tenant.TenantDescriptor;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.Semaphore;

@Slf4j
@Service
public class ExportTaskExecutor {

    private final ExportTaskMapper taskMapper;
    private final ReportDefinitionMapper reportMapper;
    private final SqlExecutor sqlExecutor;
    private final ObjectMapper objectMapper;
    private final NotificationService notificationService;
    private final ReportService reportService;
    private final ColumnDictionaryService columnDictService;
    private final ReportParamMapper paramMapper;
    private final ReportStyleService styleEngine;
    private final Executor exportExecutor;
    private final ReportExecutableService executableService;
    private final EnabledTenantLookup tenantLookup;
    private final StreamingReportExportService streamingExportService;
    private final ReportMaskingService maskService;

    public ExportTaskExecutor(
            ExportTaskMapper taskMapper,
            ReportDefinitionMapper reportMapper,
            SqlExecutor sqlExecutor,
            ObjectMapper objectMapper,
            NotificationService notificationService,
            ReportService reportService,
            ColumnDictionaryService columnDictService,
            ReportParamMapper paramMapper,
            ReportStyleService styleEngine,
            ReportExecutableService executableService,
            EnabledTenantLookup tenantLookup,
            StreamingReportExportService streamingExportService,
            ReportMaskingService maskService,
            @Qualifier("exportExecutor") Executor exportExecutor) {
        this.taskMapper = taskMapper;
        this.reportMapper = reportMapper;
        this.sqlExecutor = sqlExecutor;
        this.objectMapper = objectMapper;
        this.notificationService = notificationService;
        this.reportService = reportService;
        this.columnDictService = columnDictService;
        this.paramMapper = paramMapper;
        this.styleEngine = styleEngine;
        this.executableService = executableService;
        this.tenantLookup = tenantLookup;
        this.streamingExportService = streamingExportService;
        this.maskService = maskService;
        this.exportExecutor = exportExecutor;
    }

    private static final int BATCH_SIZE = 1000;
    private static final int PDF_MAX_ROWS = 20000;
    private static final int EXCEL_MAX_ROWS = 1_000_000;

    /** 最大并发导出数 */
    private static final int MAX_CONCURRENCY = 4;

    /** 并发控制信号量 */
    private final Semaphore concurrencyLimit = new Semaphore(MAX_CONCURRENCY);

    @Value("${app.export.dir:#{T(java.lang.System).getProperty('java.io.tmpdir') + '/custom-report-exports'}}")
    private String exportDir;

    @Value("${app.export.retention-hours:24}")
    private int retentionHours;

    /**
     * 队列调度器：每 5 秒扫描一次，原子抢单 + 并发控制。
     * 多节点安全：使用 FOR UPDATE SKIP LOCKED 确保同一任务不会被多个节点重复消费。
     * 文件存储：所有节点需配置共享目录（NFS/NAS），application.yml 中 app.export.dir 保持一致。
     */
    @Scheduled(fixedRate = 5000)
    public void schedulePending() {
        for (TenantDescriptor tenant : tenantLookup.listEnabled()) {
            try {
                TenantContext.runAs(tenant.id(), tenant.code(), this::scheduleTenantPending);
            } catch (Exception e) {
                log.warn("导出任务调度异常 tenant={}: {}", tenant.code(), e.getMessage());
            }
        }
    }

    private void scheduleTenantPending() {
        int claimed = 0;
        while (concurrencyLimit.tryAcquire()) {
            ExportTask task = claimOne();
            if (task == null) {
                // 没有更多 pending 任务了，归还信号量
                concurrencyLimit.release();
                break;
            }
            claimed++;
            final ExportTask ftask = task;
            // 提交到导出线程池执行，执行完后释放信号量
            exportExecutor.execute(() -> {
                try {
                    executeSync(ftask);
                } finally {
                    concurrencyLimit.release();
                }
            });
        }
        if (claimed > 0) {
            log.debug("导出调度器本次领取 {} 个任务", claimed);
        }
    }

    /**
     * 原子抢占一个 pending 导出任务（Oracle 11g 兼容：FOR UPDATE SKIP LOCKED 拆两步 + 事务）。
     * PostgreSQL 下同样适用（LIMIT/FOR UPDATE SKIP LOCKED 原生支持）。
     */
    @org.springframework.transaction.annotation.Transactional
    public ExportTask claimOne() {
        Long id = taskMapper.claimId();
        if (id == null) {
            return null;
        }
        taskMapper.markRunning(id);
        return taskMapper.selectById(id);
    }

    /**
     * 同步执行单个导出任务。由 schedulePending 调用，不再使用 @Async。
     */
    public void executeSync(ExportTask task) {
        ReportDefinition d = reportMapper.selectById(task.getReportId());
        if (d == null) {
            markFailed(task, "报表不存在: " + task.getReportId());
            notificationService.sendExportNotification(task, "报表不存在");
            return;
        }
        if (Boolean.TRUE.equals(d.getIsComposite())) {
            markFailed(task, "合订报表无 SQL, 无法导出");
            notificationService.sendExportNotification(task, "合订报表无 SQL");
            return;
        }

        Map<String, Object> params = parseParams(task.getParams());
        String format = "pdf".equalsIgnoreCase(task.getFormat()) ? "pdf" : "xlsx";
        int maxRows = "pdf".equals(format) ? PDF_MAX_ROWS : EXCEL_MAX_ROWS;

        File dir = exportTenantRoot().toFile();
        if (!dir.exists() && !dir.mkdirs()) {
            markFailed(task, "无法创建导出目录: " + exportDir);
            notificationService.sendExportNotification(task, "目录创建失败");
            return;
        }

        String fileName = d.getName() + "_" + task.getId() + "." + format;
        File file = new File(dir, fileName);

        // 解析表头配置 (前端传过来的 JSON 字符串)
        ExportHeaderConfig headerConfig = parseHeaderConfig(task.getHeaderConfig());

        // 预查询总行数，用于精确进度计算
        ReportExecutableService.ExecutableSql exe = executableService.build(d, task.getUserId());
        if (!exe.scopeParams().isEmpty()) {
            params = new HashMap<>(params);   // 防御性拷贝: 可能来自不可变 Map
            params.putAll(exe.scopeParams());
        }
        String processedSql = reportService.filterEmptyOptionalParams(
            exe.sql(), paramMapper.selectByReportId(d.getId()), params);
        final long totalRows = sqlExecutor.count(exe.datasourceId(), processedSql, params);
        final boolean usePreciseProgress = totalRows > 0;
        log.info("导出任务 id={} 总行数预估={} 使用精确进度={}", task.getId(), totalRows, usePreciseProgress);

        // 预构建字典值→标签映射（性别 1→男, 民族 1→汉族 等）
        Map<String, Map<String, String>> dictMaps = columnDictService.buildDictValueMaps(task.getReportId());
        if (!dictMaps.isEmpty()) {
            log.info("导出任务 id={} 加载字典映射 {} 个列", task.getId(), dictMaps.size());
        }

        // 预加载存量脱敏规则（流式导出不经 ReportService，必须自行施加，禁止导出明文）
        List<ReportMaskingService.MaskRule> maskRules =
                maskService.listMasks(task.getReportId());
        if (maskRules == null) maskRules = List.of();
        final List<ReportMaskingService.MaskRule> masks = maskRules;
        if (!masks.isEmpty()) {
            log.info("导出任务 id={} 加载脱敏规则 {} 条", task.getId(), masks.size());
        }

        try (FileOutputStream fos = new FileOutputStream(file)) {
            final String fmt = format;
            final int[] rowCount = {0};
            final ExportFormat exportFormat = "pdf".equals(fmt) ? ExportFormat.PDF : ExportFormat.XLSX;
            // 列名→下标映射（用于流式处理中的字典转换）
            final Map<String, Integer> colIndexMap = new HashMap<>();
            // 脱敏规则命中的列下标（首回调按列头解析）
            final Map<Integer, ReportMaskingService.MaskRule> maskTargets = new HashMap<>();
            // 批回调的 columns 参数为 null, 列头需从首回调缓存 (样式求值用)
            final java.util.concurrent.atomic.AtomicReference<List<ColumnMeta>> hdrColumns =
                    new java.util.concurrent.atomic.AtomicReference<>();

            try (StreamingExportSession exporter =
                         streamingExportService.open(exportFormat, fos, d.getName(), headerConfig)) {
            RowConsumer consumer = (columns, batch, rowNum) -> {
                if (columns != null && batch == null) {
                    // 首回调：传递列头，同时构建字典转换的列名→索引映射
                    hdrColumns.set(columns);
                    if (!dictMaps.isEmpty()) {
                        for (int i = 0; i < columns.size(); i++) {
                            if (dictMaps.containsKey(columns.get(i).getKey())) {
                                colIndexMap.put(columns.get(i).getKey(), i);
                            }
                        }
                    }
                    if (!masks.isEmpty()) {
                        resolveMaskTargets(columns, masks, maskTargets);
                    }
                    exporter.start(columns);
                    return;
                }
                if (batch != null) {
                    if (rowNum > maxRows) return;
                    // 脱敏优先：存量规则的明文绝不能被字典翻译成标签或写入文件
                    applyMasks(batch, maskTargets);
                    // 字典转换：将原始值替换为显示标签（如 1→男）
                    if (!dictMaps.isEmpty()) {
                        for (List<Object> row : batch) {
                            for (Map.Entry<String, Map<String, String>> entry : dictMaps.entrySet()) {
                                Integer idx = colIndexMap.get(entry.getKey());
                                if (idx != null && idx < row.size()) {
                                    Object val = row.get(idx);
                                    if (val != null) {
                                        String label = entry.getValue().get(val.toString());
                                        if (label != null) row.set(idx, label);
                                    }
                                }
                            }
                        }
                    }
                    // 条件样式: 字典翻译后按批求值, 行号批内局部 (exporter 侧换算全局)
                    // 注意: 批回调 columns=null, 用首回调缓存的列头
                    ReportStyleService.StyleMeta meta = styleEngine.evaluate(
                            task.getReportId(), hdrColumns.get(), batch);
                    exporter.setStyleMeta(meta);
                    exporter.writeBatch(batch);
                    rowCount[0] = rowNum;
                    // 精确进度：rowNum / totalRows * 95，上限 95%（100% 在完成时设置）
                    int progress;
                    if (usePreciseProgress) {
                        progress = (int) Math.min(95, rowNum * 95L / totalRows);
                    } else {
                        // COUNT 失败时回退到对数估算
                        progress = Math.min(95, (int) (Math.log10(rowNum + 1) * 25));
                    }
                    if (progress != task.getProgress()) {
                        task.setProgress(progress);
                        taskMapper.updateById(task);
                    }
                }
            };

            sqlExecutor.streamExecute(exe.datasourceId(), processedSql, params, BATCH_SIZE, consumer);
            exporter.finish();
            }

            task.setStatus("success");
            task.setRowCount(rowCount[0]);
            task.setFileName(fileName);
            task.setFilePath(file.getAbsolutePath());
            task.setFileSize(Files.size(file.toPath()));
            task.setProgress(100);
            task.setFinishedAt(LocalDateTime.now());
            taskMapper.updateById(task);
            log.info("导出任务完成 id={} rows={} file={} size={}B",
                task.getId(), rowCount[0], fileName, task.getFileSize());

            notificationService.sendExportNotification(task, null);

        } catch (Exception e) {
            log.error("导出任务失败 id={}", task.getId(), e);
            if (file.exists()) file.delete();
            markFailed(task, e.getMessage());
            notificationService.sendExportNotification(task, e.getMessage());
        }
    }

    /**
     * 定时清理: 删除超过保留期的已完成任务文件 + 记录。
     */
    public void cleanupExpired() {
        for (TenantDescriptor tenant : tenantLookup.listEnabled()) {
            try {
                TenantContext.runAs(tenant.id(), tenant.code(), this::cleanupTenantExpired);
            } catch (Exception e) {
                log.warn("导出任务清理异常 tenant={}: {}", tenant.code(), e.getMessage());
            }
        }
    }

    private void cleanupTenantExpired() {
        LocalDateTime cutoff = LocalDateTime.now().minusHours(retentionHours);
        List<ExportTask> all = taskMapper.selectList(null);
        int cleaned = 0;
        for (ExportTask t : all) {
            if ("success".equals(t.getStatus()) && t.getFinishedAt() != null
                && t.getFinishedAt().isBefore(cutoff)) {
                boolean canDeleteTask = true;
                if (t.getFilePath() != null) {
                    try {
                        Path path = Path.of(t.getFilePath()).toAbsolutePath().normalize();
                        Path tenantRoot = exportTenantRoot();
                        if (isSafeExportPath(path, tenantRoot)) {
                            Files.deleteIfExists(path);
                        } else {
                            canDeleteTask = false;
                            log.warn("拒绝删除租户目录外的导出文件 tenant={} path={}",
                                TenantContext.requireTenantId(), t.getFilePath());
                        }
                    } catch (Exception e) {
                        canDeleteTask = false;
                        log.warn("删除导出文件失败 path={}: {}", t.getFilePath(), e.getMessage());
                    }
                }
                if (canDeleteTask) {
                    taskMapper.deleteById(t.getId());
                    cleaned++;
                }
            }
        }
        if (cleaned > 0) {
            log.info("清理过期导出任务 {} 个", cleaned);
        }
    }

    private Path exportTenantRoot() {
        return Path.of(exportDir, "tenant", String.valueOf(TenantContext.requireTenantId()))
            .toAbsolutePath().normalize();
    }

    private boolean isSafeExportPath(Path path, Path tenantRoot) {
        if (!path.startsWith(tenantRoot)
            || Files.isSymbolicLink(path)
            || Files.isSymbolicLink(tenantRoot)) {
            return false;
        }
        try {
            Path realRoot = tenantRoot.toRealPath();
            Path existingParent = path.getParent();
            while (existingParent != null
                && !Files.exists(existingParent, LinkOption.NOFOLLOW_LINKS)) {
                existingParent = existingParent.getParent();
            }
            if (existingParent == null
                || Files.isSymbolicLink(existingParent)) {
                return false;
            }
            Path realParent = existingParent.toRealPath();
            if (!realParent.startsWith(realRoot)) {
                return false;
            }
            if (Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
                return path.toRealPath().startsWith(realRoot);
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parseParams(String json) {
        if (json == null || json.isBlank()) return new HashMap<>();
        try {
            return objectMapper.readValue(json, Map.class);
        } catch (Exception e) {
            log.warn("解析导出参数失败, 使用空参数: {}", e.getMessage());
            return new HashMap<>();
        }
    }

    private ExportHeaderConfig parseHeaderConfig(String json) {
        if (json == null || json.isBlank()) return null;
        try {
            return objectMapper.readValue(json, ExportHeaderConfig.class);
        } catch (Exception e) {
            log.warn("解析表头配置失败, 使用默认表头: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 首回调时按列头解析脱敏规则命中的列下标。
     * <p>
     * 列名匹配规则与 {@code ReportMaskService.applyMasks} 一致：优先 label(AS 别名)，回退 key(物理列名)。
     */
    private void resolveMaskTargets(List<ColumnMeta> columns,
                                    List<ReportMaskingService.MaskRule> masks,
                                    Map<Integer, ReportMaskingService.MaskRule> targets) {
        for (ReportMaskingService.MaskRule rule : masks) {
            if (rule == null || rule.columnName() == null) continue;
            Integer idx = null;
            for (int i = 0; i < columns.size(); i++) {
                if (rule.columnName().equals(columns.get(i).getLabel())) {
                    idx = i;
                    break;
                }
            }
            if (idx == null) {
                for (int i = 0; i < columns.size(); i++) {
                    if (rule.columnName().equals(columns.get(i).getKey())) {
                        idx = i;
                        break;
                    }
                }
            }
            if (idx != null) targets.put(idx, rule);
        }
    }

    /** 逐批施加存量脱敏规则；必须在字典翻译与样式求值之前完成。 */
    private void applyMasks(List<List<Object>> batch,
                            Map<Integer, ReportMaskingService.MaskRule> targets) {
        if (targets.isEmpty()) return;
        for (List<Object> row : batch) {
            for (Map.Entry<Integer, ReportMaskingService.MaskRule> entry : targets.entrySet()) {
                int idx = entry.getKey();
                if (idx >= row.size()) continue;
                Object raw = row.get(idx);
                if (raw == null) continue;
                ReportMaskingService.MaskRule rule = entry.getValue();
                row.set(idx, maskService.maskValue(
                        String.valueOf(raw), rule.maskType(), rule.maskRule()));
            }
        }
    }

    private void markFailed(ExportTask task, String msg) {
        task.setStatus("failed");
        task.setErrorMsg(msg);
        task.setFinishedAt(LocalDateTime.now());
        taskMapper.updateById(task);
    }
}
