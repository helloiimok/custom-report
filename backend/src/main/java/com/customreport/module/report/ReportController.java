/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.report;

import com.customreport.common.RuntimeContext;
import com.customreport.common.R;
import com.customreport.common.PageResult;
import com.customreport.common.contract.CompositeReportQueryService;
import com.customreport.common.contract.CompositeSubReportRef;
import com.customreport.common.contract.ReportColumnDictConfig;
import com.customreport.common.contract.ReportColumnDictConfigService;
import com.customreport.module.report.dto.ExecuteRequest;
import com.customreport.module.report.dto.ExecuteResponse;
import com.customreport.module.report.dto.ReportExportDefinition;
import com.customreport.module.report.dto.ReportRequest;
import com.customreport.common.contract.ExportFormat;
import com.customreport.common.contract.ReportExportService;
import com.customreport.infra.web.ClientIpResolver;
import com.customreport.infra.exec.ExecutionResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import com.customreport.module.report.dto.ReportVO;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/reports")
@RequiredArgsConstructor
@Tag(name = "报表管理", description = "报表定义 CRUD、执行查询、导出、合订子报表、列字典配置")
public class ReportController {

    private final ReportService service;
    private final CompositeReportQueryService compositeReportQueryService;
    private final ReportExportService exportService;
    private final ReportColumnDictConfigService columnDictConfigService;
    private final ClientIpResolver ipResolver;

    @GetMapping
    @Operation(summary = "分页查询报表列表", description = "支持按关键字和分类筛选，自动应用权限过滤")
    public R<PageResult<ReportVO>> page(
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "20") long pageSize,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long categoryId) {
        return R.ok(service.page(pageNum, pageSize, keyword, categoryId));
    }

    @GetMapping("/{id}")
    @Operation(summary = "获取报表详情")
    @ApiResponse(responseCode = "404", description = "报表不存在")
    public R<ReportVO> get(@PathVariable Long id) {
        return R.ok(service.get(id));
    }

    @PostMapping
    @Operation(summary = "创建报表", description = "创建报表定义，包含 SQL 模板和参数配置")
    public R<Long> create(@Valid @RequestBody ReportRequest req) {
        return R.ok(service.create(req));
    }

    @PutMapping("/{id}")
    @Operation(summary = "更新报表", description = "更新报表定义、SQL 模板、参数等配置")
    @ApiResponse(responseCode = "404", description = "报表不存在")
    public R<Void> update(@PathVariable Long id, @Valid @RequestBody ReportRequest req) {
        req.setId(id);
        service.update(req);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "删除报表")
    @ApiResponse(responseCode = "404", description = "报表不存在")
    public R<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return R.ok();
    }

    @PostMapping("/{id}/execute")
    @Operation(summary = "执行报表查询", description = "根据报表定义和参数执行 SQL 查询，支持运行时数据源覆盖。自动记录审计日志")
    @ApiResponse(responseCode = "404", description = "报表不存在")
    public R<ExecuteResponse> execute(@PathVariable Long id, @RequestBody(required = false) ExecuteRequest req,
                                      HttpServletRequest request) {
        String ip = ipResolver.resolve(request);
        String ua = request.getHeader("User-Agent");
        // 运行时数据源覆盖：优先取请求中的 datasourceId
        if (req != null && req.getDatasourceId() != null) {
            RuntimeContext.set("datasourceId", String.valueOf(req.getDatasourceId()));
        }
        return R.ok(service.execute(id, req, ip, ua));
    }

    @PostMapping("/{id}/preview-sql")
    @Operation(summary = "预览 SQL", description = "将 SQL 模板中的占位符替换为 ?，用于前端展示实际执行的 SQL")
    public R<String> previewSql(@PathVariable Long id, @RequestBody(required = false) ExecuteRequest req) {
        ReportVO r = service.get(id);
        String tpl = r.getSqlTemplate() == null ? "" : r.getSqlTemplate();
        java.util.Map<String, Object> params = req == null || req.getParams() == null ? java.util.Map.of() : req.getParams();
        String preview = tpl.replaceAll("#\\{[^}]+\\}", "?");
        return R.ok(preview);
    }

    /**
     * M7-C: 报表结果导出 (xlsx / pdf)。GET 请求, 参数走 query string。
     * format=xlsx (默认) 或 format=pdf
     */
    @GetMapping("/{id}/export")
    @Operation(summary = "导出报表", description = "同步导出报表结果为 xlsx 或 pdf 文件")
    public void export(@PathVariable Long id,
                       @RequestParam(required = false) String format,
                       @RequestParam(required = false) Integer maxRows,
                       @RequestParam(required = false) Integer timeoutSec,
                       @RequestParam(required = false) String headerConfig,
                       @RequestParam Map<String, Object> params,
                       HttpServletResponse response) throws IOException {
        String fmt = (format == null || format.isBlank()) ? "xlsx" : format.toLowerCase();
        ExecutionResult result = service.executeForExport(id, params, maxRows, timeoutSec);
        ReportVO rep = service.get(id);
        String fileName = rep.getName() == null ? ("report_" + id) : rep.getName();
        com.customreport.common.contract.ExportHeaderConfig cfg = parseHeaderConfig(headerConfig);
        response.setContentType("pdf".equals(fmt) ? "application/pdf"
                : "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setCharacterEncoding("utf-8");
        String encoded = URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20");
        String extension = "pdf".equals(fmt) ? ".pdf" : ".xlsx";
        response.setHeader("Content-disposition", "attachment;filename*=utf-8''" + encoded + extension);
        exportService.export(result, "pdf".equals(fmt) ? ExportFormat.PDF : ExportFormat.XLSX,
                "pdf".equals(fmt) ? fileName : "Data", cfg, response.getOutputStream());
    }

    private com.customreport.common.contract.ExportHeaderConfig parseHeaderConfig(String json) {
        if (json == null || json.isBlank()) return null;
        try {
            return new com.fasterxml.jackson.databind.ObjectMapper()
                .readValue(json, com.customreport.common.contract.ExportHeaderConfig.class);
        } catch (Exception e) {
            return null;
        }
    }

    @GetMapping("/{id}/sub-reports")
    @Operation(summary = "获取合订子报表列表", description = "查询合订报表的子报表引用列表")
    public R<List<CompositeSubReportRef>> listSubReports(@PathVariable Long id) {
        return R.ok(compositeReportQueryService.listSubReportRefs(id));
    }

    @PutMapping("/{id}/sub-reports")
    @Operation(summary = "设置合订子报表", description = "全量替换合订报表的子报表引用列表")
    public R<List<CompositeSubReportRef>> setSubReports(@PathVariable Long id, @RequestBody List<Long> subReportIds) {
        return R.ok(compositeReportQueryService.replaceSubReportRefs(id, subReportIds));
    }

    /**
     * 导出报表定义（JSON 格式，含参数/脱敏/合订子报表）
     */
    @GetMapping("/{id}/export-definition")
    @Operation(summary = "导出报表定义", description = "将报表定义导出为 JSON 格式，包含参数配置、脱敏规则、合订子报表")
    public R<ReportExportDefinition> exportDefinition(@PathVariable Long id) {
        return R.ok(service.exportDefinition(id));
    }

    /**
     * 导入报表定义（JSON 格式）。code 已存在则覆盖，不存在则新建。
     */
    @PostMapping("/import-definition")
    @Operation(summary = "导入报表定义", description = "从 JSON 导入报表定义。如果 code 已存在则覆盖，不存在则新建")
    public R<Map<String, Object>> importDefinition(@RequestBody ReportExportDefinition def) {
        return R.ok(service.importDefinition(def));
    }

    @PostMapping("/import-definition/preview")
    @Operation(summary = "预览导入差异", description = "按 code 比对现有报表，返回新增/更新及字段变更，不实际导入")
    public R<Map<String, Object>> previewImportDefinition(@RequestBody ReportExportDefinition def) {
        return R.ok(service.previewImportDefinition(def));
    }

    // ===== 列转换配置（字典映射 + 日期格式化） =====

    @GetMapping("/{id}/column-dicts")
    @Operation(summary = "获取列字典配置", description = "查询报表的列转换配置（字典映射 + 日期格式化）")
    public R<List<ReportColumnDictConfig>> listColumnDicts(@PathVariable Long id) {
        return R.ok(columnDictConfigService.listConfigs(id));
    }

    @PutMapping("/{id}/column-dicts")
    @Operation(summary = "保存列字典配置", description = "全量替换报表的列转换配置")
    public R<Void> saveColumnDicts(@PathVariable Long id, @RequestBody List<ReportColumnDictConfig> items) {
        columnDictConfigService.replaceConfigs(id, items);
        return R.ok();
    }
}


