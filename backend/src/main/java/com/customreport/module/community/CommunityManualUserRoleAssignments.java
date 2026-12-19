/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.community;

import com.customreport.common.contract.ManualUserRoleAssignments;
import com.customreport.module.user.service.UserAuthorizationService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnResource;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

/** 无身份角色来源存储的社区渠道，以本地角色关联作为唯一写模型。 */
public class CommunityManualUserRoleAssignments implements ManualUserRoleAssignments {
    private final UserAuthorizationService authorization;

    public CommunityManualUserRoleAssignments(UserAuthorizationService authorization) {
        this.authorization = authorization;
    }

    @Override
    public Set<Long> effectiveRoleIds(Long userId, Collection<Long> prospectiveManualRoleIds) {
        return new LinkedHashSet<>(authorization.requireExistingRoleIds(prospectiveManualRoleIds));
    }

    @Override
    @Transactional
    public boolean replaceManualRoles(Long userId, Collection<Long> roleIds) {
        var validated = authorization.requireExistingRoleIds(roleIds);
        boolean changed = authorization.replaceUserRoles(userId, validated);
        if (!changed) {
            authorization.invalidateSessions(userId);
        }
        return changed;
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnResource(resources = "classpath:META-INF/customreport/community-channel")
    public static class ChannelConfiguration {
        @Bean
        @DependsOnDatabaseInitialization
        ManualUserRoleAssignments communityManualUserRoleAssignments(UserAuthorizationService authorization,
                CommunitySchemaBoundary boundary) {
            boundary.requireAbsent("sys_identity_managed_role");
            return new CommunityManualUserRoleAssignments(authorization);
        }
    }
}
