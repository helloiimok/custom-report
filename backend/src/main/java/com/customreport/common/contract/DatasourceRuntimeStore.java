/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.common.contract;

import java.util.List;

/**
 * 共享 SQL/数据源安全基础设施所需的数据源运行时端口。
 *
 * <p>具体数据库表、MyBatis Mapper 和社区 DTO 由社区数据源模块提供，
 * shared 只依赖该最小运行时描述，避免反向依赖业务模块。</p>
 */
public interface DatasourceRuntimeStore {
    DatasourceRuntimeDescriptor findRuntime(Long id);

    long countAllTenants();

    List<DatasourceRuntimeDescriptor> findAllForRotation();

    int updatePasswordForRotation(Long id, String passwordEnc);

    record DatasourceRuntimeDescriptor(
            Long id,
            String name,
            String dbType,
            String jdbcUrl,
            String username,
            String passwordEnc,
            String driverClass,
            Integer maxPoolSize,
            Integer status) {
    }
}
