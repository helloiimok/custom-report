/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.community;

import com.customreport.common.contract.UpstreamLogoutUrlResolver;
import org.springframework.boot.autoconfigure.condition.ConditionalOnResource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@ConditionalOnResource(resources = "classpath:META-INF/customreport/community-channel")
public class CommunityLogoutConfiguration {
    @Bean
    UpstreamLogoutUrlResolver communityLogoutUrlResolver() {
        return userId -> null;
    }
}
