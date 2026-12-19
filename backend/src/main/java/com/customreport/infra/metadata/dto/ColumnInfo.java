/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.infra.metadata.dto;

import lombok.Data;

@Data
public class ColumnInfo {
    private String name;
    private String type;        // VARCHAR / INT / TIMESTAMP ...
    private Integer size;
    private Integer decimalDigits;
    private Boolean nullable;
    private String remark;
    private Boolean isPrimaryKey;
    private Boolean isUnique;
    private Boolean isAutoIncrement;
    private Integer ordinal;
    private String defaultValue;
}
