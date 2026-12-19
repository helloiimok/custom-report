/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.headerconfig.service;

import com.customreport.module.headerconfig.entity.ReportHeaderConfig;
import com.customreport.module.headerconfig.mapper.ReportHeaderConfigMapper;
import com.customreport.security.LoginUser;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class ReportHeaderConfigService {

    private final ReportHeaderConfigMapper mapper;

    /**
     * 获取报表的表头配置
     */
    public List<ReportHeaderConfig> getByReportId(Long reportId) {
        return mapper.selectByReportId(reportId);
    }

    /**
     * 批量保存表头配置（先删后插）
     */
    @Transactional
    public void saveBatch(Long reportId, List<ReportHeaderConfig> configs) {
        // 删除旧配置
        mapper.deleteByReportId(reportId);

        // 插入新配置
        if (configs == null || configs.isEmpty()) return;

        // 获取当前登录用户
        Long creatorId = null;
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof LoginUser user) {
            creatorId = user.getUserId();
        }
        
        LocalDateTime now = LocalDateTime.now();

        for (int i = 0; i < configs.size(); i++) {
            ReportHeaderConfig cfg = configs.get(i);
            cfg.setId(null);
            cfg.setReportId(reportId);
            cfg.setSortOrder(cfg.getSortOrder() != null ? cfg.getSortOrder() : i);
            cfg.setCreatorId(creatorId);
            cfg.setCreatedAt(now);
            cfg.setUpdatedAt(now);
            cfg.setIsVisible(cfg.getIsVisible() != null ? cfg.getIsVisible() : true);
            mapper.insert(cfg);
        }

        log.info("保存表头配置: reportId={}, count={}", reportId, configs.size());
    }

    /**
     * 删除报表的表头配置
     */
    @Transactional
    public void deleteByReportId(Long reportId) {
        mapper.deleteByReportId(reportId);
    }
}
