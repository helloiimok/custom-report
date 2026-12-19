/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.composite.dto;

import lombok.Data;
import java.util.Map;

@Data
public class CompositeExecuteRequest {
    private Map<String, Object> params;
    private Integer maxRows;
    private Integer timeoutSec;
}
