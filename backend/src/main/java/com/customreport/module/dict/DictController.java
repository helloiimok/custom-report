/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dict;

import com.customreport.common.R;
import com.customreport.module.dict.entity.SysDict;
import com.customreport.module.dict.entity.SysDictType;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/dict")
@RequiredArgsConstructor
@Tag(name = "静态字典管理", description = "字典类型和字典项的 CRUD")
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class DictController {

    private final DictService service;

    // 字典类型 CRUD
    @GetMapping("/types")
    @Operation(summary = "获取所有字典类型列表")
    public R<List<SysDictType>> listTypes() { return R.ok(service.listTypes()); }

    @PostMapping("/types")
    @Operation(summary = "创建字典类型")
    public R<Long> createType(@RequestBody SysDictType t) { return R.ok(service.createType(t)); }

    @PutMapping("/types/{id}")
    @Operation(summary = "更新字典类型")
    @ApiResponse(responseCode = "404", description = "字典类型不存在")
    public R<Void> updateType(@PathVariable Long id, @RequestBody SysDictType t) {
        t.setId(id);
        service.updateType(t);
        return R.ok();
    }

    @DeleteMapping("/types/{id}")
    @Operation(summary = "删除字典类型")
    @ApiResponse(responseCode = "404", description = "字典类型不存在")
    public R<Void> deleteType(@PathVariable Long id) {
        service.deleteType(id);
        return R.ok();
    }

    // 字典项 CRUD
    @GetMapping("/items")
    @Operation(summary = "获取字典项列表", description = "根据字典类型编码获取所有字典项")
    public R<List<SysDict>> listItems(@RequestParam String typeCode) {
        return R.ok(service.listItems(typeCode));
    }

    @PostMapping("/items")
    @Operation(summary = "创建字典项")
    public R<Long> createItem(@RequestBody SysDict d) { return R.ok(service.createItem(d)); }

    @PutMapping("/items/{id}")
    @Operation(summary = "更新字典项")
    @ApiResponse(responseCode = "404", description = "字典项不存在")
    public R<Void> updateItem(@PathVariable Long id, @RequestBody SysDict d) {
        d.setId(id);
        service.updateItem(d);
        return R.ok();
    }

    @DeleteMapping("/items/{id}")
    @Operation(summary = "删除字典项")
    @ApiResponse(responseCode = "404", description = "字典项不存在")
    public R<Void> deleteItem(@PathVariable Long id) {
        service.deleteItem(id);
        return R.ok();
    }

    /** 给前端 select 用的精简接口 */
    @GetMapping("/active")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "获取生效字典项", description = "返回精简的 code+label 列表，供前端下拉框使用")
    public R<List<Map<String, Object>>> active(@RequestParam String typeCode) {
        List<SysDict> items = service.listActiveItems(typeCode);
        List<Map<String, Object>> r = items.stream().map(i -> {
            Map<String, Object> m = new java.util.LinkedHashMap<>();
            m.put("code", i.getCode());
            m.put("label", i.getLabel());
            return m;
        }).collect(java.util.stream.Collectors.toList());
        return R.ok(r);
    }
}
