/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.category;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.customreport.common.BizException;
import com.customreport.module.category.dto.CategoryNode;
import com.customreport.module.category.entity.ReportCategory;
import com.customreport.module.category.mapper.ReportCategoryMapper;
import com.customreport.module.permission.service.PermissionService;
import com.customreport.module.report.entity.ReportDefinition;
import com.customreport.module.report.mapper.ReportDefinitionMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CategoryService {

    private final ReportCategoryMapper mapper;
    private final ReportDefinitionMapper reportMapper;
    private final PermissionService permissionService;

    public List<CategoryNode> tree() {
        return tree(false);
    }

    public List<CategoryNode> tree(boolean includeReports) {
        // M7-D: 先按权限过滤分类
        Set<Long> allowed = permissionService.visibleCategoryIds();

        List<ReportCategory> all = mapper.selectList(null);
        if (allowed != null) {
            // allowed == null 表示 SUPER_ADMIN 全部可见
            all = all.stream()
                .filter(c -> allowed.contains(c.getId()))
                .collect(Collectors.toList());
        }

        // 全部报表（按权限过滤），用于计算报表数 + includeReports 时挂叶子
        List<ReportDefinition> allReports = reportMapper.selectList(null).stream()
            .filter(d -> d.getCategoryId() != null)
            .filter(d -> allowed == null || allowed.contains(d.getCategoryId()))
            .collect(Collectors.toList());
        Map<Long, Long> directCount = allReports.stream()
            .collect(Collectors.groupingBy(ReportDefinition::getCategoryId, Collectors.counting()));

        // includeReports 时：按分类分组报表，供挂叶子（排除合订报表）
        Map<Long, List<ReportDefinition>> reportsByCategory = includeReports
            ? allReports.stream()
                .filter(d -> !Boolean.TRUE.equals(d.getIsComposite()))
                .collect(Collectors.groupingBy(ReportDefinition::getCategoryId))
            : Collections.emptyMap();

        Map<Long, List<ReportCategory>> byParent = all.stream()
                .collect(Collectors.groupingBy(c -> c.getParentId() == null ? 0L : c.getParentId()));
        List<CategoryNode> roots = all.stream()
                .filter(c -> c.getParentId() == null || c.getParentId() == 0)
                .map(c -> toNode(c, byParent, directCount, reportsByCategory, includeReports))
                .sorted(Comparator.comparing(CategoryNode::getSortOrder))
                .collect(Collectors.toList());

        if (includeReports) {
            // 追加「未分类」虚拟节点：category_id 为空、且当前用户有权可见的报表
            // 权限：未分类报表不属于任何分类，按白名单语义，非超管默认不可见未分类报表
            List<ReportDefinition> ungrouped = reportMapper.selectList(null).stream()
                .filter(d -> d.getCategoryId() == null)
                .filter(d -> allowed == null)  // 仅超管可见未分类报表；其他角色未授任何分类就看不到
                .filter(d -> !Boolean.TRUE.equals(d.getIsComposite()))
                .collect(Collectors.toList());
            if (!ungrouped.isEmpty()) {
                roots.add(buildUngroupedNode(ungrouped));
            }
        }
        return roots;
    }

    private CategoryNode toNode(ReportCategory c, Map<Long, List<ReportCategory>> byParent,
                                Map<Long, Long> directCount,
                                Map<Long, List<ReportDefinition>> reportsByCategory,
                                boolean includeReports) {
        CategoryNode n = new CategoryNode();
        n.setId(c.getId());
        n.setParentId(c.getParentId() == null ? 0L : c.getParentId());
        n.setName(c.getName());
        n.setSortOrder(c.getSortOrder());
        n.setType("category");
        long direct = directCount.getOrDefault(c.getId(), 0L);
        n.setReportCount(direct);
        List<ReportCategory> kids = byParent.getOrDefault(c.getId(), List.of());
        List<CategoryNode> childNodes = kids.stream()
                .map(k -> toNode(k, byParent, directCount, reportsByCategory, includeReports))
                .sorted(Comparator.comparing(CategoryNode::getSortOrder))
                .collect(Collectors.toList());
        n.setChildren(childNodes);
        n.setTotalReportCount(direct + childNodes.stream()
                .mapToLong(CategoryNode::getTotalReportCount).sum());
        if (includeReports) {
            List<ReportDefinition> reps = reportsByCategory.getOrDefault(c.getId(), List.of());
            n.setReports(reps.stream().map(this::toLeaf).collect(Collectors.toList()));
        }
        return n;
    }

    private CategoryNode.ReportLeaf toLeaf(ReportDefinition d) {
        CategoryNode.ReportLeaf leaf = new CategoryNode.ReportLeaf();
        leaf.setId(d.getId());
        leaf.setName(d.getName());
        leaf.setCode(d.getCode());
        leaf.setDescription(d.getDescription());
        leaf.setStatus(d.getStatus());
        return leaf;
    }

    private CategoryNode buildUngroupedNode(List<ReportDefinition> ungrouped) {
        CategoryNode n = new CategoryNode();
        n.setId(0L);              // 虚拟节点 id=0，区别于真实分类
        n.setParentId(0L);
        n.setName("未归类");
        n.setSortOrder(Integer.MAX_VALUE);  // 排最后
        n.setType("ungrouped");
        n.setChildren(List.of());
        long count = ungrouped.size();
        n.setReportCount(count);
        n.setTotalReportCount(count);
        n.setReports(ungrouped.stream().map(this::toLeaf).collect(Collectors.toList()));
        return n;
    }

    @Transactional
    public Long create(ReportCategory c) {
        if (c.getParentId() == null) c.setParentId(0L);
        if (c.getSortOrder() == null) c.setSortOrder(0);
        c.setCreatedAt(LocalDateTime.now());
        mapper.insert(c);
        return c.getId();
    }

    @Transactional
    public void update(ReportCategory c) {
        if (c.getId() == null) throw new BizException("id 不能为空");
        mapper.updateById(c);
    }

    /**
     * M6: 移动分类到新父级 + 改排序
     */
    @Transactional
    public void move(Long id, Long newParentId, Integer newSortOrder) {
        ReportCategory c = mapper.selectById(id);
        if (c == null) throw new BizException("分类不存在: " + id);
        if (newParentId != null && newParentId != 0) {
            // 防环: 不能把分类移动到自身或其后代下
            if (newParentId.equals(id)) throw new BizException("不能将分类移动到自身");
            if (isDescendant(newParentId, id, mapper.selectList(null))) {
                throw new BizException("不能将分类移动到其后代分类下");
            }
            c.setParentId(newParentId);
        } else {
            c.setParentId(0L);
        }
        if (newSortOrder != null) c.setSortOrder(newSortOrder);
        mapper.updateById(c);
    }

    private boolean isDescendant(Long candidateParent, Long targetId, List<ReportCategory> all) {
        Map<Long, Long> idToParent = all.stream()
                .collect(Collectors.toMap(ReportCategory::getId,
                        r -> r.getParentId() == null ? 0L : r.getParentId(), (a, b) -> a));
        Long cur = candidateParent;
        int safety = 0;
        while (cur != null && cur != 0 && safety++ < 1000) {
            if (targetId.equals(cur)) return true;
            cur = idToParent.get(cur);
        }
        return false;
    }

    @Transactional
    public void delete(Long id) {
        Long childCount = mapper.selectCount(
            new QueryWrapper<ReportCategory>().eq("parent_id", id));
        if (childCount > 0) throw new BizException("存在子分类，不能删除");
        Long reportCount = reportMapper.selectCount(
            new QueryWrapper<ReportDefinition>().eq("category_id", id));
        if (reportCount > 0) throw new BizException("存在报表引用此分类，不能删除");
        mapper.deleteById(id);
    }
}
