/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.datasource;

import com.customreport.common.contract.DatasourceRuntimeStore;
import com.customreport.module.datasource.entity.Datasource;
import com.customreport.module.datasource.mapper.DatasourceMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/** 将社区数据源表适配为 shared 数据源运行时端口。 */
@Component
@RequiredArgsConstructor
public class DatasourceRuntimeStoreAdapter implements DatasourceRuntimeStore {
    private final DatasourceMapper mapper;

    @Override
    public DatasourceRuntimeDescriptor findRuntime(Long id) {
        return toDescriptor(mapper.selectById(id));
    }

    @Override
    public long countAllTenants() {
        return mapper.countAllTenants();
    }

    @Override
    public List<DatasourceRuntimeDescriptor> findAllForRotation() {
        return mapper.selectAllTenantsForRotation().stream().map(this::toDescriptor).toList();
    }

    @Override
    public int updatePasswordForRotation(Long id, String passwordEnc) {
        return mapper.updatePasswordForRotation(id, passwordEnc);
    }

    private DatasourceRuntimeDescriptor toDescriptor(Datasource value) {
        if (value == null) return null;
        return new DatasourceRuntimeDescriptor(
            value.getId(), value.getName(), value.getDbType(), value.getJdbcUrl(),
            value.getUsername(), value.getPasswordEnc(), value.getDriverClass(),
            value.getMaxPoolSize(), value.getStatus());
    }
}
