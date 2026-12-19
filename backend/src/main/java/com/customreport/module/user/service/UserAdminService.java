/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.user.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.customreport.common.BizException;
import com.customreport.common.PageResult;
import com.customreport.common.contract.ManualUserRoleAssignments;
import com.customreport.common.contract.ResourceCreationQuota;
import com.customreport.module.permission.service.PermissionVersionService;
import com.customreport.module.user.dto.AdminUserVO;
import com.customreport.module.user.dto.RoleVO;
import com.customreport.module.user.dto.TemporaryPasswordVO;
import com.customreport.module.user.dto.UserCreateRequest;
import com.customreport.module.user.dto.UserUpdateRequest;
import com.customreport.module.user.entity.SysDepartment;
import com.customreport.module.user.entity.SysRole;
import com.customreport.module.user.entity.SysUser;
import com.customreport.module.user.entity.SysUserRole;
import com.customreport.module.user.mapper.SysDepartmentMapper;
import com.customreport.module.user.mapper.SysRoleMapper;
import com.customreport.module.user.mapper.SysUserMapper;
import com.customreport.module.user.mapper.SysUserRoleMapper;
import com.customreport.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class UserAdminService {

    private static final String SUPER_ADMIN = "SUPER_ADMIN";

    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final SysDepartmentMapper departmentMapper;
    private final PasswordEncoder passwordEncoder;
    private final TemporaryPasswordGenerator passwordGenerator;
    private final ResourceCreationQuota tenantQuotaService;
    private final PermissionVersionService permissionVersionService;
    private final ManualUserRoleAssignments manualRoleAssignments;

    public PageResult<AdminUserVO> page(long pageNum, long pageSize, String keyword,
                                        Long deptId, Integer status) {
        long normalizedPage = Math.max(1, pageNum);
        long normalizedSize = Math.min(200, Math.max(1, pageSize));
        LambdaQueryWrapper<SysUser> query = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            String value = keyword.trim();
            query.and(w -> w.like(SysUser::getUsername, value)
                .or().like(SysUser::getRealName, value)
                .or().like(SysUser::getEmail, value)
                .or().like(SysUser::getPhone, value));
        }
        if (deptId != null) query.eq(SysUser::getDeptId, deptId);
        if (status != null) query.eq(SysUser::getStatus, status);
        query.orderByDesc(SysUser::getId);

        Page<SysUser> result = userMapper.selectPage(
            new Page<>(normalizedPage, normalizedSize), query);
        Map<Long, List<RoleVO>> roles = rolesByUserIds(
            result.getRecords().stream().map(SysUser::getId).toList());
        Map<Long, String> departments = departmentNames();
        List<AdminUserVO> records = result.getRecords().stream()
            .map(user -> toVO(user, roles.getOrDefault(user.getId(), List.of()), departments))
            .toList();
        return new PageResult<>(records, result.getTotal(), normalizedPage, normalizedSize);
    }

    public AdminUserVO get(Long id) {
        SysUser user = requireUser(id);
        return toVO(user, rolesByUserIds(List.of(id)).getOrDefault(id, List.of()), departmentNames());
    }

    @Transactional
    public TemporaryPasswordVO create(UserCreateRequest req) {
        validateStatus(req.getStatus());
        String username = req.getUsername().trim();
        if (userMapper.countByUsernameIgnoreCase(username) > 0) {
            throw new BizException(409, "用户名已存在");
        }
        requireDepartment(req.getDeptId());
        List<Long> roleIds = validateRoles(req.getRoleIds());

        tenantQuotaService.assertCanAddUser();
        String temporaryPassword = passwordGenerator.generate();
        SysUser user = new SysUser();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(temporaryPassword));
        user.setRealName(req.getRealName().trim());
        user.setEmail(blankToNull(req.getEmail()));
        user.setPhone(blankToNull(req.getPhone()));
        user.setDeptId(req.getDeptId());
        user.setStatus(req.getStatus());
        user.setAuthSource(SysUser.AUTH_SOURCE_PASSWORD);
        user.setPermissionVersion(0);
        user.setPasswordChangeRequired(true);
        user.setCreatedAt(LocalDateTime.now());
        user.setUpdatedAt(LocalDateTime.now());
        try {
            userMapper.insert(user);
        } catch (DuplicateKeyException e) {
            throw new BizException(409, "用户名已存在");
        }
        manualRoleAssignments.replaceManualRoles(user.getId(), roleIds);
        return new TemporaryPasswordVO(user.getId(), temporaryPassword);
    }

    @Transactional
    public void update(Long id, UserUpdateRequest req) {
        lockAdminGuard();
        SysUser current = requireUser(id);
        requireDepartment(req.getDeptId());

        boolean deptChanged = !Objects.equals(current.getDeptId(), req.getDeptId());
        SysUser update = new SysUser();
        update.setId(id);
        update.setRealName(req.getRealName().trim());
        update.setEmail(blankToNull(req.getEmail()));
        update.setPhone(blankToNull(req.getPhone()));
        update.setDeptId(req.getDeptId());
        update.setUpdatedAt(LocalDateTime.now());
        userMapper.updateById(update);
        if (deptChanged) permissionVersionService.incrementByUserId(id);
    }

    @Transactional
    public void updateStatus(Long id, Integer status) {
        validateStatus(status);
        lockAdminGuard();
        SysUser target = requireUser(id);
        if (status == 0 && Objects.equals(id, currentUserId())) {
            throw new BizException(409, "不能禁用当前登录账号");
        }
        if (status == 0 && target.getStatus() != null && target.getStatus() == 1
                && isSuperAdmin(id) && userRoleMapper.countOtherActiveSuperAdmins(id) == 0) {
            throw new BizException(409, "系统必须保留至少一个启用的超级管理员");
        }
        if (Objects.equals(target.getStatus(), status)) return;

        SysUser update = new SysUser();
        update.setId(id);
        update.setStatus(status);
        update.setUpdatedAt(LocalDateTime.now());
        userMapper.updateById(update);
        permissionVersionService.incrementByUserId(id);
    }

    @Transactional
    public void assignRoles(Long id, List<Long> requestedRoleIds) {
        lockAdminGuard();
        SysUser target = requireUser(id);
        List<Long> roleIds = validateRoles(requestedRoleIds);
        Set<Long> effectiveRoleIds = manualRoleAssignments.effectiveRoleIds(id, roleIds);
        boolean removingSuperAdmin = isSuperAdmin(id) && !containsSuperAdmin(effectiveRoleIds);
        if (removingSuperAdmin && target.getStatus() != null && target.getStatus() == 1
                && userRoleMapper.countOtherActiveSuperAdmins(id) == 0) {
            throw new BizException(409, "系统必须保留至少一个启用的超级管理员");
        }
        manualRoleAssignments.replaceManualRoles(id, roleIds);
    }

    @Transactional
    public TemporaryPasswordVO resetPassword(Long id) {
        lockAdminGuard();
        SysUser user = requireUser(id);
        if (!SysUser.AUTH_SOURCE_PASSWORD.equals(user.getAuthSource())) {
            throw new BizException(409, "目录账号不能重置平台密码");
        }
        String temporaryPassword = passwordGenerator.generate();
        SysUser update = new SysUser();
        update.setId(id);
        update.setPasswordHash(passwordEncoder.encode(temporaryPassword));
        update.setPasswordChangeRequired(true);
        update.setUpdatedAt(LocalDateTime.now());
        userMapper.updateById(update);
        permissionVersionService.incrementByUserId(id);
        return new TemporaryPasswordVO(id, temporaryPassword);
    }

    private List<Long> validateRoles(List<Long> roleIds) {
        if (roleIds == null || roleIds.isEmpty()) return List.of();
        List<Long> distinct = new ArrayList<>(new LinkedHashSet<>(roleIds));
        if (distinct.stream().anyMatch(Objects::isNull)) {
            throw new BizException(400, "角色 ID 不能为空");
        }
        List<SysRole> roles = roleMapper.selectBatchIds(distinct);
        if (roles.size() != distinct.size()) {
            throw new BizException(400, "角色不存在或已被删除");
        }
        return distinct;
    }

    private boolean containsSuperAdmin(Collection<Long> roleIds) {
        if (roleIds.isEmpty()) return false;
        return roleMapper.selectBatchIds(roleIds).stream()
            .anyMatch(role -> SUPER_ADMIN.equals(role.getCode()));
    }

    private boolean isSuperAdmin(Long userId) {
        Set<Long> roleIds = new HashSet<>();
        userRoleMapper.selectByUserId(userId)
            .forEach(relation -> roleIds.add(relation.getRoleId()));
        if (roleIds.isEmpty()) return false;
        return roleMapper.selectBatchIds(roleIds).stream()
            .anyMatch(role -> SUPER_ADMIN.equals(role.getCode()));
    }

    private Map<Long, List<RoleVO>> rolesByUserIds(List<Long> userIds) {
        Map<Long, List<RoleVO>> result = new HashMap<>();
        if (userIds.isEmpty()) return result;
        List<SysUserRole> relations = userRoleMapper.selectList(
            new LambdaQueryWrapper<SysUserRole>()
                .in(SysUserRole::getUserId, userIds));
        Set<Long> roleIds = new HashSet<>();
        relations.forEach(relation -> roleIds.add(relation.getRoleId()));
        if (roleIds.isEmpty()) return result;
        Map<Long, SysRole> roles = new HashMap<>();
        roleMapper.selectBatchIds(roleIds).forEach(role -> roles.put(role.getId(), role));
        for (SysUserRole relation : relations) {
            SysRole role = roles.get(relation.getRoleId());
            if (role == null) continue;
            RoleVO vo = new RoleVO();
            vo.setId(role.getId());
            vo.setName(role.getName());
            vo.setCode(role.getCode());
            result.computeIfAbsent(relation.getUserId(), key -> new ArrayList<>()).add(vo);
        }
        result.values().forEach(list -> list.sort(
            (left, right) -> Long.compare(left.getId(), right.getId())));
        return result;
    }

    private Map<Long, String> departmentNames() {
        Map<Long, String> names = new HashMap<>();
        departmentMapper.selectList(null).forEach(
            department -> names.put(department.getId(), department.getName()));
        return names;
    }

    private AdminUserVO toVO(SysUser user, List<RoleVO> roles, Map<Long, String> departments) {
        AdminUserVO vo = new AdminUserVO();
        vo.setId(user.getId());
        vo.setUsername(user.getUsername());
        vo.setAuthSource(user.getAuthSource());
        vo.setRealName(user.getRealName());
        vo.setEmail(user.getEmail());
        vo.setPhone(user.getPhone());
        vo.setDeptId(user.getDeptId());
        vo.setDeptName(departments.get(user.getDeptId()));
        vo.setStatus(user.getStatus());
        vo.setPasswordChangeRequired(Boolean.TRUE.equals(user.getPasswordChangeRequired()));
        vo.setLastLoginAt(user.getLastLoginAt());
        vo.setCreatedAt(user.getCreatedAt());
        vo.setRoles(roles);
        return vo;
    }

    private SysUser requireUser(Long id) {
        SysUser user = userMapper.selectById(id);
        if (user == null) throw new BizException(404, "用户不存在");
        return user;
    }

    private SysDepartment requireDepartment(Long deptId) {
        SysDepartment department = departmentMapper.selectById(deptId);
        if (department == null) throw new BizException(400, "部门不存在");
        return department;
    }

    private void lockAdminGuard() {
        String lock = userMapper.lockSuperAdminGuard();
        if (lock == null) {
            throw new BizException(500, "管理员保护锁缺失，已拒绝变更");
        }
    }

    private void validateStatus(Integer status) {
        if (status == null || (status != 0 && status != 1)) {
            throw new BizException(400, "状态只能为 0 或 1");
        }
    }

    private Long currentUserId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof LoginUser user) {
            return user.getUserId();
        }
        return null;
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
