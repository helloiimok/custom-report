/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.infra.metadata;

import com.customreport.common.R;
import com.customreport.infra.audit.AdminAuditService;
import com.customreport.infra.metadata.dto.ColumnInfo;
import com.customreport.infra.metadata.dto.TableInfo;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/datasources/{dsId}/metadata")
@RequiredArgsConstructor
@Tag(name = "数据源元数据", description = "查询数据源的表结构、列信息、缓存管理")
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class MetaDataController {

    private final MetaDataService service;
    private final AdminAuditService adminAudit;

    @GetMapping("/tables")
    @Operation(summary = "获取表列表", description = "查询数据源的表列表，支持按 schema 和关键字筛选")
    public R<List<TableInfo>> tables(@PathVariable("dsId") Long dsId,
                                     @RequestParam(required = false) String schema,
                                     @RequestParam(required = false) String keyword,
                                     @RequestParam(required = false, defaultValue = "200") Integer limit) {
        return R.ok(service.listTables(dsId, schema, keyword, limit == null || limit <= 0 ? 200 : Math.min(limit, 2000)));
    }

    @GetMapping("/columns")
    @Operation(summary = "获取列信息", description = "查询指定表的所有列信息（名称、类型、注释等）")
    public R<List<ColumnInfo>> columns(@PathVariable("dsId") Long dsId,
                                       @RequestParam String table,
                                       @RequestParam(required = false) String schema) {
        return R.ok(service.listColumns(dsId, schema, table));
    }

    @PostMapping("/cache/clear")
    @Operation(summary = "清除元数据缓存", description = "清除指定数据源的元数据缓存，下次查询将重新加载")
    public R<Void> clearCache(@PathVariable("dsId") Long dsId, HttpServletRequest request) {
        long start = System.currentTimeMillis();
        try {
            service.invalidateCache(dsId);
            adminAudit.success("METADATA_CACHE_CLEAR", "datasource_metadata", dsId, null,
                Map.of("datasourceId", dsId), start, request);
            return R.ok(null);
        } catch (RuntimeException e) {
            adminAudit.failure("METADATA_CACHE_CLEAR", "datasource_metadata", dsId, null,
                Map.of("datasourceId", dsId), e, start, request);
            throw e;
        }
    }
}
