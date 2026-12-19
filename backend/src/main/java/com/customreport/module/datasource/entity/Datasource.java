/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.datasource.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("datasource")
public class Datasource {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String name;
    private String dbType;
    private String jdbcUrl;
    private String username;
    private String passwordEnc;
    private String driverClass;
    private Integer maxPoolSize;
    private String testQuery;
    private Integer status;
    private String remark;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
