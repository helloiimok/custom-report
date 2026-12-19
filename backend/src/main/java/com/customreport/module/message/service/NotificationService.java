/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.message.service;

import com.customreport.module.message.entity.SysMessage;
import com.customreport.module.message.mapper.SysMessageMapper;
import com.customreport.module.exporttask.entity.ExportTask;
import com.customreport.module.user.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/** 社区站内消息与导出任务通知服务。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

    private final SysMessageMapper messageMapper;
    private final SysUserMapper userMapper;

    /** 通用站内消息 (供其他模块未来调用) */
    public void sendInbox(String title, String content, String category,
                          String refType, Long refId, String level) {
        try {
            List<Long> userIds = userMapper.selectIdsByRoleCode("SUPER_ADMIN");
            if (userIds.isEmpty()) {
                log.warn("无 SUPER_ADMIN 用户, 站内消息丢弃: {}", title);
                return;
            }
            LocalDateTime now = LocalDateTime.now();
            for (Long uid : userIds) {
                insertMessage(uid, title, content, category, refType, refId, level, now);
            }
            log.info("站内消息发送 userCount={} title={}", userIds.size(), title);
        } catch (Exception e) {
            log.warn("站内消息发送失败: {}", e.getMessage());
        }
    }

    /** 发送站内消息给指定用户 (订阅推送用) */
    public void sendInboxToUser(Long userId, String title, String content,
                                String category, String refType, Long refId, String level) {
        try {
            insertMessage(userId, title, content, category, refType, refId, level, LocalDateTime.now());
            log.info("站内消息发送 userId={} title={}", userId, title);
        } catch (Exception e) {
            log.warn("站内消息发送失败 userId={} err={}", userId, e.getMessage());
        }
    }

    private void insertMessage(Long userId, String title, String content,
                               String category, String refType, Long refId, String level,
                               LocalDateTime now) {
        SysMessage m = new SysMessage();
        m.setUserId(userId);
        m.setTitle(title);
        m.setContent(content);
        m.setLevel(level);
        m.setCategory(category);
        m.setRefType(refType);
        m.setRefId(refId);
        m.setIsRead(0);
        m.setCreatedAt(now);
        messageMapper.insert(m);
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }

    /**
     * 导出任务完成/失败通知（站内消息）
     */
    public void sendExportNotification(ExportTask task, String errorMsg) {
        try {
            if (task.getUserId() == null) return;

            String title, content, level;
            if ("success".equals(task.getStatus())) {
                title = "导出完成：" + task.getReportName();
                content = String.format(
                    "报表「%s」导出已完成，共 %d 行，格式 %s。\n点击查看详情。",
                    task.getReportName(),
                    task.getRowCount() != null ? task.getRowCount() : 0,
                    "pdf".equals(task.getFormat()) ? "PDF" : "Excel"
                );
                level = "SUCCESS";
            } else {
                title = "导出失败：" + task.getReportName();
                content = String.format(
                    "报表「%s」导出失败：%s\n请重新尝试导出。",
                    task.getReportName(), errorMsg != null ? truncate(errorMsg, 300) : "未知错误"
                );
                level = "ERROR";
            }

            SysMessage m = new SysMessage();
            m.setUserId(task.getUserId());
            m.setTitle(title);
            m.setContent(content);
            m.setLevel(level);
            m.setCategory("EXPORT");
            m.setRefType("export_task");
            m.setRefId(task.getId());
            m.setIsRead(0);
            m.setCreatedAt(LocalDateTime.now());
            messageMapper.insert(m);
            log.info("导出任务站内通知 userId={} taskId={} status={}", task.getUserId(), task.getId(), task.getStatus());
        } catch (Exception e) {
            log.warn("导出任务通知失败: {}", e.getMessage());
        }
    }
}
