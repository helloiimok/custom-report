/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.cellstyle.controller;

import com.customreport.common.R;
import com.customreport.module.cellstyle.entity.ReportColumnStyle;
import com.customreport.module.cellstyle.service.ReportColumnStyleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/reports/{reportId}/cell-styles")
@RequiredArgsConstructor
@Tag(name = "条件样式", description = "报表单元格条件着色规则 (有序、首命中)")
public class ReportColumnStyleController {

    private final ReportColumnStyleService service;

    @GetMapping
    @Operation(summary = "规则列表", description = "按 priority 升序")
    public R<List<ReportColumnStyle>> list(@PathVariable Long reportId) {
        return R.ok(service.list(reportId));
    }

    @PostMapping
    @Operation(summary = "创建规则", description = "priority 缺省追加到末尾")
    public R<ReportColumnStyle> create(@PathVariable Long reportId,
                                       @RequestBody ReportColumnStyle req) {
        return R.ok(service.create(reportId, req));
    }

    @PutMapping("/{styleId}")
    @Operation(summary = "更新规则", description = "可改条件/样式/priority/enabled")
    public R<Void> update(@PathVariable Long reportId,
                          @PathVariable Long styleId,
                          @RequestBody ReportColumnStyle req) {
        service.update(reportId, styleId, req);
        return R.ok(null);
    }

    @DeleteMapping("/{styleId}")
    @Operation(summary = "删除规则")
    public R<Void> delete(@PathVariable Long reportId, @PathVariable Long styleId) {
        service.delete(reportId, styleId);
        return R.ok(null);
    }

    @PostMapping("/validate")
    @Operation(summary = "条件语法校验", description = "mode=expr 表达式文本 / mode=band 单档区间；返回 {ok, ast} 或 400{position, message}，不执行报表")
    public R<java.util.Map<String, Object>> validate(@PathVariable Long reportId,
                                                     @RequestBody com.customreport.module.cellstyle.dto.CellStyleValidateRequest req) {
        return R.ok(service.validateCondition(req));
    }

    @PostMapping("/preview")
    @Operation(summary = "样本行试算", description = "以提交规则+样本行(显示值)跑同一引擎，返回 {styleDefs, cellStyles}")
    public R<java.util.Map<String, Object>> preview(@PathVariable Long reportId,
                                                    @RequestBody com.customreport.module.cellstyle.dto.CellStylePreviewRequest req) {
        return R.ok(service.preview(req));
    }
}
