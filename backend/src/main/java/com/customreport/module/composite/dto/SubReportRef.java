/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.composite.dto;

import lombok.Data;

@Data
public class SubReportRef {
    private Long id;
    private Long subReportId;
    private String subReportName;
    private String subReportCode;
    private Integer sortOrder;
}
