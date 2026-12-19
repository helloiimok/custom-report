/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.message.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("sys_message")
public class SysMessage {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String title;
    private String content;
    /** INFO / WARN / ERROR */
    private String level;
    /** SYSTEM / SCHEDULE / DATASOURCE / REPORT */
    private String category;
    private String refType;
    private Long refId;
    /** 0 未读 / 1 已读 */
    private Integer isRead;
    private LocalDateTime readAt;
    private LocalDateTime createdAt;
}
