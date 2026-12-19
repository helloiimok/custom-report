/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.community;

import com.customreport.common.contract.SecretRotationStore;
import org.springframework.boot.autoconfigure.condition.ConditionalOnResource;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/** 仅在增强存储缺席时提供社区轮换枚举，数据源轮换沿用既有路径。 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnResource(resources = "classpath:META-INF/customreport/community-channel")
public class CommunitySecretRotationConfiguration {
    @Bean
    @DependsOnDatabaseInitialization
    public SecretRotationStore.IntegrationApps communityIntegrationSecrets(CommunitySchemaBoundary schema) {
        schema.requireAbsent("integration_app");
        return new SecretRotationStore.IntegrationApps() {
            @Override
            public List<EncryptedValue> readAll() {
                return List.of();
            }

            @Override
            public void update(Long id, String ciphertext) {
                throw new UnsupportedOperationException("社区版不支持更新集成应用轮换存储");
            }
        };
    }

    @Bean
    @DependsOnDatabaseInitialization
    public SecretRotationStore.AiModels communityAiSecrets(CommunitySchemaBoundary schema) {
        schema.requireAbsent("ai_model_config");
        return new SecretRotationStore.AiModels() {
            @Override
            public List<EncryptedValue> readAll() {
                return List.of();
            }

            @Override
            public void update(Long id, String ciphertext) {
                throw new UnsupportedOperationException("社区版不支持更新 AI 模型轮换存储");
            }
        };
    }
}
