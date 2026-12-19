/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.permission.service;

import com.customreport.common.BizException;
import com.customreport.common.contract.ReportAccessReference;
import com.customreport.common.contract.ReportPermissionStore;
import com.customreport.module.permission.mapper.SysRoleCategoryMapper;
import com.customreport.module.permission.mapper.SysRoleReportMapper;
import com.customreport.module.user.entity.SysRole;
import com.customreport.module.user.mapper.SysRoleMapper;
import com.customreport.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * M7-D 权限服务
 *
 * 规则:
 * 1. SUPER_ADMIN 永远有所有权限, 不过滤
 * 2. 其他角色: 可见分类 = 直接授权分类 + 这些分类的所有后代
 * 3. 没授权 = 看不到任何分类/报表
 * 4. 报表权限继承自分类 + 可单独授权 (sys_role_report)
 *    - 可见报表 = 分类内报表 ∪ 直接授权报表
 */
@Service
@RequiredArgsConstructor
public class PermissionService {

    private final SysRoleCategoryMapper roleCategoryMapper;
    private final SysRoleReportMapper roleReportMapper;
    private final SysRoleMapper roleMapper;
    private final ReportPermissionStore permissionStore;

    private static final String SUPER_ADMIN = "SUPER_ADMIN";

    /** 当前用户是否超管 */
    public boolean isSuperAdmin() {
        return currentRoles().contains(SUPER_ADMIN);
    }

    /** 当前用户可见的分类 ID 集合 (含后代) */
    public Set<Long> visibleCategoryIds() {
        if (isSuperAdmin()) return null; // null = 全部可见
        List<String> roles = currentRoles();
        if (roles.isEmpty()) return Collections.emptySet();
        List<SysRole> roleEntities = roleMapper.selectList(null);
        Map<String, Long> codeToId = roleEntities.stream()
            .collect(Collectors.toMap(SysRole::getCode, SysRole::getId, (a, b) -> a));

        Set<Long> result = new HashSet<>();
        for (String code : roles) {
            Long rid = codeToId.get(code);
            if (rid == null) continue;
            List<Long> directIds = roleCategoryMapper.selectCategoryIdsByRoleId(rid);
            if (directIds.isEmpty()) continue;
            result.addAll(expandToDescendants(directIds));
        }
        return result;
    }

    /** 当前用户通过 sys_role_report 直接授权的报表 ID 集合 (不含分类继承的) */
    public Set<Long> visibleReportIds() {
        if (isSuperAdmin()) return null; // null = 全部可见
        List<String> roles = currentRoles();
        if (roles.isEmpty()) return Collections.emptySet();
        List<SysRole> roleEntities = roleMapper.selectList(null);
        Map<String, Long> codeToId = roleEntities.stream()
            .collect(Collectors.toMap(SysRole::getCode, SysRole::getId, (a, b) -> a));

        Set<Long> roleIds = new HashSet<>();
        for (String code : roles) {
            Long rid = codeToId.get(code);
            if (rid != null) roleIds.add(rid);
        }
        if (roleIds.isEmpty()) return Collections.emptySet();

        return new HashSet<>(roleReportMapper.selectReportIdsByRoleIds(roleIds));
    }

    /**
     * Enforces the shared report access rule used by report CRUD and history APIs.
     */
    public void ensureCanAccessReport(ReportAccessReference report) {
        Set<Long> allowedCategories = visibleCategoryIds();
        if (allowedCategories == null) return;
        if (report.getCategoryId() != null && allowedCategories.contains(report.getCategoryId())) {
            return;
        }
        Set<Long> allowedReports = visibleReportIds();
        if (allowedReports.contains(report.getId())) return;
        throw new BizException(403, "无权限访问此报表");
    }

    /**
     * 给定一批分类 ID, 展开为 "自身 + 所有后代" 集合
     */
    public Set<Long> expandToDescendants(List<Long> categoryIds) {
        if (categoryIds == null || categoryIds.isEmpty()) return Collections.emptySet();
        List<ReportPermissionStore.CategoryReference> all = permissionStore.findAllCategories();
        Map<Long, List<Long>> parentToChildren = new HashMap<>();
        for (ReportPermissionStore.CategoryReference c : all) {
            Long parent = c.parentId() == null ? 0L : c.parentId();
            parentToChildren.computeIfAbsent(parent, k -> new ArrayList<>()).add(c.id());
        }
        Set<Long> result = new HashSet<>();
        Deque<Long> stack = new ArrayDeque<>(categoryIds);
        int safety = 0;
        while (!stack.isEmpty() && safety++ < 10000) {
            Long id = stack.pop();
            if (!result.add(id)) continue;
            List<Long> kids = parentToChildren.get(id);
            if (kids != null) stack.addAll(kids);
        }
        return result;
    }

    /** 当前用户角色编码列表 */
    public List<String> currentRoles() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) return Collections.emptyList();
        Object p = auth.getPrincipal();
        if (p instanceof LoginUser u) {
            List<String> roles = u.getRoles();
            if (roles == null) return Collections.emptyList();
            // LoginUser 中角色可能带 ROLE_ 前缀 (来自 GrantedAuthority), 过滤掉
            return roles.stream()
                .map(r -> r.startsWith("ROLE_") ? r.substring(5) : r)
                .collect(Collectors.toList());
        }
        return Collections.emptyList();
    }
}
