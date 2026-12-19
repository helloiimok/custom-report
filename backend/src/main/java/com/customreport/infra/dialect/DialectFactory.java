/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.infra.dialect;

import com.customreport.common.contract.DatasourceRuntimeStore;
import com.customreport.common.contract.DatasourceRuntimeStore.DatasourceRuntimeDescriptor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;

/**
 * 根据数据源 dbType 返回对应方言。
 * 找不到匹配的 dbType 时走 GenericDialect。
 */
@Component
@RequiredArgsConstructor
public class DialectFactory {

    private final List<SqlDialect> dialects;
    private final DatasourceRuntimeStore datasourceStore;

    public SqlDialect of(Long datasourceId) {
        DatasourceRuntimeDescriptor ds = datasourceStore.findRuntime(datasourceId);
        return of(dbTypeOf(ds));
    }

    public SqlDialect of(String dbType) {
        String key = dbTypeOf(dbType);
        for (SqlDialect d : dialects) {
            if (d.name().equals(key)) return d;
        }
        // 兜底
        for (SqlDialect d : dialects) {
            if ("generic".equals(d.name())) return d;
        }
        throw new IllegalStateException("没有可用的 SqlDialect 实现");
    }

    private static String dbTypeOf(DatasourceRuntimeDescriptor ds) {
        return ds == null ? null : dbTypeOf(ds.dbType());
    }

    private static String dbTypeOf(String raw) {
        if (raw == null) return "generic";
        String s = raw.toLowerCase(Locale.ROOT).trim();
        return switch (s) {
            case "mysql", "mariadb" -> "mysql";
            case "oracle", "oracle11g", "oracle12c" -> "oracle";
            case "postgresql", "postgres", "pg" -> "postgresql";
            default -> "generic";
        };
    }
}