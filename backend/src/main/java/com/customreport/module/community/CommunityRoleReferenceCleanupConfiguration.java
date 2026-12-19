/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.community;

import com.customreport.common.contract.RoleReferenceCleanup;
import org.springframework.boot.autoconfigure.condition.ConditionalOnResource;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 身份角色存储缺席的社区数据库没有额外角色引用需要清理。 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnResource(resources = "classpath:META-INF/customreport/community-channel")
public class CommunityRoleReferenceCleanupConfiguration {
    @Bean
    @DependsOnDatabaseInitialization
    public RoleReferenceCleanup communityRoleReferenceCleanup(CommunitySchemaBoundary schema) {
        schema.requireAbsent("sys_identity_managed_role", "sys_identity_role_mapping");
        return roleId -> { };
    }
}
