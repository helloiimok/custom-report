/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.message.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.customreport.common.PageResult;
import com.customreport.common.R;
import com.customreport.module.message.entity.SysMessage;
import com.customreport.module.message.mapper.SysMessageMapper;
import com.customreport.security.LoginUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/messages")
@RequiredArgsConstructor
@Tag(name = "消息管理", description = "站内消息收件箱、未读数、标记已读")
public class MessageController {

    private final SysMessageMapper mapper;

    /** 收件箱分页 */
    @GetMapping
    @Operation(summary = "获取消息列表", description = "当前用户的站内消息收件箱，支持按已读状态筛选")
    public R<PageResult<SysMessage>> page(
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "20") long pageSize,
            @RequestParam(required = false) Integer isRead) {
        Long userId = currentUserId();
        Page<SysMessage> p = Page.of(pageNum, pageSize);
        LambdaQueryWrapper<SysMessage> w = new LambdaQueryWrapper<>();
        w.eq(SysMessage::getUserId, userId);
        if (isRead != null) w.eq(SysMessage::getIsRead, isRead);
        w.orderByDesc(SysMessage::getCreatedAt);
        Page<SysMessage> result = mapper.selectPage(p, w);
        return R.ok(new PageResult<>(result.getRecords(), result.getTotal(), pageNum, pageSize));
    }

    /** 未读数 (顶栏铃铛用) */
    @GetMapping("/unread-count")
    @Operation(summary = "获取未读消息数", description = "返回当前用户的未读消息数量，用于顶栏铃铛显示")
    public R<Map<String, Object>> unreadCount() {
        Long userId = currentUserId();
        int n = mapper.countUnread(userId);
        Map<String, Object> data = new HashMap<>();
        data.put("unread", n);
        return R.ok(data);
    }

    /** 全部标记已读 */
    @PutMapping("/read-all")
    @Operation(summary = "全部标记已读", description = "将当前用户的所有未读消息标记为已读")
    public R<Void> readAll() {
        Long userId = currentUserId();
        mapper.markAllRead(userId);
        return R.ok();
    }

    /** 单条标记已读 */
    @PutMapping("/{id}/read")
    @Operation(summary = "标记单条消息已读")
    public R<Void> readOne(@PathVariable Long id) {
        SysMessage m = mapper.selectById(id);
        if (m == null) return R.ok();
        if (m.getIsRead() == null || m.getIsRead() == 0) {
            m.setIsRead(1);
            mapper.updateById(m);
        }
        return R.ok();
    }

    private Long currentUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) return null;
        Object p = auth.getPrincipal();
        if (p instanceof LoginUser u) return u.getUserId();
        return null;
    }
}
