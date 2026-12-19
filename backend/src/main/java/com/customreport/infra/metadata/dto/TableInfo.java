/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.infra.metadata.dto;

import lombok.Data;

@Data
public class TableInfo {
    private String name;
    private String schema;
    private String type;       // TABLE / VIEW
    private String remark;
}