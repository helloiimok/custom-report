/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dynamicdict;

import com.customreport.common.PageResult;
import com.customreport.common.R;
import com.customreport.common.RuntimeContext;
import com.customreport.module.dynamicdict.dto.PublicDynamicDictVO;
import com.customreport.module.dynamicdict.entity.DynamicDict;
import com.customreport.module.dynamicdict.service.DynamicDictService;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/dynamic-dicts")
@RequiredArgsConstructor
@Tag(name = "动态字典管理", description = "动态字典 CRUD、取数接口（选项/树懒加载/标签查询）")
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class DynamicDictController {

    private final DynamicDictService service;
    private final ObjectMapper objectMapper;

    /** 解析 context JSON 字符串为 Map, 为空时返回 null */
    private Map<String, Object> parseContext(String context) {
        if (context == null || context.isBlank()) return null;
        try { return objectMapper.readValue(context, Map.class); } catch (Exception e) { return null; }
    }

    /** 用当前请求的 base URL 设置 RuntimeContext._baseUrl, 供 API 模式字典解析相对路径 */
    private void setBaseUrl(HttpServletRequest req) {
        String url = req.getRequestURL().toString();
        int idx = url.indexOf("/", 8); // 跳过 http:// 或 https:// 后的第一个 /
        if (idx > 0) url = url.substring(0, idx);
        RuntimeContext.set("_baseUrl", url);
    }

    // ===== CRUD =====
    @GetMapping
    @Operation(summary = "分页查询动态字典列表", description = "支持按关键字搜索")
    public R<PageResult<DynamicDict>> page(
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "20") long pageSize,
            @RequestParam(required = false) String keyword) {
        return R.ok(service.page(pageNum, pageSize, keyword));
    }

    @GetMapping("/{id}")
    @Operation(summary = "获取动态字典详情")
    @ApiResponse(responseCode = "404", description = "字典不存在")
    public R<DynamicDict> get(@PathVariable Long id) {
        return R.ok(service.get(id));
    }

    @GetMapping("/by-code/{code}")
    @PreAuthorize("permitAll()")
    @Operation(summary = "根据编码获取动态字典", description = "通过唯一编码查询字典配置")
    public R<PublicDynamicDictVO> getByCode(@PathVariable String code) {
        return R.ok(toPublicVO(service.getByCode(code)));
    }

    @PostMapping
    @Operation(summary = "创建动态字典", description = "创建动态字典配置，支持 manual/sql/api 三种数据源类型")
    public R<Long> create(@RequestBody DynamicDict d) {
        return R.ok(service.create(d));
    }

    @PutMapping("/{id}")
    @Operation(summary = "更新动态字典")
    @ApiResponse(responseCode = "404", description = "字典不存在")
    public R<Void> update(@PathVariable Long id, @RequestBody DynamicDict d) {
        d.setId(id);
        service.update(d);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "删除动态字典")
    @ApiResponse(responseCode = "404", description = "字典不存在")
    public R<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return R.ok();
    }

    // ===== 取数 (供前端下拉调用) =====

    /**
     * 取字典的选项
     * GET /api/dynamic-dicts/{code}/options?parentId=xxx&keyword=xxx
     */
    @GetMapping("/{code}/options")
    @PreAuthorize("permitAll()")
    @Operation(summary = "获取字典选项", description = "根据字典编码获取选项列表。支持按父级和关键字筛选")
    public R<Object> options(
            @PathVariable String code,
            @RequestParam(required = false) Object parentId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String context,
            HttpServletRequest request) {
        setBaseUrl(request);
        Map<String, Object> ctx = parseContext(context);
        if (ctx != null) RuntimeContext.putAll(ctx);
        return R.ok(service.loadOptions(code, parentId, keyword, ctx));
    }

    /**
     * 树形字典懒加载子节点
     * GET /api/dynamic-dicts/{code}/children?parentId=xxx
     */
    @GetMapping("/{code}/children")
    @PreAuthorize("permitAll()")
    @Operation(summary = "懒加载树形子节点", description = "树形字典专用，按 parentId 加载下一级子节点")
    public R<List<Map<String, Object>>> children(
            @PathVariable String code,
            @RequestParam(required = false) Object parentId,
            @RequestParam(required = false) String context,
            HttpServletRequest request) {
        setBaseUrl(request);
        Map<String, Object> ctx = parseContext(context);
        if (ctx != null) RuntimeContext.putAll(ctx);
        Object result = service.loadOptions(code, parentId, null, ctx);
        if (result instanceof List<?> list) {
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> typed = (List<Map<String, Object>>) list;
            return R.ok(typed);
        }
        return R.ok(List.of());
    }

    /**
     * 取单个 value 的 label / fullPath (M9 嵌入预填场景用)
     * GET /api/dynamic-dicts/{code}/label?value=xxx
     * 树形: {value, label, fullPath}
     * 非树形: {value, label}
     */
    @GetMapping("/{code}/label")
    @PreAuthorize("permitAll()")
    @Operation(summary = "获取字典标签", description = "根据 value 查询对应的 label。树形字典同时返回完整路径 fullPath")
    public R<Map<String, Object>> label(
            @PathVariable String code,
            @RequestParam String value,
            @RequestParam(required = false) String context,
            HttpServletRequest request) {
        setBaseUrl(request);
        Map<String, Object> ctx = parseContext(context);
        if (ctx != null) RuntimeContext.putAll(ctx);
        return R.ok(service.getLabelByValue(code, value));
    }

    private PublicDynamicDictVO toPublicVO(DynamicDict dict) {
        PublicDynamicDictVO vo = new PublicDynamicDictVO();
        vo.setCode(dict.getCode());
        vo.setName(dict.getName());
        vo.setRemoteSearch(dict.getRemoteSearch());
        vo.setKeywordParam(dict.getKeywordParam());
        vo.setTreeMode(dict.getTreeMode());
        vo.setTreeRootValue(dict.getTreeRootValue());
        vo.setLazyThreshold(dict.getLazyThreshold());
        vo.setCascaderMode(dict.getCascaderMode());
        return vo;
    }
}
