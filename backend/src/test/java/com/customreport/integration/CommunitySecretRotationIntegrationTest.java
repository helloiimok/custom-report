/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.integration;

import com.customreport.common.BizException;
import com.customreport.common.contract.DatasourceRuntimeStore;
import com.customreport.common.contract.SecretRotationStore;
import com.customreport.infra.datasource.DynamicDataSourceManager;
import com.customreport.module.community.CommunitySchemaBoundary;
import com.customreport.module.datasource.mapper.DatasourceMapper;
import com.customreport.module.security.EncryptionRotationService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.sql.init.SqlInitializationAutoConfiguration;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.TransactionAwareDataSourceProxy;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CommunitySecretRotationIntegrationTest extends AbstractIntegrationTest {
    @Autowired private DatasourceMapper datasources;
    @Autowired private DatasourceRuntimeStore datasourceStore;
    @Autowired private DynamicDataSourceManager pools;

    @Test
    void absentExtendedStorageProvidesEmptyEnumerationAndRejectsUpdates() {
        removeExtendedStorage();
        candidateContext(true).run(context -> {
            assertThat(context).hasSingleBean(SecretRotationStore.IntegrationApps.class)
                    .hasSingleBean(SecretRotationStore.AiModels.class);
            List<SecretRotationStore> stores = List.of(
                    context.getBean(SecretRotationStore.IntegrationApps.class),
                    context.getBean(SecretRotationStore.AiModels.class));
            for (SecretRotationStore store : stores) {
                assertThat(store.readAll()).isEmpty();
                assertThatThrownBy(() -> store.update(1L, "unused-fixture"))
                        .isInstanceOf(UnsupportedOperationException.class)
                        .hasMessageContaining("社区版");
                assertThat(store.readAll()).isEmpty();
            }
        });
    }

    @Test
    void withoutCommunityMarkerDoesNotInstallEmptyProviders() {
        candidateContext(false).run(context -> assertThat(context)
                .doesNotHaveBean(SecretRotationStore.IntegrationApps.class)
                .doesNotHaveBean(SecretRotationStore.AiModels.class));
    }

    @Test
    void existingIntegrationStorageIsRejectedEvenWhenEmpty() {
        jdbcTemplate.execute("DROP TABLE ai_model_config");
        jdbcTemplate.update("DELETE FROM integration_app");
        candidateContext(true).run(context -> assertThat(context.getStartupFailure())
                .hasRootCauseInstanceOf(IllegalStateException.class)
                .hasStackTraceContaining("integration_app"));
    }

    @Test
    void existingAiStorageIsRejectedEvenWhenEmpty() {
        jdbcTemplate.execute("DROP TABLE integration_app");
        jdbcTemplate.update("DELETE FROM ai_model_config");
        candidateContext(true).run(context -> assertThat(context.getStartupFailure())
                .hasRootCauseInstanceOf(IllegalStateException.class)
                .hasStackTraceContaining("ai_model_config"));
    }

    @Test
    void resolvableExtendedViewCannotBeSilentlyIgnored() {
        removeExtendedStorage();
        jdbcTemplate.execute("CREATE VIEW ai_model_config AS SELECT 1 AS id");
        candidateContext(true).run(context -> assertThat(context.getStartupFailure())
                .hasRootCauseInstanceOf(IllegalStateException.class)
                .hasStackTraceContaining("ai_model_config"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"integration_app", "ai_model_config"})
    void boundaryIsCheckedAfterDatabaseInitialization(String table) {
        removeExtendedStorage();
        candidateContext(true)
                .withConfiguration(AutoConfigurations.of(SqlInitializationAutoConfiguration.class))
                .withBean(DataSource.class, () -> new TransactionAwareDataSourceProxy(jdbcTemplate.getDataSource()))
                .withInitializer(context -> context.addProtocolResolver((path, loader) ->
                        path.equals("classpath:rotation-boundary-schema.sql")
                                ? new ByteArrayResource(("CREATE TABLE " + table + " (id BIGINT)")
                                        .getBytes(StandardCharsets.UTF_8)) : null))
                .withPropertyValues("spring.sql.init.mode=always",
                        "spring.sql.init.schema-locations=classpath:rotation-boundary-schema.sql")
                .run(context -> assertThat(context.getStartupFailure())
                        .hasRootCauseInstanceOf(IllegalStateException.class)
                        .hasStackTraceContaining(table));
    }

    @Test
    void communityProvidersKeepRealDatasourcePreflightAndPasswordRotation() {
        removeExtendedStorage();
        // 仅在本测试回滚事务内处理既有记录，避免触碰其他数据源网络。
        jdbcTemplate.update("UPDATE datasource SET status = 0, password_enc = ''");
        var datasource = executablePostgresDatasource("community-rotation-fixture");
        datasources.insert(datasource);
        String before = jdbcTemplate.queryForObject(
                "SELECT password_enc FROM datasource WHERE id = ?", String.class, datasource.getId());
        int expectedCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM datasource", Integer.class);

        candidateContext(true).run(context -> {
            assertThat(context).hasSingleBean(SecretRotationStore.IntegrationApps.class)
                    .hasSingleBean(SecretRotationStore.AiModels.class);
            var service = new EncryptionRotationService(cryptoUtil, datasourceStore,
                    context.getBean(SecretRotationStore.IntegrationApps.class),
                    context.getBean(SecretRotationStore.AiModels.class), pools);
            assertThat(service.status()).containsEntry("datasourceCount", expectedCount)
                    .containsEntry("integrationAppCount", 0).containsEntry("aiModelCount", 0)
                    .containsEntry("integrationApps", List.of()).containsEntry("aiModels", List.of());
            assertThat(service.rotate()).isEqualTo(Map.of(
                    "datasourceCount", expectedCount, "integrationAppCount", 0, "aiModelCount", 0));
            String after = jdbcTemplate.queryForObject(
                    "SELECT password_enc FROM datasource WHERE id = ?", String.class, datasource.getId());
            // 用布尔断言防止失败时回显明文或密文。
            assertThat(!before.equals(after)).as("数据源密文已重写").isTrue();
            assertThat(testDatasourcePassword.equals(cryptoUtil.decrypt(after)))
                    .as("轮换后仍可解密原密码").isTrue();

            jdbcTemplate.update("UPDATE datasource SET jdbc_url = ? WHERE id = ?",
                    "jdbc:postgresql://127.0.0.1:1/unreachable_community_rotation", datasource.getId());
            assertThatThrownBy(service::rotate).isInstanceOfSatisfying(BizException.class,
                    error -> assertThat(error.getCode()).isEqualTo(409));
            String unchanged = jdbcTemplate.queryForObject(
                    "SELECT password_enc FROM datasource WHERE id = ?", String.class, datasource.getId());
            assertThat(after.equals(unchanged)).as("连接预检失败后密文保持不变").isTrue();
        });
    }

    private void removeExtendedStorage() {
        jdbcTemplate.execute("DROP TABLE integration_app");
        jdbcTemplate.execute("DROP TABLE ai_model_config");
    }

    private ApplicationContextRunner candidateContext(boolean communityMarker) {
        var runner = new ApplicationContextRunner()
                .withBean(JdbcTemplate.class, () -> jdbcTemplate)
                .withUserConfiguration(CommunitySchemaBoundary.class, RotationCandidate.class);
        return communityMarker ? runner.withInitializer(context -> context.addProtocolResolver((path, loader) ->
                path.equals("classpath:META-INF/customreport/community-channel")
                        ? new ByteArrayResource(new byte[0]) : null)) : runner;
    }

    @TestConfiguration(proxyBeanMethods = false)
    @ComponentScan(basePackageClasses = CommunitySchemaBoundary.class, useDefaultFilters = false,
            includeFilters = @ComponentScan.Filter(type = FilterType.REGEX,
                    pattern = "com\\.customreport\\.module\\.community\\.CommunitySecretRotationConfiguration"))
    static class RotationCandidate {
    }
}
