/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.datasource;

import com.customreport.common.R;
import com.customreport.common.PageResult;
import com.customreport.infra.audit.AdminAuditService;
import com.customreport.infra.exec.ExecutionResult;
import com.customreport.infra.exec.SqlExecutor;
import com.customreport.module.datasource.dto.DatasourceReferenceVO;
import com.customreport.module.datasource.dto.DatasourceRequest;
import com.customreport.module.datasource.dto.DatasourceOptionVO;
import com.customreport.module.datasource.dto.DatasourceVO;
import com.customreport.module.datasource.dto.SqlPreviewRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/datasources")
@RequiredArgsConstructor
@Tag(name = "数据源管理", description = "数据库连接配置、连接测试")
public class DatasourceController {

    private final DatasourceService service;
    private final AdminAuditService adminAudit;
    private final SqlExecutor sqlExecutor;

    @GetMapping
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "分页查询数据源列表", description = "支持按关键字搜索")
    public R<PageResult<DatasourceVO>> page(
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "20") long pageSize,
            @RequestParam(required = false) String keyword) {
        return R.ok(service.page(pageNum, pageSize, keyword));
    }

    @GetMapping("/all")
    @Operation(summary = "获取全部数据源选项", description = "仅返回 id、名称、类型和状态，不暴露连接地址或账号")
    public R<List<DatasourceOptionVO>> listAll() {
        return R.ok(service.listAll());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "获取数据源详情")
    @ApiResponse(responseCode = "404", description = "数据源不存在")
    public R<DatasourceVO> get(@PathVariable Long id) {
        return R.ok(service.get(id));
    }

    @PostMapping
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Transactional
    @Operation(summary = "创建数据源", description = "新增数据库连接配置（PostgreSQL/Oracle/MySQL）")
    public R<Long> create(@Valid @RequestBody DatasourceRequest req, HttpServletRequest request) {
        long start = System.currentTimeMillis();
        try {
            Long id = service.create(req);
            adminAudit.success("DATASOURCE_CREATE", "datasource", id, req.getName(),
                safePayload(req), start, request);
            return R.ok(id);
        } catch (RuntimeException e) {
            adminAudit.failure("DATASOURCE_CREATE", "datasource", req.getId(), req.getName(),
                safePayload(req), e, start, request);
            throw e;
        }
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Transactional
    @Operation(summary = "更新数据源", description = "修改数据库连接配置，更新后自动清除连接池缓存")
    @ApiResponse(responseCode = "404", description = "数据源不存在")
    public R<Void> update(@PathVariable Long id, @Valid @RequestBody DatasourceRequest req,
                          HttpServletRequest request) {
        req.setId(id);
        long start = System.currentTimeMillis();
        try {
            service.update(req);
            adminAudit.success("DATASOURCE_UPDATE", "datasource", id, req.getName(),
                safePayload(req), start, request);
            return R.ok();
        } catch (RuntimeException e) {
            adminAudit.failure("DATASOURCE_UPDATE", "datasource", id, req.getName(),
                safePayload(req), e, start, request);
            throw e;
        }
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Transactional
    @Operation(summary = "删除数据源")
    @ApiResponse(responseCode = "404", description = "数据源不存在")
    public R<Void> delete(@PathVariable Long id, HttpServletRequest request) {
        long start = System.currentTimeMillis();
        try {
            service.delete(id);
            adminAudit.success("DATASOURCE_DELETE", "datasource", id, null,
                Map.of("datasourceId", id), start, request);
            return R.ok();
        } catch (RuntimeException e) {
            adminAudit.failure("DATASOURCE_DELETE", "datasource", id, null,
                Map.of("datasourceId", id), e, start, request);
            throw e;
        }
    }

    @GetMapping("/{id}/references")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "查询数据源引用", description = "返回引用该数据源的数据集、报表和动态字典")
    public R<DatasourceReferenceVO> references(@PathVariable Long id) {
        return R.ok(service.references(id));
    }

    @PostMapping("/{id}/migrate-delete")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "迁移引用并删除数据源", description = "把数据集、报表、动态字典迁移到目标数据源后删除源数据源")
    public R<java.util.Map<String, Object>> migrateAndDelete(
            @PathVariable Long id,
            @RequestParam Long targetId,
            @RequestParam(defaultValue = "false") boolean force,
            HttpServletRequest request) {
        long start = System.currentTimeMillis();
        try {
            java.util.Map<String, Object> result = service.migrateAndDelete(id, targetId, force);
            adminAudit.success("DATASOURCE_MIGRATE_DELETE", "datasource", id,
                "migrate to " + targetId, java.util.Map.of("sourceId", id, "targetId", targetId), start, request);
            return R.ok(result);
        } catch (RuntimeException e) {
            adminAudit.failure("DATASOURCE_MIGRATE_DELETE", "datasource", id,
                "migrate to " + targetId, java.util.Map.of("sourceId", id, "targetId", targetId), e, start, request);
            throw e;
        }
    }

    @PostMapping("/{id}/test")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "测试已保存的数据源连接", description = "验证数据源连接是否可用")
    public R<Map<String, Object>> test(@PathVariable Long id, HttpServletRequest request) {
        long start = System.currentTimeMillis();
        try {
            boolean ok = service.testConnection(id);
            adminAudit.success("DATASOURCE_TEST", "datasource", id, null,
                Map.of("datasourceId", id, "success", ok), start, request);
            return R.ok(Map.of("success", ok, "message", ok ? "连接成功" : "连接失败"));
        } catch (RuntimeException e) {
            adminAudit.failure("DATASOURCE_TEST", "datasource", id, null,
                Map.of("datasourceId", id), e, start, request);
            throw e;
        }
    }

    @PostMapping("/test")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "测试新数据源连接", description = "不保存，仅验证传入的连接参数是否可用")
    public R<Map<String, Object>> testNew(@RequestBody DatasourceRequest req, HttpServletRequest request) {
        long start = System.currentTimeMillis();
        try {
            boolean ok = service.testConnection(req);
            adminAudit.success("DATASOURCE_TEST_NEW", "datasource", null, req.getName(),
                safePayload(req), start, request);
            return R.ok(Map.of("success", ok, "message", ok ? "连接成功" : "连接失败"));
        } catch (RuntimeException e) {
            adminAudit.failure("DATASOURCE_TEST_NEW", "datasource", null, req.getName(),
                safePayload(req), e, start, request);
            throw e;
        }
    }

    @PostMapping("/{id}/sql-preview")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "只读试运行 SQL", description = "校验单条 SELECT 后执行，最多返回 1000 行，不写入数据库")
    public R<ExecutionResult> previewSql(@PathVariable Long id, @RequestBody SqlPreviewRequest req) {
        int maxRows = req.getMaxRows() != null && req.getMaxRows() > 0
            ? Math.min(req.getMaxRows(), 1000) : 100;
        // SqlExecutor 内部做只读白名单校验与参数绑定
        return R.ok(sqlExecutor.execute(id, req.getSql(), req.getParams(), maxRows, 15, null, false));
    }

    private Map<String, Object> safePayload(DatasourceRequest req) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("name", req.getName());
        payload.put("dbType", req.getDbType());
        payload.put("status", req.getStatus());
        return payload;
    }
}
