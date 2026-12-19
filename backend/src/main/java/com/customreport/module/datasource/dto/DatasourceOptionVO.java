/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.datasource.dto;

import lombok.Data;

/**
 * 普通业务页面可选择的数据源摘要，不包含连接凭据或连接地址。
 */
@Data
public class DatasourceOptionVO {
    private Long id;
    private String name;
    private String dbType;
    private Integer status;
}
