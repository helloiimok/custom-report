/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.common.tenant.mapper;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 共享边界内的只读租户查询，只访问共享表 {@code sys_tenant}。
 */
@Mapper
public interface EnabledTenantMapper {

    @Select("SELECT id, code, status, lifecycle_status AS lifecycleStatus "
            + "FROM sys_tenant WHERE LOWER(code) = LOWER(#{code}) ORDER BY id")
    List<TenantRow> selectByCode(@Param("code") String code);

    @Select("SELECT id, code, status, lifecycle_status AS lifecycleStatus "
            + "FROM sys_tenant WHERE id = #{id}")
    TenantRow selectById(@Param("id") long id);

    @Select("SELECT id, code, status, lifecycle_status AS lifecycleStatus "
            + "FROM sys_tenant WHERE status = 1 AND lifecycle_status = 'ACTIVE' ORDER BY id")
    List<TenantRow> selectEnabled();
}
