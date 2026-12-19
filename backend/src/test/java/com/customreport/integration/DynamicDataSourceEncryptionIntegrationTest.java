/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.integration;

import com.customreport.common.CryptoUtil;
import com.customreport.infra.datasource.DynamicDataSourceManager;
import com.customreport.module.datasource.DatasourceService;
import com.customreport.module.datasource.dto.DatasourceRequest;
import com.customreport.module.datasource.entity.Datasource;
import com.customreport.module.datasource.mapper.DatasourceMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.ResultSet;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("动态数据源历史密文回归")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class DynamicDataSourceEncryptionIntegrationTest extends AbstractIntegrationTest {

    private static final String LEGACY_SECRET = "legacy-datasource-secret-for-it-02";

    @Autowired private DynamicDataSourceManager dataSourceManager;
    @Autowired private DatasourceMapper datasourceMapper;
    @Autowired private DatasourceService datasourceService;
    @Autowired private CryptoUtil crypto;
    @Autowired private ObjectMapper objectMapper;
    @Value("${spring.datasource.url}") private String jdbcUrl;
    @Value("${spring.datasource.username}") private String dbUsername;
    @Value("${spring.datasource.password}") private String dbPassword;

    private Long datasourceId;
    private String datasourceName;
    private String originalPreviousSecrets;
    private String originalPreviousKeyIds;

    @BeforeEach
    void rememberCryptoKeyConfiguration() {
        originalPreviousSecrets = (String) ReflectionTestUtils.getField(
            crypto, "previousSecrets");
        originalPreviousKeyIds = (String) ReflectionTestUtils.getField(
            crypto, "previousKeyIds");
    }

    @AfterEach
    void restoreCryptoConfigurationAndEvictTestPool() {
        if (datasourceId != null) dataSourceManager.evict(datasourceId);
        ReflectionTestUtils.setField(crypto, "previousSecrets", originalPreviousSecrets);
        ReflectionTestUtils.setField(crypto, "previousKeyIds", originalPreviousKeyIds);
        crypto.init();
    }

    @Test
    @DisplayName("数据库 v1 密文可从 previous 密钥回退并建立真实连接")
    void v1CiphertextFromDatabaseCanCreateWorkingPool() throws Exception {
        ReflectionTestUtils.setField(crypto, "previousSecrets",
            append(originalPreviousSecrets, LEGACY_SECRET));
        ReflectionTestUtils.setField(crypto, "previousKeyIds",
            append(originalPreviousKeyIds, "legacy-ds-v1"));
        crypto.init();

        datasourceId = insertDatasource(legacyEncrypt(dbPassword, LEGACY_SECRET));
        HikariDataSource pool = dataSourceManager.get(datasourceId);

        try (Connection connection = pool.getConnection();
             ResultSet rs = connection.createStatement().executeQuery("SELECT 1")) {
            assertThat(rs.next()).isTrue();
            assertThat(rs.getInt(1)).isEqualTo(1);
        }
    }

    @Test
    @DisplayName("连接测试遇到不可解密密文时明确失败，不把密文当密码")
    void savedDatasourceConnectionTestRejectsUnreadableCiphertext() {
        datasourceId = insertDatasource("SM4:" + java.util.Base64.getEncoder()
            .encodeToString(new byte[32]));

        assertThatThrownBy(() -> datasourceService.testConnection(datasourceId))
            .isInstanceOfSatisfying(com.customreport.common.BizException.class, e -> {
                assertThat(e.getCode()).isEqualTo(409);
                assertThat(e.getMessage()).contains("重新录入");
                assertThat(e.getDetails()).containsEntry(
                    "credentialStatus", DatasourceService.CREDENTIAL_REENTER_REQUIRED);
                assertThat(e.getDetails()).containsEntry(
                    "action", "REENCRYPT_CREDENTIAL");
            });
    }

    @Test
    @DisplayName("管理端 API 标记待重录凭据且不泄露密文")
    void datasourceApiExposesCredentialRecoveryStatusWithoutCiphertext() throws Exception {
        String unreadable = "SM4:" + java.util.Base64.getEncoder()
            .encodeToString(new byte[32]);
        datasourceId = insertDatasource(unreadable);
        Authentication admin = mockSuperAdminAuthentication();

        MvcResult detailResult = mockMvc.perform(get("/api/v1/datasources/{id}", datasourceId)
                .with(authentication(admin)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.credentialStatus").value(
                DatasourceService.CREDENTIAL_REENTER_REQUIRED))
            .andExpect(jsonPath("$.data.passwordEnc").doesNotExist())
            .andReturn();

        String detailBody = detailResult.getResponse()
            .getContentAsString(StandardCharsets.UTF_8);
        assertThat(detailBody)
            .doesNotContain(unreadable)
            .doesNotContain("passwordEnc");

        MvcResult listResult = mockMvc.perform(get("/api/v1/datasources")
                .param("keyword", datasourceName)
                .with(authentication(admin)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.records[0].credentialStatus").value(
                DatasourceService.CREDENTIAL_REENTER_REQUIRED))
            .andExpect(jsonPath("$.data.records[0].passwordEnc").doesNotExist())
            .andReturn();

        JsonNode listed = objectMapper.readTree(listResult.getResponse()
            .getContentAsString(StandardCharsets.UTF_8)).path("data").path("records").get(0);
        assertThat(listed.path("id").asLong()).isEqualTo(datasourceId);
        assertThat(listed.has("passwordEnc")).isFalse();
        assertThat(listed.toString()).doesNotContain(unreadable);
    }

    @Test
    @DisplayName("管理端连接测试返回 HTTP 409 和可执行的凭据恢复动作")
    void datasourceConnectionTestApiReturnsCredentialRecoveryAction() throws Exception {
        String unreadable = "SM4:" + java.util.Base64.getEncoder()
            .encodeToString(new byte[32]);
        datasourceId = insertDatasource(unreadable);
        Authentication admin = mockSuperAdminAuthentication();

        MvcResult result = mockMvc.perform(post("/api/v1/datasources/{id}/test", datasourceId)
                .with(authentication(admin)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value(409))
            .andExpect(jsonPath("$.data.datasourceId").value(datasourceId))
            .andExpect(jsonPath("$.data.credentialStatus").value(
                DatasourceService.CREDENTIAL_REENTER_REQUIRED))
            .andExpect(jsonPath("$.data.action").value("REENCRYPT_CREDENTIAL"))
            .andReturn();

        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(body)
            .contains("重新录入")
            .doesNotContain(unreadable)
            .doesNotContain("passwordEnc");
    }

    @Test
    @DisplayName("数据源详情标记凭据待重录，重新录入后恢复可执行状态")
    void datasourceDetailExposesCredentialRecoveryStatus() {
        datasourceId = insertDatasource("SM4:" + java.util.Base64.getEncoder()
            .encodeToString(new byte[32]));

        assertThat(datasourceService.get(datasourceId).getCredentialStatus())
            .isEqualTo(DatasourceService.CREDENTIAL_REENTER_REQUIRED);

        Datasource existing = datasourceMapper.selectById(datasourceId);
        DatasourceRequest update = new DatasourceRequest();
        update.setId(existing.getId());
        update.setName(existing.getName());
        update.setDbType(existing.getDbType());
        update.setJdbcUrl(existing.getJdbcUrl());
        update.setUsername(existing.getUsername());
        update.setPassword(dbPassword);
        update.setMaxPoolSize(existing.getMaxPoolSize());
        update.setStatus(existing.getStatus());
        datasourceService.update(update);

        assertThat(datasourceService.get(datasourceId).getCredentialStatus())
            .isEqualTo(DatasourceService.CREDENTIAL_READY);
    }

    private String append(String configured, String value) {
        return configured == null || configured.isBlank() ? value : configured + "," + value;
    }

    private Long insertDatasource(String ciphertext) {
        Datasource datasource = new Datasource();
        datasourceName = "encryption-it-" + UUID.randomUUID();
        datasource.setName(datasourceName);
        datasource.setDbType("postgresql");
        datasource.setJdbcUrl(jdbcUrl);
        datasource.setUsername(dbUsername);
        datasource.setPasswordEnc(ciphertext);
        datasource.setDriverClass("org.postgresql.Driver");
        datasource.setMaxPoolSize(1);
        datasource.setStatus(1);
        datasourceMapper.insert(datasource);
        return datasource.getId();
    }

    private String legacyEncrypt(String plain, String secret) {
        try {
            byte[] key = new byte[16];
            byte[] src = secret.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            System.arraycopy(src, 0, key, 0, Math.min(src.length, key.length));
            byte[] iv = new byte[16];
            java.util.Arrays.fill(iv, (byte) 9);
            javax.crypto.Cipher cipher = javax.crypto.Cipher.getInstance(
                "SM4/CBC/PKCS7Padding", "BC");
            cipher.init(javax.crypto.Cipher.ENCRYPT_MODE,
                new javax.crypto.spec.SecretKeySpec(key, "SM4"),
                new javax.crypto.spec.IvParameterSpec(iv));
            byte[] encrypted = cipher.doFinal(
                plain.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            byte[] payload = new byte[iv.length + encrypted.length];
            System.arraycopy(iv, 0, payload, 0, iv.length);
            System.arraycopy(encrypted, 0, payload, iv.length, encrypted.length);
            return "SM4:" + java.util.Base64.getEncoder().encodeToString(payload);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
