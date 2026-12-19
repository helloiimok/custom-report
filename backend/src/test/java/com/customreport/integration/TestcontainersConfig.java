/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.integration;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Testcontainers PostgreSQL 配置
 *
 * <p>使用方式：测试类上添加 {@code @Import(TestcontainersConfig.class)} 并定义
 * {@code @DynamicPropertySource} 覆盖 {@code spring.datasource} 配置。
 *
 * <p>注意事项：
 * <ul>
 *   <li>容器生命周期由 Testcontainers JUnit 5 扩展管理</li>
 *   <li>有 Docker 环境时自动启动 PostgreSQL 16 容器</li>
 *   <li>多个测试类共享同一容器（{@code withReuse(true)}）</li>
 * </ul>
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfig {

    private static final String IMAGE_NAME = "postgres:16-alpine";

    /**
     * PostgreSQL 容器（单例，跨测试类共享）
     */
    @Bean
    @Primary
    public PostgreSQLContainer<?> postgresContainer() {
        PostgreSQLContainer<?> container = new PostgreSQLContainer<>(DockerImageName.parse(IMAGE_NAME))
                .withDatabaseName("custom_report")
                .withUsername("test")
                .withPassword("test")
                .withReuse(true);
        container.start();
        return container;
    }
}