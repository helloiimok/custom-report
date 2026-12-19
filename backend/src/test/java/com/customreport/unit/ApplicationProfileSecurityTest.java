/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.unit;

import com.customreport.module.composite.CompositeDemoController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;

import java.util.List;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("应用配置安全默认值")
class ApplicationProfileSecurityTest {

    @Test
    @DisplayName("application.yml 不得默认激活 dev，默认 profile 必须为 prod")
    void shouldUseSecureDefaultProfile() throws Exception {
        List<PropertySource<?>> sources = new YamlPropertySourceLoader()
                .load("application.yml", new ClassPathResource("application.yml"));

        assertThat(sources).isNotEmpty();
        PropertySource<?> source = sources.get(0);
        assertThat(source.getProperty("spring.profiles.active")).isNull();
        assertThat(source.getProperty("spring.profiles.default")).isEqualTo("prod");
    }

    @Test
    @DisplayName("组合报表示例控制器只能显式启用 dev，初始化接口仅 SUPER_ADMIN 可调用")
    void compositeDemoControllerMustBeDevOnlyAndSuperAdmin() throws Exception {
        Profile profile = CompositeDemoController.class.getAnnotation(Profile.class);
        assertThat(profile).isNotNull();
        assertThat(profile.value()).containsExactly("dev");

        PreAuthorize authorize = CompositeDemoController.class
                .getMethod("init")
                .getAnnotation(PreAuthorize.class);
        assertThat(authorize).isNotNull();
        assertThat(authorize.value()).isEqualTo("hasRole('SUPER_ADMIN')");
        assertThat(CompositeDemoController.class.getMethod("init").getAnnotation(PostMapping.class))
                .isNotNull();
    }

    @Test
    @DisplayName("数据库口令必须由部署环境提供，不得使用空默认值")
    void databasePasswordMustNotHaveEmptyDefault() throws Exception {
        for (String resource : List.of("application.yml", "application-dev.yml")) {
            List<PropertySource<?>> sources = new YamlPropertySourceLoader()
                    .load(resource, new ClassPathResource(resource));
            assertThat(sources).isNotEmpty();
            assertThat(String.valueOf(sources.get(0).getProperty("spring.datasource.password")))
                    .isEqualTo("${DB_PASSWORD}");
        }
    }

    @Test
    @DisplayName("生产必需密钥不得在配置文件中固化")
    void productionSecretsMustComeFromEnvironment() throws Exception {
        List<PropertySource<?>> sources = new YamlPropertySourceLoader()
                .load("application.yml", new ClassPathResource("application.yml"));
        PropertySource<?> source = sources.get(0);

        assertThat(String.valueOf(source.getProperty("spring.datasource.password")))
                .isEqualTo("${DB_PASSWORD}");
        assertThat(String.valueOf(source.getProperty("jwt.secret")))
                .isEqualTo("${JWT_SECRET}");
        assertThat(String.valueOf(source.getProperty("crypto.secret")))
                .isEqualTo("${CRYPTO_SECRET}");
        assertThat(String.valueOf(source.getProperty("embed.sign-secret")))
                .isEqualTo("${EMBED_SIGN_SECRET}");
    }

    @Test
    @DisplayName("可选邮件故障不得影响核心健康状态，详情默认不公开")
    void optionalMailMustNotFailCoreHealthAndDetailsStayHidden() throws Exception {
        List<PropertySource<?>> sources = new YamlPropertySourceLoader()
                .load("application.yml", new ClassPathResource("application.yml"));
        PropertySource<?> source = sources.get(0);

        assertThat(source.getProperty("management.health.mail.enabled")).isEqualTo(false);
        assertThat(source.getProperty("management.endpoint.health.show-details"))
                .isEqualTo("never");
        assertThat(source.getProperty("management.endpoint.health.show-components"))
                .isEqualTo("never");
        assertThat(source.getProperty("management.endpoint.health.group.readiness.include"))
                .isEqualTo("dbHealth,diskHealth");
    }

    @Test
    @DisplayName("健康探针只放行无详情的根端点与两个分组端点")
    void probeEndpointsShouldBePublicWithoutExposingDetails() {
        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application.yml"));
        Properties properties = yaml.getObject();

        assertThat(properties).isNotNull();
        assertThat(properties.getProperty("management.endpoint.health.show-details"))
                .isEqualTo("never");
        assertThat(properties.getProperty("management.endpoint.health.group.readiness.include"))
                .isEqualTo("dbHealth,diskHealth");
        assertThat(properties.getProperty("management.endpoint.health.group.liveness.include"))
                .isEqualTo("ping");
    }
}
