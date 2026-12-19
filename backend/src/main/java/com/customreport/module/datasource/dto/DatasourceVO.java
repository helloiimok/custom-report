/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.datasource.dto;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class DatasourceVO {
    private Long id;
    private String name;
    private String dbType;
    private String jdbcUrl;
    private String username;
    private Integer maxPoolSize;
    private String testQuery;
    private Integer status;
    private String remark;
    private String credentialStatus;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    // password 永远不返回
}
