/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.license;

/**
 * 授权相关的异常。属于配置/凭据问题，不参与业务重试。
 */
public class LicenseException extends RuntimeException {

    public LicenseException(String message) {
        super(message);
    }
}
