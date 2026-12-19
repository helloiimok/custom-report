/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.infra.audit;

import com.customreport.infra.web.ClientIpResolver;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import jakarta.servlet.http.HttpServletRequest;

@Component
@RequiredArgsConstructor
public class PublicIpResolver {

    private final ClientIpResolver delegate;

    public String resolve(HttpServletRequest request) {
        return request == null ? null : delegate.resolve(request);
    }
}
