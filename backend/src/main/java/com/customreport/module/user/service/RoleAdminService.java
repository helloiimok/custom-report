/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.user.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.customreport.common.BizException;
import com.customreport.common.PageResult;
import com.customreport.common.contract.RoleReferenceCleanup;
import com.customreport.module.permission.service.PermissionVersionService;
import com.customreport.module.user.dto.AdminRoleVO;
import com.customreport.module.user.dto.RoleRequest;
import com.customreport.module.user.entity.SysRole;
import com.customreport.module.user.mapper.SysRoleMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class RoleAdminService {

    private static final Set<String> BUILT_IN_ROLES = Set.of(
        "SUPER_ADMIN", "REPORT_ADMIN", "USER", "PUBLISH_APPROVER", "PLATFORM_OPERATOR");

    private final SysRoleMapper roleMapper;
    private final PermissionVersionService permissionVersionService;
    private final RoleReferenceCleanup roleReferenceCleanup;

    public PageResult<AdminRoleVO> page(long pageNum, long pageSize, String keyword) {
        long normalizedPage = Math.max(1, pageNum);
        long normalizedSize = Math.min(200, Math.max(1, pageSize));
        LambdaQueryWrapper<SysRole> query = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            String value = keyword.trim();
            query.and(w -> w.like(SysRole::getCode, value)
                .or().like(SysRole::getName, value));
        }
        query.orderByAsc(SysRole::getId);
        Page<SysRole> result = roleMapper.selectPage(
            new Page<>(normalizedPage, normalizedSize), query);
        Map<Long, Long> counts = userCounts(result.getRecords().stream().map(SysRole::getId).toList());
        List<AdminRoleVO> records = result.getRecords().stream()
            .map(role -> toVO(role, counts.getOrDefault(role.getId(), 0L)))
            .toList();
        return new PageResult<>(records, result.getTotal(), normalizedPage, normalizedSize);
    }

    public List<AdminRoleVO> options() {
        List<SysRole> roles = roleMapper.selectList(
            new LambdaQueryWrapper<SysRole>().orderByAsc(SysRole::getId));
        Map<Long, Long> counts = userCounts(roles.stream().map(SysRole::getId).toList());
        return roles.stream()
            .map(role -> toVO(role, counts.getOrDefault(role.getId(), 0L)))
            .toList();
    }

    public AdminRoleVO get(Long id) {
        SysRole role = requireRole(id);
        return toVO(role, userCounts(List.of(id)).getOrDefault(id, 0L));
    }

    @Transactional
    public Long create(RoleRequest req) {
        String code = normalizeCode(req.getCode());
        if (BUILT_IN_ROLES.contains(code)) {
            throw new BizException(409, "系统内置角色已存在");
        }
        ensureCodeAvailable(code, null);
        SysRole role = new SysRole();
        apply(role, req, code);
        try {
            roleMapper.insert(role);
        } catch (DuplicateKeyException e) {
            throw new BizException(409, "角色编码已存在");
        }
        return role.getId();
    }

    @Transactional
    public void update(Long id, RoleRequest req) {
        SysRole current = requireRole(id);
        String oldCode = current.getCode();
        String code = normalizeCode(req.getCode());
        if (BUILT_IN_ROLES.contains(oldCode) && !oldCode.equals(code)) {
            throw new BizException(409, "系统内置角色编码不可修改");
        }
        if (!oldCode.equals(code) && BUILT_IN_ROLES.contains(code)) {
            throw new BizException(409, "不能使用系统内置角色编码");
        }
        ensureCodeAvailable(code, id);
        apply(current, req, code);
        try {
            roleMapper.updateById(current);
        } catch (DuplicateKeyException e) {
            throw new BizException(409, "角色编码已存在");
        }
        if (!oldCode.equals(code)) {
            permissionVersionService.incrementByRoleIds(List.of(id));
        }
    }

    @Transactional
    public void delete(Long id) {
        SysRole role = requireRole(id);
        if (BUILT_IN_ROLES.contains(role.getCode())) {
            throw new BizException(409, "系统内置角色不可删除");
        }
        permissionVersionService.incrementByRoleIds(List.of(id));
        roleReferenceCleanup.removeRoleReferences(id);
        roleMapper.deleteUserRoles(id);
        roleMapper.deleteReportGrants(id);
        roleMapper.deleteCategoryGrants(id);
        roleMapper.deleteDatasetPermissions(id);
        roleMapper.deleteDataScopeRules(id);
        roleMapper.deleteDashboardShares(id);
        roleMapper.deleteById(id);
    }

    private void apply(SysRole role, RoleRequest req, String code) {
        role.setCode(code);
        role.setName(req.getName().trim());
        role.setDescription(req.getDescription() == null || req.getDescription().isBlank()
            ? null : req.getDescription().trim());
    }

    private void ensureCodeAvailable(String code, Long excludedId) {
        LambdaQueryWrapper<SysRole> query = new LambdaQueryWrapper<SysRole>()
            .eq(SysRole::getCode, code);
        if (excludedId != null) query.ne(SysRole::getId, excludedId);
        if (roleMapper.selectCount(query) > 0) {
            throw new BizException(409, "角色编码已存在");
        }
    }

    private SysRole requireRole(Long id) {
        SysRole role = roleMapper.selectById(id);
        if (role == null) throw new BizException(404, "角色不存在");
        return role;
    }

    private Map<Long, Long> userCounts(List<Long> roleIds) {
        Map<Long, Long> counts = new HashMap<>();
        if (roleIds.isEmpty()) return counts;
        roleMapper.countUsersByRoleIds(roleIds)
            .forEach(item -> counts.put(item.getRoleId(), item.getUserCount()));
        return counts;
    }

    private AdminRoleVO toVO(SysRole role, long userCount) {
        AdminRoleVO vo = new AdminRoleVO();
        vo.setId(role.getId());
        vo.setCode(role.getCode());
        vo.setName(role.getName());
        vo.setDescription(role.getDescription());
        vo.setUserCount(userCount);
        vo.setBuiltIn(BUILT_IN_ROLES.contains(role.getCode()));
        return vo;
    }

    private String normalizeCode(String code) {
        return code == null ? "" : code.trim().toUpperCase(Locale.ROOT);
    }
}
