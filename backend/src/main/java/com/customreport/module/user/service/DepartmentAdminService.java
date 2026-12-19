/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.user.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.customreport.common.BizException;
import com.customreport.module.permission.service.PermissionVersionService;
import com.customreport.module.user.dto.DepartmentRequest;
import com.customreport.module.user.dto.DepartmentVO;
import com.customreport.module.user.entity.SysDepartment;
import com.customreport.module.user.mapper.SysDepartmentMapper;
import com.customreport.module.user.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class DepartmentAdminService {

    private final SysDepartmentMapper departmentMapper;
    private final SysUserMapper userMapper;
    private final PermissionVersionService permissionVersionService;

    public List<DepartmentVO> tree() {
        List<SysDepartment> departments = departmentMapper.selectList(
            new LambdaQueryWrapper<SysDepartment>()
                .orderByAsc(SysDepartment::getSortOrder)
                .orderByAsc(SysDepartment::getId));
        Map<Long, Long> counts = userCounts(
            departments.stream().map(SysDepartment::getId).toList());
        Map<Long, DepartmentVO> nodes = new LinkedHashMap<>();
        for (SysDepartment department : departments) {
            DepartmentVO vo = new DepartmentVO();
            vo.setId(department.getId());
            vo.setParentId(department.getParentId());
            vo.setName(department.getName());
            vo.setSortOrder(department.getSortOrder());
            vo.setUserCount(counts.getOrDefault(department.getId(), 0L));
            nodes.put(department.getId(), vo);
        }
        List<DepartmentVO> roots = new ArrayList<>();
        for (DepartmentVO node : nodes.values()) {
            DepartmentVO parent = nodes.get(node.getParentId());
            if (parent == null || node.getParentId() == null || node.getParentId() == 0) {
                roots.add(node);
            } else {
                parent.getChildren().add(node);
            }
        }
        return roots;
    }

    public DepartmentVO get(Long id) {
        SysDepartment department = requireDepartment(id);
        DepartmentVO vo = new DepartmentVO();
        vo.setId(department.getId());
        vo.setParentId(department.getParentId());
        vo.setName(department.getName());
        vo.setSortOrder(department.getSortOrder());
        vo.setUserCount(userCounts(List.of(id)).getOrDefault(id, 0L));
        return vo;
    }

    @Transactional
    public Long create(DepartmentRequest req) {
        long parentId = normalizeParent(req.getParentId());
        requireParent(parentId);
        ensureSiblingNameAvailable(parentId, req.getName().trim(), null);
        SysDepartment department = new SysDepartment();
        department.setParentId(parentId);
        department.setName(req.getName().trim());
        department.setSortOrder(req.getSortOrder() == null ? 0 : req.getSortOrder());
        departmentMapper.insert(department);
        return department.getId();
    }

    @Transactional
    public void update(Long id, DepartmentRequest req) {
        SysDepartment department = requireDepartment(id);
        long oldParentId = normalizeParent(department.getParentId());
        long parentId = normalizeParent(req.getParentId());
        if (parentId == id) throw new BizException(400, "部门不能移动到自身");
        requireParent(parentId);
        ensureNoCycle(id, parentId);
        ensureSiblingNameAvailable(parentId, req.getName().trim(), id);
        department.setParentId(parentId);
        department.setName(req.getName().trim());
        department.setSortOrder(req.getSortOrder() == null ? 0 : req.getSortOrder());
        departmentMapper.updateById(department);
        if (oldParentId != parentId) {
            permissionVersionService.incrementByUserIds(
                userMapper.selectIdsByDeptId(id));
        }
    }

    @Transactional
    public void delete(Long id) {
        requireDepartment(id);
        long children = departmentMapper.selectCount(
            new LambdaQueryWrapper<SysDepartment>().eq(SysDepartment::getParentId, id));
        if (children > 0) throw new BizException(409, "请先删除或移动下级部门");
        long users = userCounts(List.of(id)).getOrDefault(id, 0L);
        if (users > 0) throw new BizException(409, "部门仍有用户引用，不能删除");
        departmentMapper.deleteById(id);
    }

    private void ensureNoCycle(Long departmentId, long newParentId) {
        Set<Long> visited = new HashSet<>();
        long cursor = newParentId;
        while (cursor != 0) {
            if (!visited.add(cursor)) {
                throw new BizException(409, "部门层级存在循环，已拒绝移动");
            }
            if (cursor == departmentId) {
                throw new BizException(409, "不能将部门移动到自身或其下级部门");
            }
            SysDepartment parent = departmentMapper.selectById(cursor);
            if (parent == null) throw new BizException(400, "上级部门不存在");
            cursor = normalizeParent(parent.getParentId());
        }
    }

    private void ensureSiblingNameAvailable(long parentId, String name, Long excludedId) {
        LambdaQueryWrapper<SysDepartment> query = new LambdaQueryWrapper<SysDepartment>()
            .eq(SysDepartment::getParentId, parentId)
            .apply("LOWER(name) = {0}", name.toLowerCase(java.util.Locale.ROOT));
        if (excludedId != null) query.ne(SysDepartment::getId, excludedId);
        if (departmentMapper.selectCount(query) > 0) {
            throw new BizException(409, "同级部门名称已存在");
        }
    }

    private void requireParent(long parentId) {
        if (parentId != 0 && departmentMapper.selectById(parentId) == null) {
            throw new BizException(400, "上级部门不存在");
        }
    }

    private SysDepartment requireDepartment(Long id) {
        SysDepartment department = departmentMapper.selectById(id);
        if (department == null) throw new BizException(404, "部门不存在");
        return department;
    }

    private long normalizeParent(Long parentId) {
        return parentId == null ? 0 : parentId;
    }

    private Map<Long, Long> userCounts(List<Long> departmentIds) {
        Map<Long, Long> counts = new HashMap<>();
        if (departmentIds.isEmpty()) return counts;
        departmentMapper.countUsersByDeptIds(departmentIds)
            .forEach(item -> counts.put(item.getDeptId(), item.getUserCount()));
        return counts;
    }
}
