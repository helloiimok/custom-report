/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dynamicdict.dto;

import lombok.Data;

/**
 * 运行时字典元数据。公开接口只返回渲染所需字段，不暴露 SQL、连接或远端地址。
 */
@Data
public class PublicDynamicDictVO {
    private String code;
    private String name;
    private Boolean remoteSearch;
    private String keywordParam;
    private Boolean treeMode;
    private String treeRootValue;
    private Integer lazyThreshold;
    private Boolean cascaderMode;
}
