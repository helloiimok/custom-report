/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.config;

import com.baomidou.mybatisplus.extension.plugins.handler.TenantLineHandler;
import com.customreport.common.TenantContext;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;

import java.util.Optional;

public class TenantLineHandlerImpl implements TenantLineHandler {

    private final Optional<TenantDynamicTablePolicy> dynamicTablePolicy;

    public TenantLineHandlerImpl(Optional<TenantDynamicTablePolicy> dynamicTablePolicy) {
        this.dynamicTablePolicy = dynamicTablePolicy;
    }

    @Override
    public Expression getTenantId() {
        return new LongValue(TenantContext.requireTenantId());
    }

    @Override
    public String getTenantIdColumn() {
        return "tenant_id";
    }

    @Override
    public boolean ignoreTable(String tableName) {
        String normalized = TenantTablePolicy.normalize(tableName);
        if (TenantTablePolicy.isSystemTable(normalized)) {
            return true;
        }
        if (TenantTablePolicy.isBusinessTable(normalized)) {
            return false;
        }
        var policy = dynamicTablePolicy.filter(value -> value.isCollectionTable(normalized));
        if (policy.isPresent()) {
            policy.get().assertAccessible(normalized);
            return false;
        }
        TenantTablePolicy.requireKnown(normalized);
        return false;
    }
}
