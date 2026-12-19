/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.favorite.controller;

import com.customreport.common.BizException;
import com.customreport.common.R;
import com.customreport.module.favorite.entity.UserFavoriteReport;
import com.customreport.module.favorite.mapper.UserFavoriteReportMapper;
import com.customreport.module.report.entity.ReportDefinition;
import com.customreport.module.report.mapper.ReportDefinitionMapper;
import com.customreport.security.LoginUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 报表收藏
 *
 * 端点:
 *   POST   /api/favorites/{reportId}     添加收藏
 *   DELETE /api/favorites/{reportId}     取消收藏
 *   GET    /api/favorites                收藏列表
 *   GET    /api/favorites/check/{reportId}  检查是否已收藏
 *   GET    /api/favorites/recent         最近执行的报表 (从 execution_log 去重)
 */
@Slf4j
@RestController
@RequestMapping("/api/favorites")
@RequiredArgsConstructor
@Tag(name = "报表收藏", description = "用户收藏常用报表, 首页展示收藏和最近执行")
public class FavoriteController {

    private final UserFavoriteReportMapper favoriteMapper;
    private final ReportDefinitionMapper reportMapper;

    @PostMapping("/{reportId}")
    @Operation(summary = "添加收藏")
    public R<Void> add(@PathVariable Long reportId) {
        Long userId = currentUserId();
        ReportDefinition r = reportMapper.selectById(reportId);
        if (r == null) throw new BizException("报表不存在: " + reportId);
        if (favoriteMapper.countByUserAndReport(userId, reportId) > 0) {
            return R.ok(); // 已收藏, 幂等
        }
        UserFavoriteReport f = new UserFavoriteReport();
        f.setUserId(userId);
        f.setReportId(reportId);
        f.setSortOrder(0);
        f.setCreatedAt(LocalDateTime.now());
        favoriteMapper.insert(f);
        return R.ok();
    }

    @DeleteMapping("/{reportId}")
    @Operation(summary = "取消收藏")
    public R<Void> remove(@PathVariable Long reportId) {
        Long userId = currentUserId();
        favoriteMapper.delete(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<UserFavoriteReport>()
            .eq(UserFavoriteReport::getUserId, userId)
            .eq(UserFavoriteReport::getReportId, reportId));
        return R.ok();
    }

    @GetMapping
    @Operation(summary = "收藏列表")
    public R<List<Map<String, Object>>> list() {
        Long userId = currentUserId();
        List<Long> reportIds = favoriteMapper.selectFavoriteReportIds(userId);
        if (reportIds.isEmpty()) return R.ok(List.of());
        // 批量查报表详情, 保持收藏顺序
        List<ReportDefinition> reports = reportMapper.selectBatchIds(reportIds);
        Map<Long, ReportDefinition> byId = reports.stream()
            .collect(Collectors.toMap(ReportDefinition::getId, r -> r, (a, b) -> a));
        List<Map<String, Object>> result = new ArrayList<>();
        for (Long rid : reportIds) {
            ReportDefinition r = byId.get(rid);
            if (r == null) continue; // 报表已删除, 跳过
            result.add(toSummary(r));
        }
        return R.ok(result);
    }

    @GetMapping("/check/{reportId}")
    @Operation(summary = "检查是否已收藏")
    public R<Map<String, Boolean>> check(@PathVariable Long reportId) {
        Long userId = currentUserId();
        boolean fav = favoriteMapper.countByUserAndReport(userId, reportId) > 0;
        return R.ok(Map.of("favorited", fav));
    }

    @GetMapping("/recent")
    @Operation(summary = "最近执行的报表 (去重, 最近 10 个)")
    public R<List<Map<String, Object>>> recent() {
        Long userId = currentUserId();
        List<Map<String, Object>> rows = favoriteMapper.selectRecentReports(userId, 10);
        return R.ok(rows);
    }

    private Map<String, Object> toSummary(ReportDefinition r) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", r.getId());
        m.put("name", r.getName());
        m.put("code", r.getCode());
        m.put("isComposite", r.getIsComposite());
        m.put("status", r.getStatus());
        m.put("categoryId", r.getCategoryId());
        return m;
    }

    private Long currentUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof LoginUser u) {
            return u.getUserId();
        }
        throw new BizException(401, "未登录");
    }
}
