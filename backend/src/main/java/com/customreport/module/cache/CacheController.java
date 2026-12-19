/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.cache;

import com.customreport.common.R;
import com.customreport.infra.audit.AdminAuditService;
import com.customreport.infra.exec.SqlExecutor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/cache")
@RequiredArgsConstructor
@Tag(name = "查询缓存管理", description = "查看缓存统计、清空缓存")
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class CacheController {

    private final SqlExecutor sqlExecutor;
    private final AdminAuditService adminAudit;

    @GetMapping("/stats")
    @Operation(summary = "缓存统计")
    public R<Map<String, Object>> stats() {
        return R.ok(sqlExecutor.cacheStats());
    }

    @GetMapping("/keys")
    @Operation(summary = "缓存 Key 列表")
    public R<List<String>> keys() {
        return R.ok(sqlExecutor.cacheKeys());
    }

    @DeleteMapping
    @Operation(summary = "清空缓存")
    public R<Void> clear(HttpServletRequest request) {
        long start = System.currentTimeMillis();
        try {
            sqlExecutor.clearCache();
            adminAudit.success("QUERY_CACHE_CLEAR_ALL", "query_cache", null, null,
                Map.of("scope", "all"), start, request);
            return R.ok();
        } catch (RuntimeException e) {
            adminAudit.failure("QUERY_CACHE_CLEAR_ALL", "query_cache", null, null,
                Map.of("scope", "all"), e, start, request);
            throw e;
        }
    }

    @PostMapping("/by-datasource/{datasourceId}")
    @Operation(summary = "按数据源清缓存", description = "数据源结构变更时清除该数据源的所有查询缓存")
    public R<Void> clearByDatasource(@PathVariable Long datasourceId, HttpServletRequest request) {
        long start = System.currentTimeMillis();
        Map<String, Object> payload = Map.of("datasourceId", datasourceId);
        try {
            sqlExecutor.clearCacheByDatasource(datasourceId);
            adminAudit.success("QUERY_CACHE_CLEAR_DATASOURCE", "query_cache", datasourceId, null,
                payload, start, request);
            return R.ok();
        } catch (RuntimeException e) {
            adminAudit.failure("QUERY_CACHE_CLEAR_DATASOURCE", "query_cache", datasourceId, null,
                payload, e, start, request);
            throw e;
        }
    }

    @PostMapping("/by-sql")
    @Operation(summary = "按 SQL 清缓存", description = "报表定义变更时清除该 SQL 的所有参数缓存")
    public R<Void> clearBySql(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        Long datasourceId = ((Number) body.get("datasourceId")).longValue();
        String sqlTemplate = (String) body.get("sqlTemplate");
        long start = System.currentTimeMillis();
        Map<String, Object> payload = Map.of("datasourceId", datasourceId);
        try {
            sqlExecutor.clearCacheBySql(datasourceId, sqlTemplate);
            adminAudit.success("QUERY_CACHE_CLEAR_SQL", "query_cache", datasourceId, null,
                payload, start, request);
            return R.ok();
        } catch (RuntimeException e) {
            adminAudit.failure("QUERY_CACHE_CLEAR_SQL", "query_cache", datasourceId, null,
                payload, e, start, request);
            throw e;
        }
    }
}
