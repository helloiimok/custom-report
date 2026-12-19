/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.common;

import lombok.Getter;

import java.util.Map;

@Getter
public class BizException extends RuntimeException {
    private final int code;
    /** 额外上下文信息，如最终执行的 SQL */
    private final Map<String, Object> details;

    public BizException(String message) {
        super(message);
        this.code = 500;
        this.details = null;
    }

    public BizException(int code, String message) {
        super(message);
        this.code = code;
        this.details = null;
    }

    public BizException(int code, String message, Map<String, Object> details) {
        super(message);
        this.code = code;
        this.details = details;
    }
}
