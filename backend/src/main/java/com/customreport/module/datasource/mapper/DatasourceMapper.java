/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.datasource.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.customreport.module.datasource.entity.Datasource;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface DatasourceMapper extends BaseMapper<Datasource> {

    /** Deployment-wide usage for license capacity; intentionally ignores tenant isolation. */
    @InterceptorIgnore(tenantLine = "true")
    @Select("SELECT COUNT(*) FROM datasource")
    long countAllTenants();

    @Select("SELECT COUNT(*) FROM datasource")
    long countCurrentTenant();

    /**
     * 仅供部署级加密密钥轮换使用，必须一次覆盖全部租户。
     */
    @InterceptorIgnore(tenantLine = "true")
    @Select("SELECT * FROM datasource ORDER BY id")
    List<Datasource> selectAllTenantsForRotation();

    /**
     * 仅供部署级加密密钥轮换使用，调用方已完成全量预检。
     */
    @InterceptorIgnore(tenantLine = "true")
    @Update("""
        UPDATE datasource
        SET password_enc = #{passwordEnc}, updated_at = CURRENT_TIMESTAMP
        WHERE id = #{id}
        """)
    int updatePasswordForRotation(@Param("id") Long id,
                                  @Param("passwordEnc") String passwordEnc);
}
