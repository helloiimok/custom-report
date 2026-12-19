/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.datasource.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class DatasourceRequest {
    private Long id;
    @NotBlank(message = "名称不能为空")
    private String name;
    @NotBlank(message = "数据库类型不能为空")
    private String dbType;     // mysql / postgresql / oracle
    @NotBlank(message = "JDBC URL 不能为空")
    private String jdbcUrl;
    @NotBlank(message = "用户名不能为空")
    private String username;
    private String password;   // 明文，仅创建/更新时传
    private Integer maxPoolSize = 10;
    private String testQuery;
    private Integer status = 1;
    private String remark;
}
