/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.permission.controller;

import com.customreport.common.BizException;
import com.customreport.common.R;
import com.customreport.module.category.entity.ReportCategory;
import com.customreport.module.category.mapper.ReportCategoryMapper;
import com.customreport.module.permission.entity.SysRoleCategory;
import com.customreport.module.permission.mapper.SysRoleCategoryMapper;
import com.customreport.module.permission.service.PermissionVersionService;
import com.customreport.module.user.entity.SysRole;
import com.customreport.module.user.mapper.SysRoleMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * M7-D 分类授权管理 (超管使用)
 *
 * 端点:
 *   GET  /api/category-permissions/{categoryId}/roles -> 列出已授权角色
 *   PUT  /api/category-permissions/{categoryId}/roles -> 全量替换
 *   GET  /api/category-permissions/all -> 全部分类-角色映射
 */
@Slf4j
@RestController
@RequestMapping("/api/category-permissions")
@RequiredArgsConstructor
@Tag(name = "分类权限管理", description = "分类的角色授权管理（超管使用）")
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class CategoryPermissionController {

    private final SysRoleCategoryMapper rcMapper;
    private final SysRoleMapper roleMapper;
    private final ReportCategoryMapper categoryMapper;
    private final PermissionVersionService permissionVersionService;

    @GetMapping("/{categoryId}/roles")
    @Operation(summary = "获取分类的角色授权列表", description = "返回所有角色及其对该分类的授权状态")
    public R<List<Map<String, Object>>> rolesOfCategory(@PathVariable Long categoryId) {
        List<Long> roleIds = rcMapper.selectRoleIdsByCategoryId(categoryId);
        List<SysRole> all = roleMapper.selectList(null);
        List<Map<String, Object>> result = all.stream().map(r -> {
            Map<String, Object> m = new HashMap<>();
            m.put("id", r.getId());
            m.put("code", r.getCode());
            m.put("name", r.getName());
            m.put("granted", roleIds.contains(r.getId()));
            return m;
        }).collect(Collectors.toList());
        return R.ok(result);
    }

    @PutMapping("/{categoryId}/roles")
    @Transactional
    @Operation(summary = "设置分类的角色授权", description = "全量替换分类的角色授权（传入 roleIds 列表）。变更后受影响用户需重新登录以生效。")
    @ApiResponse(responseCode = "404", description = "分类不存在")
    public R<Void> setRoles(@PathVariable Long categoryId, @RequestBody Map<String, Object> body) {
        ReportCategory c = categoryMapper.selectById(categoryId);
        if (c == null) throw new BizException("分类不存在: " + categoryId);

        // 收集变更前的角色 ID (用于版本号更新)
        List<Long> oldRoleIds = rcMapper.selectRoleIdsByCategoryId(categoryId)
            .stream().collect(Collectors.toList());

        @SuppressWarnings("unchecked")
        List<Object> ids = (List<Object>) body.get("roleIds");
        rcMapper.deleteByCategoryId(categoryId);
        List<Long> newRoleIds = new ArrayList<>();
        if (ids != null) {
            LocalDateTime now = LocalDateTime.now();
            for (Object o : ids) {
                Long rid = Long.valueOf(o.toString());
                SysRoleCategory rc = new SysRoleCategory();
                rc.setRoleId(rid);
                rc.setCategoryId(categoryId);
                rc.setCreatedAt(now);
                rcMapper.insert(rc);
                newRoleIds.add(rid);
            }
        }

        // 合并新旧角色 ID, 对受影响用户的 permission_version +1 (权限实时生效)
        List<Long> affectedRoleIds = new ArrayList<>(oldRoleIds);
        for (Long rid : newRoleIds) {
            if (!affectedRoleIds.contains(rid)) affectedRoleIds.add(rid);
        }
        if (!affectedRoleIds.isEmpty()) {
            permissionVersionService.incrementByRoleIds(affectedRoleIds);
            log.info("分类授权变更 categoryId={}, 受影响角色={}, 用户权限版本号已更新", categoryId, affectedRoleIds);
        }
        return R.ok();
    }

    @GetMapping("/all")
    @Operation(summary = "获取全部分类-角色映射", description = "返回所有分类及其已授权的角色ID列表")
    public R<List<Map<String, Object>>> all() {
        List<ReportCategory> cats = categoryMapper.selectList(null);
        List<SysRoleCategory> rcs = rcMapper.selectList(null);
        return R.ok(cats.stream().map(c -> {
            Map<String, Object> m = new HashMap<>();
            m.put("categoryId", c.getId());
            m.put("categoryName", c.getName());
            m.put("roleIds", rcs.stream()
                .filter(rc -> rc.getCategoryId().equals(c.getId()))
                .map(SysRoleCategory::getRoleId)
                .collect(Collectors.toList()));
            return m;
        }).collect(Collectors.toList()));
    }
}
