/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dataset.controller;

import com.customreport.common.PageResult;
import com.customreport.common.R;
import com.customreport.module.dataset.dto.DataScopeRuleRequest;
import com.customreport.module.dataset.dto.DataScopeRuleVO;
import com.customreport.module.dataset.dto.DatasetSaveRequest;
import com.customreport.module.dataset.dto.DatasetVO;
import com.customreport.module.dataset.entity.ReportDataScopeRule;
import com.customreport.module.dataset.service.DataScopeExplanation;
import com.customreport.module.dataset.service.DataScopeService;
import com.customreport.module.dataset.service.DatasetService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/datasets")
@RequiredArgsConstructor
@Tag(name = "Dataset 管理", description = "可复用查询数据集和字段元数据管理")
public class DatasetController {

    private final DatasetService service;
    private final DataScopeService dataScopeService;

    @GetMapping
    @Operation(summary = "分页查询 Dataset")
    public R<PageResult<DatasetVO>> page(
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "20") long pageSize,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer status) {
        return R.ok(service.page(pageNum, pageSize, keyword, status));
    }

    @GetMapping("/{id}")
    @Operation(summary = "获取 Dataset 详情", description = "返回 SQL 定义和字段元数据")
    public R<DatasetVO> get(@PathVariable Long id) {
        return R.ok(service.get(id));
    }

    @PostMapping
    @Operation(summary = "创建 Dataset")
    public R<Long> create(@RequestBody DatasetSaveRequest request) {
        return R.ok(service.create(request));
    }

    @PutMapping("/{id}")
    @Operation(summary = "更新 Dataset")
    public R<Void> update(@PathVariable Long id, @RequestBody DatasetSaveRequest request) {
        service.update(id, request);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "删除 Dataset", description = "存在指标或报表引用时拒绝删除")
    public R<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return R.ok();
    }

    @PostMapping("/{id}/discover-fields")
    @Operation(summary = "自动发现字段", description = "执行 Dataset SQL 并 LIMIT 0，自动推断字段名和类型，返回字段列表（不持久化）")
    public R<java.util.List<com.customreport.module.dataset.dto.DatasetFieldRequest>> discoverFields(@PathVariable Long id) {
        return R.ok(service.discoverFields(id));
    }

    // ===== 行级数据权限规则管理 =====

    @GetMapping("/{id}/scope-rules")
    @Operation(summary = "获取数据权限规则列表")
    public R<List<DataScopeRuleVO>> listScopeRules(@PathVariable Long id) {
        return R.ok(dataScopeService.listRules(id));
    }

    @GetMapping("/{id}/scope-rules/explanation")
    @Operation(summary = "解释当前用户的数据权限",
        description = "返回生效角色、规则分组、参数和最终 SQL 条件，仅 Dataset 所有者或 SUPER_ADMIN 可调用")
    public R<DataScopeExplanation> explainScopeRules(@PathVariable Long id) {
        return R.ok(dataScopeService.explainForManagement(id));
    }

    @PostMapping("/{id}/scope-rules")
    @Operation(summary = "创建数据权限规则")
    public R<Long> createScopeRule(@PathVariable Long id, @Valid @RequestBody DataScopeRuleRequest request) {
        return R.ok(dataScopeService.createRule(id, request));
    }

    @PutMapping("/{id}/scope-rules/{ruleId}")
    @Operation(summary = "更新数据权限规则")
    public R<Void> updateScopeRule(@PathVariable Long id, @PathVariable Long ruleId,
                                   @Valid @RequestBody DataScopeRuleRequest request) {
        dataScopeService.updateRule(id, ruleId, request);
        return R.ok();
    }

    @DeleteMapping("/{id}/scope-rules/{ruleId}")
    @Operation(summary = "删除数据权限规则")
    public R<Void> deleteScopeRule(@PathVariable Long id, @PathVariable Long ruleId) {
        dataScopeService.deleteRule(id, ruleId);
        return R.ok();
    }

    @PostMapping("/{id}/scope-rules/preview")
    @Operation(summary = "预览数据权限", description = "返回当前规则下的 SQL 和执行结果的前 N 行，仅 Dataset 所有者或 SUPER_ADMIN 可调用")
    public R<java.util.Map<String, Object>> previewScope(@PathVariable Long id) {
        return R.ok(dataScopeService.preview(id));
    }
}
